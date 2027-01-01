package studio.bloodshot.core.document

/**
 * Finds out how many workers at once are fastest: begins with [first] and adds one at a time while each still brings
 * enough more, [gain] times the speed before. Every number is watched for [watch] seconds.
 */
class Crowd(private val most: Int, first: Int = 1, private val gain: Double = 1.1, private val watch: Double = 12.0) {
    @Volatile var now = first.coerceIn(1, most)
        private set
    /** Work a second with the number that was chosen or is being tried. */
    var speed: Double? = null
        private set
    private var best = 0.0
    private var settled = now == most
    private var since = 0.0; private var start = -1L

    fun look(units: Long, spent: Double, room: () -> Boolean, cool: () -> Boolean) {
        if (now > 1 && !cool() && spent - since >= COOL_DOWN) { fewer(spent); return }
        if (start < 0 && (spent - since < WARM_UP)) return
        if (start < 0) { start = units; since = spent; return }
        if (spent - since < watch || units <= start) return
        val s = (units - start) / (spent - since); speed = s
        start = units; since = spent
        if (settled) return
        if (best == 0.0 || s > best * gain) { best = s; if (now < most && room()) grow(1, spent) else settled = true }
        else { settled = true; grow(-1, spent); speed = best }
    }

    private fun grow(by: Int, spent: Double) { now += by; start = -1; since = spent }

    /** Too much for the phone, from heat or a lack of memory: one worker less, and no more are tried. */
    fun fewer(spent: Double) { settled = true; speed = null; grow(if (now > 1) -1 else 0, spent) }

    companion object { const val WARM_UP = 5.0; const val COOL_DOWN = 10.0 }
}
