package studio.bloodshot.core.document

import kotlinx.serialization.Serializable

@Serializable
data class Canvas(val width: Int, val height: Int) {
    init { require(width to height in SIZES || large) { "unsupported canvas ${width}x$height" } }

    /** The 4K sizes, which need a device that can draw them. */
    val large get() = width % 2 == 0 && height % 2 == 0 && (width / 2 to height / 2) in SIZES

    companion object { val SIZES = setOf(1920 to 1080, 1080 to 1920, 1080 to 1080, 1080 to 1350) }
}

/** Money in millionths of the currency's unit, so sums stay exact. */
@Serializable
data class Money(val micros: Long = 0, val currency: String = "USD") {
    init { require(micros >= 0) { "an amount can't be negative" }; require(Regex("[A-Z]{3}").matches(currency)) { "unknown currency $currency" } }
}

/** Everything about a film that the engine doesn't know. Saved as studio.json, beside the engine's project.json. */
@Serializable
data class Project(
    val id: String,
    val title: String,
    val rate: Int,
    val canvas: Canvas,
    val headRevision: String,
    val connectionId: String? = null,
    val kitId: String? = null,
    /** Shots, layers (clips, media or groups) or "kit" that AI edits may not touch. Only the director changes this. */
    val locks: Set<String> = emptySet(),
    /** Zero means paid actions are off. */
    val spendLimit: Money = Money(),
    val shots: List<Shot> = emptyList(),
    val takes: List<Take> = emptyList(),
    val assets: List<Asset> = emptyList(),
) {
    init {
        require(Ids.valid(id)) { "bad project ID" }
        require(title.isNotBlank() && title.length <= 120) { "the title needs 1 to 120 characters" }
        require(rate in RATES) { "the frame rate must be one of $RATES" }
        unique("shot", shots.map { it.id }); unique("shot order", shots.map { it.order })
        unique("take", takes.map { it.id }); unique("asset", assets.map { it.id }); unique("asset handle", assets.map { it.handle })
        require(KIT !in locks || kitId != null) { "this film has no kit to lock" }
        val shotIds = shots.mapTo(HashSet()) { it.id }
        val takeShots = takes.associate { it.id to it.shotId }
        for (t in takes) require(t.shotId in shotIds) { "take ${t.id} belongs to an unknown shot" }
        for (s in shots) s.selectedTakeId?.let { require(takeShots[it] == s.id) { "shot '${s.title}' selects a take it doesn't have" } }
    }

    fun shot(id: String) = shots.firstOrNull { it.id == id }
    fun asset(handle: String) = assets.firstOrNull { it.handle == handle }

    private fun unique(what: String, all: List<Any>) = require(all.toSet().size == all.size) { "two entries share one $what" }

    companion object {
        val RATES = setOf(24, 25, 30, 60)
        const val KIT = "kit"
    }
}
