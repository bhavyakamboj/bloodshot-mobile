package studio.bloodshot.core.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable enum class AssetKind {
    @SerialName("video") VIDEO, @SerialName("image") IMAGE, @SerialName("vector") VECTOR, @SerialName("audio") AUDIO,
    @SerialName("font") FONT, @SerialName("subtitle") SUBTITLE, @SerialName("document") DOCUMENT
}
@Serializable enum class AssetRole {
    @SerialName("footage") FOOTAGE, @SerialName("style") STYLE, @SerialName("character") CHARACTER, @SerialName("location") LOCATION,
    @SerialName("brand") BRAND, @SerialName("music") MUSIC, @SerialName("script") SCRIPT
}
@Serializable enum class CloudPolicy { @SerialName("ask") ASK, @SerialName("never") NEVER, @SerialName("allowed") ALLOWED }
@Serializable enum class AssetState { @SerialName("importing") IMPORTING, @SerialName("ready") READY, @SerialName("failed") FAILED, @SerialName("missing") MISSING }

@Serializable
data class Probe(
    val bytes: Long, val durationMs: Long? = null, val rate: String? = null, val width: Int? = null, val height: Int? = null,
    val rotation: Int = 0, val color: String? = null, val channels: Int? = null,
)

/** A file the film can use. [file] is relative to the project folder and is never shown to an AI, which only sees [handle]. */
@Serializable
data class Asset(
    val id: String,
    val handle: String,
    val kind: AssetKind,
    val roles: Set<AssetRole> = emptySet(),
    val file: String,
    /** The system's address of a linked original, or null when the file was copied in. */
    val link: String? = null,
    val sha256: String? = null,
    val probe: Probe? = null,
    val proxy: String? = null,
    val rights: String? = null,
    val cloudPolicy: CloudPolicy = CloudPolicy.ASK,
    val state: AssetState = AssetState.IMPORTING,
) {
    init {
        require(HANDLE.matches(handle)) { "a handle uses a-z, 0-9, _ and -, up to 32 characters" }
        for (f in listOfNotNull(file, proxy)) require(!f.startsWith("/") && ".." !in f.split("/")) { "an asset's file must be inside the project" }
    }

    /** What the engine should read. */
    val source get() = proxy ?: file

    companion object { val HANDLE = Regex("[a-z0-9_-]{1,32}") }
}
