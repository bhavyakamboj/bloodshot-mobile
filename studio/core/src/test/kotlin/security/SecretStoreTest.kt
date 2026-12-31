package studio.bloodshot.core.security

import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator
import kotlin.test.*

class SecretStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val file by lazy { File(tmp.root, "secrets.json") }
    private fun store(r: Redactor = Redactor()) = SecretStore(file, { key }, r)

    @Test fun `a key comes back after a restart and is never readable in the file`() {
        store().put("c1", Secret("my-private-key-123"))
        assertEquals("my-private-key-123", store().get("c1")!!.reveal()); assertFalse("private" in file.readText())
        assertNull(store().get("c2")); assertEquals("•••", "${store().get("c1")}")
        store().remove("c1"); assertEquals(emptySet(), store().refs()); assertFalse("c1" in file.readText())
    }

    @Test fun `the same key looks different each time`() {
        val s = store(); s.put("a", Secret("same")); val one = file.readText(); s.put("a", Secret("same")); assertNotEquals(one, file.readText())
    }

    @Test fun `an entry moved to another name or opened with another key fails`() {
        store().put("a", Secret("value")); file.writeText(file.readText().replace("\"a\"", "\"b\""))
        assertFails { store().get("b") }
        store().put("c", Secret("value"))
        assertFails { SecretStore(file, { KeyGenerator.getInstance("AES").generateKey() }, Redactor()).get("c") }
    }

    @Test fun `logs never show a key`() {
        store().put("c1", Secret("my-private-key-123"))
        val r = Redactor(); store(r)
        assertEquals("failed with [hidden key]!", r.clean("failed with my-private-key-123!"))
        assertEquals("Authorization: Bearer [hidden key]", r.clean("Authorization: Bearer abcdef123456"))
        assertEquals("x-api-key: [hidden key]", r.clean("x-api-key: abcdef123456"))
        for (k in listOf("sk-or-v1-0123456789abcdef0123", "sk-ant-api03-0123456789abcdef", "AIzaSyA0123456789012345678901234567890")) assertEquals("key [hidden key] end", r.clean("key $k end"))
        assertEquals("a task-force of risk-takers", r.clean("a task-force of risk-takers"))
    }
}
