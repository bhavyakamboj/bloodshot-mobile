package studio.bloodshot.core.security

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.bloodshot.core.storage.replaceWith
import java.io.File
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A key or password. Printing it by accident shows nothing. */
class Secret(private val value: String) {
    init { require(value.isNotBlank()) { "the key is empty" } }
    /** Only for the request that needs it. */
    fun reveal() = value
    override fun toString() = "•••"
}

/**
 * Encrypted AI keys, in a file outside every film's folder. The key that encrypts them comes from [key], which on
 * Android lives in the system's Keystore and never leaves it, so a copy of this file is useless on another device.
 */
class SecretStore(private val file: File, private val key: () -> SecretKey, private val redactor: Redactor) {
    private val all: MutableMap<String, String> =
        if (file.exists()) Json.decodeFromString<Map<String, String>>(file.readText()).toMutableMap() else mutableMapOf()

    init { for (r in all.keys.toList()) runCatching { get(r) } } // so that the redactor knows them from the start

    @Synchronized
    fun put(ref: String, secret: Secret) {
        redactor.learn(secret)
        val c = Cipher.getInstance(MODE)
        c.init(Cipher.ENCRYPT_MODE, key()) // the system picks a fresh random start value every time
        c.updateAAD(ref.toByteArray())     // an entry copied under another name won't open
        all[ref] = Base64.getEncoder().encodeToString(byteArrayOf(c.iv.size.toByte()) + c.iv + c.doFinal(secret.reveal().toByteArray()))
        save()
    }

    /** Null if there is no such entry. Throws if it can't be opened, for example after a restore on a new device. */
    @Synchronized
    fun get(ref: String): Secret? {
        val b = Base64.getDecoder().decode(all[ref] ?: return null)
        val c = Cipher.getInstance(MODE)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 1, b[0].toInt()))
        c.updateAAD(ref.toByteArray())
        val from = 1 + b[0]
        return Secret(String(c.doFinal(b, from, b.size - from))).also(redactor::learn)
    }

    @Synchronized fun remove(ref: String) { if (all.remove(ref) != null) save() }
    @Synchronized fun refs(): Set<String> = all.keys.toSet()

    private fun save() = file.replaceWith(Json.encodeToString<Map<String, String>>(all))

    private companion object { const val MODE = "AES/GCM/NoPadding" }
}

/** Removes keys from anything that is about to be logged, shown or exported. */
class Redactor {
    private val known = ConcurrentHashMap.newKeySet<String>()
    fun learn(s: Secret) { known += s.reveal() }

    fun clean(text: String): String {
        var t = text
        for (k in known.sortedByDescending { it.length }) t = t.replace(k, HIDDEN)
        return LOOKS_LIKE_A_KEY.replace(t) { it.groupValues[1] + HIDDEN }
    }

    private companion object {
        const val HIDDEN = "[hidden key]"
        // Keys that were never stored here, such as one pasted into the wrong field.
        val LOOKS_LIKE_A_KEY = Regex("((?:Bearer\\s+)|(?:x-api-key\\s*[:=]\\s*)|)(?:(?<=Bearer\\s{1,4})\\S{8,}|(?<=x-api-key\\s{0,2}[:=]\\s{0,2})\\S{8,}|\\b(?:sk|rk|pk)-[A-Za-z0-9_-]{16,}|\\bAIza[A-Za-z0-9_-]{30,})", RegexOption.IGNORE_CASE)
    }
}
