package studio.bloodshot.handoff

import android.content.*
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.core.content.FileProvider
import studio.bloodshot.Studio
import studio.bloodshot.ai.handoff.Assistant
import studio.bloodshot.ai.handoff.PacketBuilder
import studio.bloodshot.core.storage.Film
import java.io.File
import java.util.Locale

/** Sends a film to an assistant app, or to the clipboard when the app isn't there. */
class HandoffLauncher(private val ctx: Context, private val studio: Studio) {
    /** [share] opens the assistant with everything filled in, or is null if it isn't installed. */
    class Message(val app: Assistant, val text: String, val share: Intent?)

    fun installed(app: Assistant) = runCatching { ctx.packageManager.getPackageInfo(app.packageName, 0) }.isSuccess

    /** Draws the pictures and writes the text. Takes a few seconds, so call it from a background thread. */
    fun prepare(film: Film, app: Assistant, prompt: String): Message {
        val n = film.length; val rate = film.project.rate
        val frames = List(6) { ((it + 0.5) * n / 6).toInt() }.distinct()
        // A film that can't be drawn can still be sent, perhaps to have it repaired.
        val sheet = if (n == 0) null else runCatching { contactSheet(film, frames) }.getOrNull()
        val times = frames.joinToString { "%.1f s".format(Locale.ROOT, it / rate.toDouble()) }
        val text = PacketBuilder(studio.packets).build(film.project.id, studio.tools(film), app, prompt, sheet?.let { "the film at $times, in rows from the top left" }).text
        val send = Intent(Intent.ACTION_SEND).setPackage(app.packageName).putExtra(Intent.EXTRA_TEXT, text)
        if (sheet == null) send.setType("text/plain") else {
            val uri = FileProvider.getUriForFile(ctx, "studio.bloodshot.files", sheet)
            send.setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newRawUri("Film", uri)
        }
        return Message(app, text, send.takeIf { installed(app) && it.resolveActivity(ctx.packageManager) != null })
    }

    /** False if the app refused, so that the caller can fall back to [copy]. */
    fun open(m: Message) = m.share != null && runCatching { ctx.startActivity(m.share) }.isSuccess

    fun copy(text: String) = ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Bloodshot Studio", text))
    /** Only when the director taps the button. */
    fun paste() = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()

    private fun contactSheet(film: Film, frames: List<Int>): File {
        val head = film.log.head.id; film.snapshot(head)
        val c = film.project.canvas; val cols = if (c.width > c.height) 2 else 3; val gap = 8
        val pics = frames.map { f -> studio.still(film, head, f, 640).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        val w = pics[0].width; val h = pics[0].height; val rows = (pics.size + cols - 1) / cols
        val all = Bitmap.createBitmap(cols * w + (cols - 1) * gap, rows * h + (rows - 1) * gap, Bitmap.Config.ARGB_8888)
        Canvas(all).apply { drawColor(android.graphics.Color.DKGRAY); pics.forEachIndexed { i, b -> drawBitmap(b, (i % cols * (w + gap)).toFloat(), (i / cols * (h + gap)).toFloat(), null) } }
        val dir = File(ctx.cacheDir, "handoff").apply { mkdirs() }
        dir.listFiles().orEmpty().sortedBy { it.lastModified() }.dropLast(4).forEach { it.delete() }
        return File(dir, "film-${System.currentTimeMillis()}.png").also { f -> f.outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
