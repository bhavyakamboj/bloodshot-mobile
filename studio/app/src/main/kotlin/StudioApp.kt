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
import studio.bloodshot.ai.handoff.PacketLog
import studio.bloodshot.export.Backups
import studio.bloodshot.export.Monitor
import studio.bloodshot.ai.handoff.ReplyImporter
import studio.bloodshot.core.tools.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Passes changes to the list on, and tells the screens. */
private class Watched(private val to: ProjectIndex, private val tell: () -> Unit) : ProjectIndex {
    override fun all() = to.all()
    override fun put(entry: ProjectEntry) { to.put(entry); tell() }
    override fun remove(id: String) { to.remove(id); tell() }
    override fun replaceAll(entries: List<ProjectEntry>) { to.replaceAll(entries); tell() }
}

/** Hand-off only edits. Tools that render for an AI come with the AIs that work inside the studio. */
private class Pictures(private val s: Studio) : Renders {
    override fun stills(film: Film, frames: List<Int>): List<Picture> { val r = film.log.head.id; film.snapshot(r); return frames.map { Picture("image/png", s.still(film, r, it, 960)) } }
    override fun draft(film: Film, from: Int, to: Int): String = later()
    override fun final(film: Film, codec: String, quality: Int?): String = later()
    override fun status(film: Film, job: String): JsonObject? = null
    private fun later(): Nothing = throw ToolError(Code.UNSUPPORTED, "only the director can render in this version")
}
private object NoViewer : AssetViewer {
    override fun picture(film: Film, asset: Asset, seconds: Double?): Picture? = null
    override fun text(film: Film, asset: Asset): String? = null
}

class StudioApp : Application() { val studio by lazy { Studio(this) } }

/** The parts of the studio, made once. Everything here may touch the disk, so use it from a background thread. */
class Studio(app: Application) {
    val home = EngineHome(app, "studio")
    val engine = ProgramEngine(listOf(home.timelineTool), home.env())
    /** Goes up whenever any film changes, so that screens read it again. */
    val changed = MutableStateFlow(0)
    val folder = File(app.filesDir, "films").apply { mkdirs() }
    val films = ProjectStore(folder, engine, Watched(RoomIndex.open(app)) { changed.update { n -> n + 1 } })
    val redactor = Redactor()
    val secrets = SecretStore(File(app.noBackupFilesDir, "secrets.json"), DeviceKey::get, redactor)
    /** One worker for looking at frames, and one for rendering videos, so that neither waits for the other. */
    val worker = RenderWorkerClient(app, 0)
    val renderWorkers = List(6) { RenderWorkerClient(app, it + 1) }
    private val settings = app.getSharedPreferences("settings", 0)
    /** Renders with as many workers as help, and with less motion blur. */
    val heavy = MutableStateFlow(settings.getBoolean("heavy", false))
    fun setHeavy(on: Boolean) { heavy.value = on; settings.edit().putBoolean("heavy", on).apply() }
    val monitor = Monitor(app)
    /** How the last video was rendered, in words. */
    val lastRender = MutableStateFlow(settings.getString("last-render", null))
    fun setLastRender(words: String) { lastRender.value = words; settings.edit().putString("last-render", words).apply() }
    val packets = PacketLog(File(app.filesDir, "packets.json"))
    val backups = Backups(app, this)
    private val desks = ConcurrentHashMap<String, StudioTools>()
    val replies = ReplyImporter(packets) { id -> runCatching { open(id) }.getOrNull()?.let { it to tools(it) } }
    /** Films that couldn't be opened, with the reason. */
    @Volatile var damaged = films.rebuild()
        private set
    fun rebuild() { damaged = films.rebuild() }

    init { backups.watch() }

    fun open(id: String) = films.open(id).also { home.beside(it.dir) }

    /** Every AI reaches a film only through these. */
    fun tools(f: Film): StudioTools = desks.getOrPut(f.project.id) { StudioTools(Gatekeeper(f), engine, Pictures(this), NoViewer) }

    /** Draws one frame. [name] is a revision, or a snapshot saved by the caller. */
    fun still(f: Film, name: String, frame: Int, size: Int): ByteArray = worker.still(f.dir, name, frame, size, size)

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

    private fun words(text: String, c: Canvas) = buildJsonObject {
        put("type", "text"); put("text", text); put("size", minOf(c.width, c.height) / 12); put("color", "#FFFFFF"); put("weight", "bold"); put("align", "center")
    }

    private companion object { const val WORDS = "title" }
}
