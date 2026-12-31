package studio.bloodshot.core.document

import java.security.SecureRandom
import java.util.UUID

object Ids {
    private val random = SecureRandom()

    /** A UUIDv7: starts with the time, so IDs made later sort later. */
    fun new(now: Long = System.currentTimeMillis()): String {
        val hi = (now shl 16) or 0x7000L or (random.nextLong() and 0x0FFF)
        val lo = (random.nextLong() ushr 2) or Long.MIN_VALUE
        return UUID(hi, lo).toString()
    }

    private val shape = Regex("[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
    fun valid(id: String) = shape.matches(id)
}
