package studio.bloodshot.core.tools

import kotlinx.serialization.json.*

/**
 * Checks JSON against the part of JSON Schema that our schemas use. A word it doesn't know is an error when the
 * schema loads, so a rule can't be written down and then quietly ignored.
 */
class Schema(private val root: JsonObject, private val node: JsonObject = root) {
    init { if (node === root) known(root, "#") }

    data class Problem(val at: String, val message: String)

    fun check(v: JsonElement, at: String = ""): Problem? = check(node, v, at)

    private fun check(s: JsonObject, v: JsonElement, at: String): Problem? {
        s["\$ref"]?.let { return check(resolve(it.jsonPrimitive.content), v, at) }
        s["type"]?.let { t ->
            val types = if (t is JsonArray) t.map { it.jsonPrimitive.content } else listOf(t.jsonPrimitive.content)
            if (types.none { fits(it, v) }) return Problem(at, "expected ${types.joinToString(" or ")}")
        }
        s["enum"]?.let { if (v !in it.jsonArray) return Problem(at, "expected one of ${it.jsonArray.joinToString { e -> e.toString().trim('"') }}") }
        when (v) {
            is JsonObject -> {
                val props = s["properties"]?.jsonObject.orEmpty()
                for (r in s["required"]?.jsonArray.orEmpty()) if (r.jsonPrimitive.content !in v) return Problem(join(at, r.jsonPrimitive.content), "is required")
                for ((k, x) in v) {
                    val p = props[k] ?: s["additionalProperties"] ?: continue
                    if (p is JsonPrimitive) { if (!p.boolean) return Problem(join(at, k), "is not a known field") } else check(p.jsonObject, x, join(at, k))?.let { return it }
                }
            }
            is JsonArray -> {
                s["minItems"]?.let { if (v.size < it.jsonPrimitive.int) return Problem(at, "needs at least ${it.jsonPrimitive.int} entries") }
                s["maxItems"]?.let { if (v.size > it.jsonPrimitive.int) return Problem(at, "allows at most ${it.jsonPrimitive.int} entries") }
                if (s["uniqueItems"]?.jsonPrimitive?.boolean == true && v.toSet().size != v.size) return Problem(at, "has a repeated entry")
                s["items"]?.let { i -> v.forEachIndexed { n, x -> check(i.jsonObject, x, "$at[$n]")?.let { return it } } }
            }
            is JsonPrimitive -> if (v.isString) {
                val n = v.content.codePointCount(0, v.content.length)
                s["minLength"]?.let { if (n < it.jsonPrimitive.int) return Problem(at, "needs at least ${it.jsonPrimitive.int} characters") }
                s["maxLength"]?.let { if (n > it.jsonPrimitive.int) return Problem(at, "allows at most ${it.jsonPrimitive.int} characters") }
                s["pattern"]?.let { if (!Regex(it.jsonPrimitive.content).containsMatchIn(v.content)) return Problem(at, "has the wrong form") }
            } else v.doubleOrNull?.let { d ->
                s["minimum"]?.let { if (d < it.jsonPrimitive.double) return Problem(at, "must be at least ${it.jsonPrimitive.content}") }
                s["maximum"]?.let { if (d > it.jsonPrimitive.double) return Problem(at, "must be at most ${it.jsonPrimitive.content}") }
            }
        }
        return null
    }

    private fun fits(type: String, v: JsonElement) = when (type) {
        "object" -> v is JsonObject
        "array" -> v is JsonArray
        "string" -> v is JsonPrimitive && v.isString
        "integer" -> v is JsonPrimitive && !v.isString && v.longOrNull != null
        "number" -> v is JsonPrimitive && !v.isString && v.booleanOrNull == null && v.doubleOrNull != null
        "boolean" -> v is JsonPrimitive && !v.isString && v.booleanOrNull != null
        "null" -> v is JsonNull
        else -> false
    }

    private fun resolve(ref: String): JsonObject {
        require(ref.startsWith("#/\$defs/")) { "can't follow $ref" }
        return root["\$defs"]?.jsonObject?.get(ref.removePrefix("#/\$defs/"))?.jsonObject ?: error("$ref doesn't exist")
    }

    private fun known(s: JsonObject, at: String) {
        for ((k, v) in s) when (k) {
            "properties", "\$defs" -> for ((n, x) in v.jsonObject) known(x.jsonObject, "$at/$k/$n")
            "items" -> known(v.jsonObject, "$at/$k")
            "additionalProperties" -> if (v is JsonObject) known(v, "$at/$k")
            "\$ref" -> resolve(v.jsonPrimitive.content)
            "pattern" -> Regex(v.jsonPrimitive.content)
            in WORDS -> {}
            else -> error("$at uses '$k', which isn't checked")
        }
    }

    private fun join(at: String, k: String) = if (at.isEmpty()) k else "$at.$k"

    companion object {
        private val WORDS = setOf("\$schema", "\$id", "title", "description", "type", "enum", "required", "minItems", "maxItems", "uniqueItems",
            "minLength", "maxLength", "minimum", "maximum", "default")
        private fun load(name: String) = Json.parseToJsonElement(Schema::class.java.getResource("/schemas/$name")!!.readText())

        /** The film entities from data-model.md, by name. */
        val entities: Map<String, Schema> by lazy {
            val r = load("entities.json").jsonObject
            Schema(r); r.getValue("\$defs").jsonObject.mapValues { Schema(r, it.value.jsonObject) }
        }
        /** The studio tools, in the shape AI services expect: name, description and input. */
        val tools: Map<String, JsonObject> by lazy { load("tools.json").jsonObject.getValue("tools").jsonArray.associate { it.jsonObject.getValue("name").jsonPrimitive.content to it.jsonObject } }
        val inputs: Map<String, Schema> by lazy { tools.mapValues { Schema(it.value.getValue("input").jsonObject) } }
    }
}
