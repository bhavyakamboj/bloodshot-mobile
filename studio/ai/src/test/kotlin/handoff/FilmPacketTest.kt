package studio.bloodshot.ai.handoff

import kotlinx.serialization.json.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import studio.bloodshot.core.document.*
import studio.bloodshot.core.engine.ProgramEngine
import studio.bloodshot.core.storage.*
import studio.bloodshot.core.tools.*
import java.io.File
import kotlin.test.*

/** contracts/film-packet.md, against the real engine. */
class FilmPacketTest {
    @get:Rule val tmp = TemporaryFolder()
    private val engine = ProgramEngine(listOf(System.getenv("BLOODSHOT_PROJECT") ?: error("set BLOODSHOT_PROJECT")))
    private val start = Json.parseToJsonElement("""{"version":1,"size":[1920,1080],"rate":"24","media":{
      "bg":{"type":"gradient","from":"#1B1026","to":"#5A2A1E","angle":90},"title":{"type":"text","text":"Hello","size":96,"color":"#FFFFFF","weight":"bold","align":"center"},
      "end":{"type":"text","text":"The end","size":96,"color":"#FFFFFF","align":"center"}},"clips":[{"id":"back","src":"bg","track":0,"at":0,"in":0,"duration":96},
      {"id":"name","src":"title","track":1,"at":12,"in":0,"duration":36},{"id":"bye","src":"end","track":1,"at":48,"in":0,"duration":48}]}""").jsonObject

    private object NoIndex : ProjectIndex { override fun all() = emptyList<ProjectEntry>(); override fun put(entry: ProjectEntry) {}; override fun remove(id: String) {}; override fun replaceAll(entries: List<ProjectEntry>) {} }
    private object NoRenders : Renders {
        override fun stills(film: Film, frames: List<Int>) = emptyList<Picture>(); override fun draft(film: Film, from: Int, to: Int) = ""
        override fun final(film: Film, codec: String, quality: Int?) = ""; override fun status(film: Film, job: String): JsonObject? = null
    }
    private object NoViewer : AssetViewer { override fun picture(film: Film, asset: Asset, seconds: Double?): Picture? = null; override fun text(film: Film, asset: Asset): String? = null }

    private inner class Desk {
        val store = ProjectStore(tmp.root, engine, NoIndex)
        val film = store.create("Test film", film = start)
        val tools = StudioTools(Gatekeeper(film), engine, NoRenders, NoViewer)
        val log = PacketLog(File(tmp.root, "packets.json"))
        val importer = ReplyImporter(log) { id -> if (id == film.project.id) film to tools else null }
        fun send(app: Assistant = Assistant.CLAUDE) = PacketBuilder(log).build(film.project.id, tools, app, "Make the title red", "six frames")
        fun block(p: Packet, ops: String = RED, extra: String = "") = """{"packet":"studio.packet/1","packetId":"${p.id}","base":"${p.base}","summary":"Red title",$extra"ops":$ops}"""
        fun read(text: String) = importer.read(text, film.project.id)
        fun color() = film.log.document["media"]!!.jsonObject["title"]!!.jsonObject["color"]!!.jsonPrimitive.content
    }
    private val RED = """[{"op":"patch","media":"title","props":{"color":"#D62828"}}]"""
    private fun Reply.ready() = this as? Reply.Ready ?: error((this as? Reply.Problem)?.message ?: "$this")
    private fun Reply.problem(vararg words: String) = (this as Reply.Problem).also { p -> for (w in words) assertTrue(w in p.message, p.message) }

