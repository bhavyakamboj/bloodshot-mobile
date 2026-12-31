package studio.bloodshot.core

import kotlinx.serialization.json.*
import org.junit.rules.TemporaryFolder
import studio.bloodshot.core.document.*
import studio.bloodshot.core.engine.ProgramEngine
import studio.bloodshot.core.storage.*

/** The real timeline tool, so these tests also notice when the engine changes its edit format. */
val engine = ProgramEngine(listOf(System.getenv("BLOODSHOT_PROJECT") ?: error("set BLOODSHOT_PROJECT")))

fun ops(json: String) = Json.parseToJsonElement(json).jsonArray
fun obj(json: String) = Json.parseToJsonElement(json).jsonObject

/** Backdrop for the whole film, title from frame 12 to 48, end card from 48 to 96. */
val FILM = obj("""{"version":1,"size":[1920,1080],"rate":"24","media":{
  "bg":{"type":"gradient","from":"#1B1026","to":"#5A2A1E","angle":90},
  "title":{"type":"text","text":"Hello","size":96,"color":"#FFFFFF","weight":"bold","align":"center"},
  "end":{"type":"text","text":"The end","size":96,"color":"#FFFFFF","align":"center"}},
  "clips":[{"id":"back","src":"bg","track":0,"at":0,"in":0,"duration":96},
  {"id":"name","src":"title","track":1,"at":12,"in":0,"duration":36},
  {"id":"bye","src":"end","track":1,"at":48,"in":0,"duration":48}]}""")

val RED = ops("""[{"op":"patch","media":"title","props":{"color":"#D62828"}}]""")
fun titleColor(film: JsonObject) = film["media"]!!.jsonObject["title"]!!.jsonObject["color"]!!.jsonPrimitive.content

class MemoryIndex : ProjectIndex {
    private val m = LinkedHashMap<String, ProjectEntry>()
    override fun all() = m.values.toList()
    override fun put(entry: ProjectEntry) { m[entry.id] = entry }
    override fun remove(id: String) { m.remove(id) }
    override fun replaceAll(entries: List<ProjectEntry>) { m.clear(); entries.forEach(::put) }
}

fun TemporaryFolder.store(index: ProjectIndex = MemoryIndex()) = ProjectStore(root, engine, index)
fun TemporaryFolder.film(store: ProjectStore = store()) = store.create("Test film", film = FILM)
fun EditResult.done() = this as? EditResult.Done ?: error("not done: $this")
fun shot(id: String, order: Int, start: Int, end: Int, clips: List<String>, status: ShotStatus = ShotStatus.PLANNED) =
    Shot(id, order, "Shot $id", start = start, duration = end - start, clipIds = clips, status = status)
