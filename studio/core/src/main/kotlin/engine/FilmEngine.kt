package studio.bloodshot.core.engine

import kotlinx.serialization.json.*
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The engine's answer: its JSON, unchanged. */
class EngineReply(val json: JsonObject) {
    val ok get() = json["ok"]?.jsonPrimitive?.booleanOrNull == true
    val code get() = text("code") ?: "failed"
    val message get() = text("message") ?: "the engine gave no reason"
    val field get() = text("field")
    private fun text(k: String) = (json[k] as? JsonPrimitive)?.contentOrNull

    /** For an accepted edit: the new film, how to undo it, its fingerprint, and the frames it changed (end not included). */
    val film get() = json.getValue("project").jsonObject
    val undo get() = json.getValue("undo").jsonArray
    val revision get() = json.getValue("revision").jsonPrimitive.content
    val changes get() = json.getValue("changes").jsonObject
    val dirty get() = json.getValue("changes").jsonObject.getValue("dirty").jsonArray.map { it.jsonArray[0].jsonPrimitive.int until it.jsonArray[1].jsonPrimitive.int }
}

/** What the studio needs from Bloodshot's timeline tool. Nothing here writes to the film. */
interface FilmEngine {
    fun validate(film: File): EngineReply
    /** Tries [ops] on [film], all or nothing. */
    fun tryEdit(film: File, ops: JsonArray): EngineReply
    /** The engine's own guide: its list of sections, or one section. */
    fun guide(section: String?): EngineReply
}

/** Runs the timeline tool as a program. It is quick, and a crash in it can't hurt the app. */
class ProgramEngine(private val command: List<String>, private val env: Map<String, String> = emptyMap(), private val timeoutS: Long = 60) : FilmEngine {
    override fun validate(film: File) = run(film.parentFile, "validate", film.name)

    override fun tryEdit(film: File, ops: JsonArray): EngineReply {
        val f = File.createTempFile("ops", ".json", film.parentFile)
        try {
            f.writeText(ops.toString())
            return run(film.parentFile, "apply", film.name, "--ops", f.name, "--dry-run", "--with-undo")
        } finally { f.delete() }
    }

    override fun guide(section: String?) = if (section == null) run(null, "schema", "--index") else run(null, "schema", "--section", section)

    private fun run(dir: File?, vararg args: String): EngineReply {
        val pb = ProcessBuilder(command + args).directory(dir).redirectError(ProcessBuilder.Redirect.to(File("/dev/null")))
        pb.environment().putAll(env)
        val p = pb.start()
        p.outputStream.close()
        var text = ""
        val reader = thread { text = runCatching { p.inputStream.bufferedReader().readText() }.getOrDefault("") }
        if (!p.waitFor(timeoutS, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            return failure("timeout", "the engine took over $timeoutS seconds")
        }
        reader.join()
        val line = text.lineSequence().lastOrNull { it.startsWith("{") } ?: return failure("failed", "the engine stopped with code ${p.exitValue()}")
        return runCatching { EngineReply(Json.parseToJsonElement(line).jsonObject) }.getOrElse { failure("failed", "the engine's answer can't be read") }
    }

    private fun failure(code: String, message: String) =
        EngineReply(buildJsonObject { put("ok", false); put("code", code); put("message", message) })
}
