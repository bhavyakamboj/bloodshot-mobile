package studio.bloodshot

import android.app.Application
import kotlinx.serialization.json.*
import studio.bloodshot.core.document.*
import studio.bloodshot.core.engine.ProgramEngine
import studio.bloodshot.core.security.Redactor
import studio.bloodshot.core.security.SecretStore
import studio.bloodshot.core.storage.*
import studio.bloodshot.data.DeviceKey
import studio.bloodshot.data.RoomIndex
import studio.bloodshot.engine.EngineHome
import studio.bloodshot.render.worker.RenderWorkerClient
import java.io.File

class StudioApp : Application() { val studio by lazy { Studio(this) } }

/** The parts of the studio, made once. Everything here may touch the disk, so use it from a background thread. */
class Studio(app: Application) {
    private val home = EngineHome(app, "studio")
    val engine = ProgramEngine(listOf(home.timelineTool), home.env())
    val films = ProjectStore(File(app.filesDir, "films").apply { mkdirs() }, engine, RoomIndex.open(app))
    val redactor = Redactor()
    val secrets = SecretStore(File(app.noBackupFilesDir, "secrets.json"), DeviceKey::get, redactor)
    val worker = RenderWorkerClient(app, 0)
    /** Films that couldn't be opened, with the reason. */
    val damaged = films.rebuild()

    fun open(id: String) = films.open(id).also { home.beside(it.dir) }

    /** A film with the title on a warm background, to have something to look at before prompting exists. */
    fun create(title: String, canvas: Canvas): Film {
        val f = films.create(title, 24, canvas)
        home.beside(f.dir)
        val ops = buildJsonArray {
            addJsonObject { put("op", "generate"); put("id", "backdrop"); putJsonObject("source") { put("type", "gradient"); put("from", "#1B1026"); put("to", "#5A2A1E"); put("angle", 90) } }
            addJsonObject { put("op", "generate"); put("id", WORDS); put("source", words(title, canvas)) }
            for ((i, src) in listOf("backdrop", WORDS).withIndex()) addJsonObject { put("op", "add"); putJsonObject("clip") { put("id", "$src-1"); put("src", src); put("track", i); put("at", 0); put("in", 0); put("duration", 96) } }
        }
        val r = f.edit(f.log.head.id, Ids.new(), "user", "Add an opening title", ops)
        check(r is EditResult.Done) { "the opening title was refused: $r" }
        f.update { it.copy(shots = listOf(Shot(Ids.new(), 0, "Opening", "The title on its own", start = 0, duration = 96, clipIds = listOf("backdrop-1", "$WORDS-1"), status = ShotStatus.REVIEW))) }
        return f
    }

    fun changeWords(f: Film, text: String) = f.edit(f.log.head.id, Ids.new(), "user", "Change the title to “${text.take(150)}”", buildJsonArray {
        addJsonObject { put("op", "patch"); put("media", WORDS); putJsonObject("props") { put("text", text) } }
    })

    fun wordsOf(f: Film) = f.log.document["media"]?.jsonObject?.get(WORDS)?.jsonObject?.get("text")?.jsonPrimitive?.content

    private fun words(text: String, c: Canvas) = buildJsonObject {
        put("type", "text"); put("text", text); put("size", minOf(c.width, c.height) / 12); put("color", "#FFFFFF"); put("weight", "bold"); put("align", "center")
    }

    private companion object { const val WORDS = "title" }
}
