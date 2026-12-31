package studio.bloodshot.core.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable enum class ShotSource { @SerialName("timeline") TIMELINE, @SerialName("code") CODE, @SerialName("generated") GENERATED }

@Serializable enum class ShotStatus {
    @SerialName("planned") PLANNED, @SerialName("building") BUILDING, @SerialName("review") REVIEW, @SerialName("approved") APPROVED
}

/** One shot. [start] and [duration] are frames at the film's rate. */
@Serializable
data class Shot(
    val id: String,
    val order: Int,
    val title: String,
    val intent: String = "",
    val framing: String = "",
    val movement: String = "",
    val sound: String = "",
    val continuity: String = "",
    val start: Int,
    val duration: Int,
    val source: ShotSource = ShotSource.TIMELINE,
    val clipIds: List<String> = emptyList(),
    val selectedTakeId: String? = null,
    val status: ShotStatus = ShotStatus.PLANNED,
) {
    init {
        require(order >= 0) { "a shot's order can't be negative" }
        require(title.isNotBlank() && title.length <= 120) { "a shot's title needs 1 to 120 characters" }
        for (t in listOf(intent, framing, movement, sound, continuity)) require(t.length <= 1000) { "shot notes are limited to 1,000 characters each" }
        require(start >= 0 && duration >= 1) { "a shot needs at least one frame" }
    }

    val end get() = start + duration

    /** planned → building → review → approved, one step at a time. Editing is the only way back. */
    fun advance(to: ShotStatus): Shot {
        require(to.ordinal == status.ordinal + 1) { "a shot can't go from $status to $to" }
        return copy(status = to)
    }

    /** After any change to the shot's picture or sound. */
    fun edited() = when (status) {
        ShotStatus.APPROVED -> copy(status = ShotStatus.REVIEW)
        ShotStatus.PLANNED -> copy(status = ShotStatus.BUILDING)
        else -> this
    }
}
