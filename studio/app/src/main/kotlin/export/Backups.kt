package studio.bloodshot.export

import android.app.Application
import android.content.ContentValues
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import android.provider.MediaStore.MediaColumns
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.bloodshot.Studio
import studio.bloodshot.ai.handoff.Packet
import studio.bloodshot.core.storage.FilmBackup
import java.io.File

/**
 * Keeps a copy of every film in the phone's Download folder, which stays when the app is removed.
 * A new install can't see those files by itself, so the director points to the folder once to bring the films back.
 */
class Backups(private val app: Application, private val studio: Studio) {
    private val done = app.getSharedPreferences("backups", 0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Copies films a few seconds after they change, and everything that has no copy yet at the start. */
    fun watch() { scope.launch { studio.changed.collectLatest { delay(4000); withContext(NonCancellable) { runCatching { sync() } } } } }

    @Synchronized
    fun sync() {
        val films = studio.films.list()
        for (f in films) if (done.getString(f.id, null)?.substringBefore(' ') != f.changedAt) runCatching {
            val film = studio.open(f.id); val old = done.getString(f.id, null)?.substringAfter(' ')?.let(Uri::parse)
            val uri = old?.takeIf(::there) ?: make(f.title, f.id)
            app.contentResolver.openOutputStream(uri, "wt")!!.use { FilmBackup.write(film, Json.encodeToString<List<Packet>>(studio.packets.of(f.id)), it) }
            done.edit().putString(f.id, "${f.changedAt} $uri").apply()
        }
        // A film that was deleted in the app loses its copy too. One that can't be opened keeps it.
        for (id in done.all.keys - films.map { it.id }.toSet()) if (!File(studio.folder, id).exists()) {
            done.getString(id, null)?.substringAfter(' ')?.let { runCatching { app.contentResolver.delete(Uri.parse(it), null, null) } }
            done.edit().remove(id).apply()
        }
    }

    private fun there(uri: Uri) = runCatching { app.contentResolver.query(uri, arrayOf(MediaColumns._ID), null, null, null)!!.use { it.moveToFirst() } }.getOrDefault(false)

    private fun make(title: String, id: String): Uri = app.contentResolver.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
        put(MediaColumns.DISPLAY_NAME, Exporter.fileName(title) + " ${id.takeLast(6)}.bloodshot"); put(MediaColumns.MIME_TYPE, "application/octet-stream"); put(MediaColumns.RELATIVE_PATH, FOLDER)
    }) ?: error("the phone refused the backup")

    /** Brings back every film in [folder] that isn't in the app. */
    @Synchronized
    fun restore(folder: Uri): String {
        val r = app.contentResolver; val files = ArrayList<Triple<Uri, String, Long>>()
        r.query(DocumentsContract.buildChildDocumentsUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder)), arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED), null, null, null)!!.use {
            while (it.moveToNext()) if (".bloodshot" in it.getString(1)) files += Triple(DocumentsContract.buildDocumentUriUsingTree(folder, it.getString(0)), it.getString(1), it.getLong(2))
        }
        if (files.isEmpty()) return "There are no film backups in this folder. They are in $FOLDER."
        var back = 0; val bad = ArrayList<String>()
        for ((uri, name) in files.sortedByDescending { it.third }) try { // the newest copy of a film wins
            val got = r.openInputStream(uri)!!.use { FilmBackup.read(it, studio.folder) } ?: continue
            runCatching { studio.packets.addAll(Json.decodeFromString<List<Packet>>(got.sent)) }; back++
        } catch (e: Exception) { bad += "$name: ${e.message}" }
        if (back > 0) studio.rebuild()
        return (when (back) { 0 -> "Every film in this folder is already here."; 1 -> "1 film is back."; else -> "$back films are back." }.takeIf { back > 0 || bad.isEmpty() }.orEmpty() + bad.joinToString("") { "\nNot restored, $it" }).trim()
    }

    companion object {
        const val FOLDER = "Download/Bloodshot Studio"
        /** Where the folder picker starts. */
        val START: Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$FOLDER")
    }
}
