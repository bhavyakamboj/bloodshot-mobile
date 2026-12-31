package studio.bloodshot.m0

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Date

/** The test report. Saved after every step, so a crash doesn't lose what came before it. */
object Report {
    @Volatile var running: String? = null
    private var json = JSONObject()
    private lateinit var file: File

    @Synchronized fun open(ctx: Context) {
        if (::file.isInitialized) return
        file = File(ctx.filesDir, "report.json")
        json = runCatching { JSONObject(file.readText()) }.getOrDefault(JSONObject())
        val app = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        if (json.optString("app") != app) json = JSONObject().put("app", app)
        json.put("device", "${Build.MANUFACTURER} ${Build.MODEL}").put("soc", "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}")
            .put("android", Build.VERSION.RELEASE).put("api", Build.VERSION.SDK_INT)
            .put("cpus", Runtime.getRuntime().availableProcessors())
        // Why Android ended this app before, newest first: 2 signal, 3 low memory, 4 crash, 5 native crash, 6 not responding, 10 user.
        json.put("exits", JSONArray().apply {
            for (x in ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 5))
                put(JSONObject().put("reason", x.reason).put("status", x.status).put("detail", x.description ?: "").put("memoryMB", x.rss / 1024).put("at", Date(x.timestamp).toString()))
        })
        save()
    }

    /** Clears a section before it is run again. */
    @Synchronized fun begin(section: String) { json.put(section, JSONArray()); save() }

    @Synchronized fun add(section: String, name: String, ok: Boolean, vararg fields: Pair<String, Any?>) {
        val o = JSONObject().put("name", name).put("ok", ok)
        for ((k, v) in fields) o.put(k, if (v is Double) Math.round(v * 1000) / 1000.0 else v)
        (json.optJSONArray(section) ?: JSONArray().also { json.put(section, it) }).put(o)
        save()
    }

    /** Overwrites one line that says how far [section] got. */
    @Synchronized fun mark(section: String, at: String, vararg fields: Pair<String, Any?>) {
        json.put("$section-last", JSONObject(fields.toMap()).put("at", at)); save()
    }

    @Synchronized fun text(): String = json.toString(1)

    @Synchronized fun summary(): String = buildString {
        for (s in listOf("quick", "long", "assistant")) {
            val a = json.optJSONArray(s) ?: continue
            appendLine(s.uppercase())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                append(if (o.getBoolean("ok")) "✅ " else "❌ ").append(o.getString("name"))
                for (k in listOf("ms", "fps", "ssim", "cores")) if (o.has(k)) append("  $k ${o.get(k)}")
                appendLine()
                if (!o.getBoolean("ok")) o.optString("detail").takeIf { it.isNotBlank() }?.let { appendLine("    " + it.take(300)) }
            }
        }
    }

    private fun save() { File(file.path + ".tmp").apply { writeText(json.toString()) }.renameTo(file) }
}
