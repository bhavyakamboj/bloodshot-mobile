package studio.bloodshot.core.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable enum class TakeOrigin { @SerialName("timeline") TIMELINE, @SerialName("code") CODE, @SerialName("cloud") CLOUD, @SerialName("import") IMPORT }

/** Where AI media came from. */
@Serializable
data class Provenance(val prompt: String, val model: String, val cost: Money, val date: String)

/** A kept version of a shot: a revision of the film, or a file. Only the director deletes one. */
@Serializable
data class Take(
    val id: String,
    val shotId: String,
    val revisionId: String? = null,
    val file: String? = null,
    val label: String,
    val origin: TakeOrigin,
    val provenance: Provenance? = null,
    val notes: String = "",
) {
    init {
        require((revisionId == null) != (file == null)) { "a take is either a revision or a file" }
        require(label.isNotBlank()) { "a take needs a label" }
        require(origin != TakeOrigin.CLOUD || provenance != null) { "a cloud take must say where it came from" }
        file?.let { require(!it.startsWith("/") && ".." !in it.split("/")) { "a take's file must be inside the project" } }
    }
}