    @Test fun `every example in the guide works`() {
        val raw = PacketBuilder::class.java.getResource("/guide/edits.md")!!.readText()
        val d = Desk(); val examples = Regex("```ops\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(raw).map { it.groupValues[1] }.toList()
        assertEquals(8, examples.size)
        for (e in examples) { val r = d.read(d.block(d.send().packet, e)).ready(); assertTrue(d.importer.accept(r).ok, e) }
        assertTrue(engine.validate(File(d.film.dir, "project.json")).ok)
    }

    @Test fun `the message has the request, the film, the format and no file names`() {
        val d = Desk(); d.film.update { it.copy(assets = listOf(Asset(Ids.new(), "photo", AssetKind.IMAGE, file = "media/secret-name.png", state = AssetState.READY))) }
        val b = d.send()
        for (w in listOf("Make the title red", "The end", b.packet.id, d.film.log.head.id, "```bloodshot-edit", "photo", "six frames")) assertTrue(w in b.text, w)
        assertFalse("secret-name" in b.text); assertFalse(tmp.root.path in b.text)
        assertTrue(b.text.length < 20_000, "${b.text.length} characters")
        assertEquals(b.packet, PacketLog(File(tmp.root, "packets.json")).find(b.packet.id)) // survives a restart
    }

    @Test fun `a reply is found however it was copied`() {
        val d = Desk(); val p = d.send().packet; val b = d.block(p)
        for (t in listOf(b, "Here you go!\n```bloodshot-edit\n$b\n```\nAnything else?", "```json\n$b\n```", "Sure {really}. bloodshot-edit $b", b.replace('"', '\u201C').replace(":\u201C", ":\u201D"),
            b.replace(",\"ops\"", ",\n  \"ops\"").replace("}]}", "},]}"), "```bloodshot-edit\n$b\n```\nAgain, the same:\n$b", b.replace(" ", "\u00A0"))) {
            val r = d.read(t).ready(); assertEquals(listOf("The text “Hello”: colour #FFFFFF → #D62828"), r.changes, t); assertEquals("#FFFFFF", d.color()) // only a preview
        }
        assertEquals("Red title", d.read(b).ready().summary.replace('\u00A0', ' '))
    }

    @Test fun `accepting applies it once`() {
        val d = Desk(); val p = d.send().packet; val r = d.read(d.block(p)).ready()
        assertTrue(d.importer.accept(r).ok); assertEquals("#D62828", d.color()); assertEquals("ai:handoff-claude", d.film.log.head.author)
        assertIs<Reply.AlreadyDone>(d.read(d.block(p))); assertTrue(d.importer.accept(r).ok); assertEquals(2, d.film.log.revisions.size)
    }

    @Test fun `the chat can go on with the same message ID`() {
        val d = Desk(); val p = d.send().packet; d.importer.accept(d.read(d.block(p)).ready())
        val next = d.read(d.block(p, """[{"op":"remove","id":"bye"}]""")).ready()
        assertFalse(next.older); assertEquals(listOf("Removes the text “The end”"), next.changes); assertTrue(d.importer.accept(next).ok); assertEquals("#D62828", d.color())
    }

    @Test fun `an edit for an older film is tried on the new one`() {
        val d = Desk(); val p = d.send().packet
        d.film.edit(d.film.log.head.id, "mine", "user", "Shorter", Json.parseToJsonElement("""[{"op":"remove","id":"bye"}]""").jsonArray)
        assertTrue(d.read(d.block(p)).ready().older)
        assertTrue(d.read(d.block(p, """[{"op":"trim","id":"bye","start":50,"end":90}]""")).problem("no longer fits").sendAgain)
    }

    @Test fun `problems are explained, with a message to send back`() {
        val d = Desk(); val p = d.send().packet; val b = d.block(p)
        fun back(r: Reply.Problem) = assertTrue(p.id in r.correction!! && p.base in r.correction!!, r.correction)
        back(d.read(b.dropLast(12)).problem("cut off")); back(d.read("I can't do that.").problem("no edit in this text"))
        back(d.read(d.block(p, """[{"op":"remove","id":"nobody"}]""")).problem("mistake", "nobody", "ops[0]")); back(d.read(d.block(p, """[{"op":"media","id":"m","path":"/etc/passwd"}]""")).problem("paths"))
        d.read(b + d.block(p, """[{"op":"remove","id":"bye"}]""")).problem("2 different edits")
        d.read(b.replace(p.id, Ids.new())).problem("doesn't belong"); assertNull(d.read(b.replace(p.id, Ids.new())).problem().correction)
        d.read(b.replace("packet/1", "packet/9")).problem("format")
        d.film.update { it.copy(locks = setOf("title")) }; back(d.read(b).problem("Not possible", "locked"))
        assertEquals(1, d.film.log.revisions.size)
    }

    @Test fun `a reply without its ID belongs to the last message`() {
        val d = Desk(); d.send(); d.read("""{"ops":$RED}""").ready()
        assertIs<Reply.Problem>(ReplyImporter(PacketLog(File(tmp.root, "none.json"))) { null }.read("""{"ops":$RED}"""))
    }

    @Test fun `changes are described in plain words`() {
        val d = Desk(); val p = d.send().packet
        val r = d.read(d.block(p, """[{"op":"generate","id":"s","source":{"type":"solid","color":"#112233"}},{"op":"add","clip":{"id":"c","src":"s","track":3,"at":24,"in":0,"duration":24}},
          {"op":"set","id":"name","fields":{"at":0,"transform":{"tx":5}}},{"op":"patch","media":"title","props":{"text":"Bye"}},{"op":"generate","id":"x","source":{"type":"text","text":"Unused","size":20}}]""")).ready()
        assertEquals(setOf("Adds a #112233 shape from 1.0 s to 2.0 s", "The text “Hello”: words Hello → Bye", "Prepares the text “Unused”, which isn't on screen yet", "The text “Bye”: starts at 0.0 s instead of 0.5 s", "The text “Bye”: movement changes"), r.changes.toSet())
    }

    @Test fun `sounds are made on the device, and the assistant sees what they are made from`() {
        val d = Desk(); val p = d.send().packet
        fun ops(type: String) = """[{"op":"sound","id":"air","sound":{"type":"$type","seconds":2}},{"op":"add","clip":{"id":"air-1","src":"air","track":60,"at":0,"in":0,"duration":48}}]"""
        d.read(d.block(p, ops("dog"))).let { it as Reply.Problem }.let { assertTrue("there is no sound called dog" in it.message && "wind" in it.correction!!, it.message) }
        val r = d.read(d.block(p, ops("wind"))).ready(); assertEquals(listOf("Adds the sound “air” from 0.0 s to 2.0 s"), r.changes); assertTrue(d.importer.accept(r).ok)
        val sent = d.send().text; assertTrue("\"air\":{\"sound\":{\"type\":\"wind\",\"seconds\":2}}" in sent); assertFalse("media/sound" in sent)
        val again = d.read(d.block(p, """[{"op":"sound","id":"air","sound":{"type":"rain","seconds":2}}]""")).ready(); assertEquals(listOf("The sound “air”: made again"), again.changes)
        assertTrue(d.importer.accept(again).ok)
    }

    @Test fun `a black gap is pointed out, and can still be applied`() {
        val d = Desk(); val p = d.send().packet
        val r = d.read(d.block(p, """[{"op":"trim","id":"back","start":0,"end":40},{"op":"duplicate","id":"back","new_id":"back-2","track":0,"at":60}]""")).ready()
        assertEquals("The picture is black from 1.7 to 2.5 s.", r.warning); assertTrue("frames 40 to 59" in r.repair!!)
        assertNull(d.read(d.block(p)).ready().warning)
    }
}
