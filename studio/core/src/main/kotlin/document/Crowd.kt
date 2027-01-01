package studio.bloodshot.core.document

/** Finds out how many workers at once are fastest: adds one at a time while each still brings at least a tenth more. */
class Crowd(private val most: Int) {
    @Volatile var now = 1
        private set
    /** Work a second with the number that was chosen or is being tried. */
    var speed: Double? = null
        private set
    private var best = 0.0
    private var settled = most == 1
    private var since = 0.0; private var start = -1L

    fun look(units: Long, spent: Double, room: () -> Boolean, cool: () -> Boolean) {
        if (now > 1 && !cool()) { alone(); return }
        if (start < 0 && (spent - since < WARM_UP)) return
        if (start < 0) { start = units; since = spent; return }
        if (spent - since < WATCH || units <= start) return
        val s = (units - start) / (spent - since); speed = s
        start = units; since = spent
        if (settled) return
        if (now == 1 || s > best * 1.1) { best = s; if (now < most && room()) grow(1, spent) else settled = true }
        else { settled = true; grow(-1, spent); speed = best }
    }

    private fun grow(by: Int, spent: Double) { now += by; start = -1; since = spent }

    /** Goes back to one worker for good. */
    fun alone() { now = 1; settled = true; speed = null; start = -1 }

    companion object { const val WARM_UP = 5.0; const val WATCH = 12.0 }
}
