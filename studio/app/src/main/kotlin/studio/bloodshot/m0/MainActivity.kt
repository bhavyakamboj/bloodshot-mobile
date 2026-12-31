package studio.bloodshot.m0

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.WindowInsets
import android.widget.*
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var results: TextView
    private val buttons = ArrayList<Button>()
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { refresh(); ui.postDelayed(this, 1000) } }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Report.open(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad) }
        fun text(s: String, size: Float) = TextView(this).apply { text = s; textSize = size; setPadding(0, pad / 2, 0, pad / 2); col.addView(this) }
        fun button(s: String, alwaysOn: Boolean = false, f: () -> Unit) = Button(this).apply {
            text = s; isAllCaps = false; setOnClickListener { f() }; col.addView(this); if (!alwaysOn) buttons += this }
        text("Bloodshot M0 test", 24f)
        status = text("", 16f)
        button("1. Quick test") { start("quick") }
        button("2. 20-minute test (then turn the screen off)") { start("long") }
        button("3. Send film to an assistant app") { sendPacket() }
        button("4. Check copied reply") { pasteReply() }
        button("Share report", true) { shareReport() }
        button("Save test videos to gallery") { saveVideos() }
        results = text("", 13f).apply { setTextIsSelectable(true) }
        setContentView(ScrollView(this).apply {
            addView(col)
            setOnApplyWindowInsetsListener { v, i -> i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }; i }
        })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    override fun onResume() { super.onResume(); ui.post(tick) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }

    private fun refresh() {
        val r = Report.running
        status.text = r ?: "Ready"
        buttons.forEach { it.isEnabled = r == null }
        val s = Report.summary()
        if (results.text.toString() != s) results.text = s
    }

    private fun start(test: String, fill: Intent.() -> Unit = {}) =
        startForegroundService(Intent(this, TestService::class.java).setAction(test).apply(fill)).let { }

    private fun shareReport() = startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Bloodshot M0 report").putExtra(Intent.EXTRA_TEXT, Report.text()), "Share report"))

    private fun sendPacket() = thread {
        runCatching {
            val t = Tests(this); t.prepare()
            val text = t.packetText()
            val image = save(t.packetImage(), "image/png", "Pictures/BloodshotTest", MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
            runOnUiThread {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, image)
                    .putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    .apply { clipData = ClipData.newRawUri("frame", image) }, "Send film to"))
            }
        }.onFailure { toast("Could not share: ${it.message}") }
    }.let { }

    private fun pasteReply() {
        val text = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) return toast("Copy the assistant's reply first")
        val apps = arrayOf("Claude", "ChatGPT", "Gemini", "Other")
        AlertDialog.Builder(this).setTitle("Which app replied?").setItems(apps) { _, i ->
            start("reply") { putExtra("app", apps[i]).putExtra("text", text.take(100_000)) }
        }.show()
    }

    private fun saveVideos() = thread {
        val n = runCatching {
            File(filesDir, "m0/out").listFiles().orEmpty().filter { Regex(".*-(hw|sw|app|joined)\\.(mp4|mov)").matches(it.name) }
                .onEach { save(it, if (it.name.endsWith("mov")) "video/quicktime" else "video/mp4", "Movies/BloodshotTest", MediaStore.Video.Media.EXTERNAL_CONTENT_URI) }.size
        }
        toast(n.fold({ "Saved $it videos to Movies/BloodshotTest" }, { "Could not save: ${it.message}" }))
    }.let { }

    private fun save(f: File, mime: String, dir: String, into: Uri): Uri {
        val uri = contentResolver.insert(into, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
        }) ?: error("gallery refused ${f.name}")
        contentResolver.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        return uri
    }

    private fun toast(s: String) = runOnUiThread { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }
}
