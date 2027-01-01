package studio.bloodshot.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/** Puts finished videos into the phone's gallery, where they belong to the director and outlive the app. */
object Exporter {
    fun fileName(title: String) = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(80).ifEmpty { "Film" }

    fun save(ctx: Context, video: File, title: String): Uri {
        val mp4 = video.extension == "mp4"; val r = ctx.contentResolver
        val uri = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName(title) + "." + video.extension)
            put(MediaStore.MediaColumns.MIME_TYPE, if (mp4) "video/mp4" else "video/quicktime")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Bloodshot Studio"); put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: error("the gallery refused the video")
        try {
            r.openOutputStream(uri)!!.use { o -> video.inputStream().use { it.copyTo(o) } }
            r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { r.delete(uri, null, null); throw e }
        return uri
    }

    fun play(uri: Uri): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    fun share(uri: Uri): Intent = Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)
}
