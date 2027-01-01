package studio.bloodshot.ai.handoff

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import studio.bloodshot.core.document.Ids
import studio.bloodshot.core.tools.Caller
import studio.bloodshot.core.tools.StudioTools
import java.io.File
import java.time.Instant

/** An assistant app on this device, and how much text it takes. */
enum class Assistant(val label: String, val packageName: String, val maxText: Int) {
    CLAUDE("Claude", "com.anthropic.claude", 60_000),
    CHATGPT("ChatGPT", "com.openai.chatgpt", 30_000),
    GEMINI("Gemini", "com.google.android.apps.bard", 30_000);

    /** Its edits go through the same checks as any other AI's. */
    val caller get() = Caller("handoff-${name.lowercase()}")
}

@Serializable
data class Packet(val id: String, val film: String, val base: String, val app: Assistant, val prompt: String, val sentAt: String)

/** What was sent, so that a reply can be matched to its film. Kept on this device. */
class PacketLog(private val file: File) {
    private val all: MutableList<Packet> =
        if (file.exists()) runCatching { Json.decodeFromString<List<Packet>>(file.readText()) }.getOrDefault(emptyList()).toMutableList() else mutableListOf()

    @Synchronized fun find(id: String) = all.firstOrNull { it.id == id }
    /** The last packet for a film, for a reply that lost its ID. */
    @Synchronized fun latest(film: String?) = all.lastOrNull { film == null || it.film == film }
    @Synchronized fun of(film: String) = all.filter { it.film == film }
    @Synchronized fun add(p: Packet) = addAll(listOf(p))
    @Synchronized fun addAll(new: List<Packet>) {
        all += new.filter { n -> all.none { it.id == n.id } }
        while (all.size > 500) all.removeAt(0)
        val tmp = File(file.path + ".tmp"); tmp.writeText(Json.encodeToString<List<Packet>>(all)); check(tmp.renameTo(file)) { "can't save what was sent" }
    }
}

/** Writes the message an assistant app gets. See contracts/film-packet.md. */
class PacketBuilder(private val log: PacketLog) {
    class Built(val packet: Packet, val text: String)

    /** [pictures] says what the attached pictures show. */
    fun build(filmId: String, tools: StudioTools, app: Assistant, prompt: String, pictures: String?): Built {
        require(prompt.isNotBlank()) { "write what you want first" }
        val reply = tools.call(app.caller, "get_project", buildJsonObject { put("detail", "full") }).json
        val film = JsonObject(reply - "ok" - "revision")
        val base = reply.getValue("revision").jsonPrimitive.content
        val assets = tools.call(app.caller, "list_assets", JsonObject(emptyMap())).json.getValue("assets").jsonArray
        val p = Packet(Ids.new(), filmId, base, app, prompt.trim(), Instant.now().toString())
        val text = buildString {
            append("You are the film editor for Bloodshot Studio, an app that draws films from a list of edits. I am the director. Make the change I ask for and answer with one edit block that the app can read.\n\n")
            append("# What I want\n").append(prompt.trim()).append("\n\n")
            if (pictures != null) append("The attached picture shows $pictures.\n\n")
            append("# Your answer\nOne short sentence for me, then exactly one block like this:\n```bloodshot-edit\n")
            append("""{"packet":"studio.packet/1","packetId":"${p.id}","base":"$base","summary":"What changed, in a few plain words","ops":[ ... ]}""").append("\n```\n")
            append("Rules: valid JSON, no comments, no \"...\" left in it. Send only operations, not the whole film. All of them apply together, in order, or none do. ")
            append("Keep `packetId` and `base` as they are, also if I ask for more changes in this chat; later edits build on your earlier ones. Use only what the guide below shows. There is no internet, no other fonts and no stock footage.\n\n")
            append("# The film now\n```json\n").append(film).append("\n```\n")
            if (assets.isNotEmpty()) append("Files I added, for `{\"op\":\"media\",\"id\":\"...\",\"path\":\"asset:@handle\"}`:\n```json\n").append(assets).append("\n```\n")
            append("\n# Guide\n").append(GUIDE)
        }
        if (text.length > app.maxText) throw TooLong("This film's description is ${text.length} characters, more than the ${app.maxText} that ${app.label} takes.")
        log.add(p)
        return Built(p, text)
    }

    class TooLong(message: String) : Exception(message)

    companion object {
        val GUIDE: String by lazy { PacketBuilder::class.java.getResource("/guide/edits.md")!!.readText().replace("```ops", "```json") }
    }
}
