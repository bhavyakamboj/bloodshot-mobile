package studio.bloodshot.core.storage

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Writes [text] and waits until it is on the disk. */
internal fun File.writeSafely(text: String, append: Boolean = false) =
    FileOutputStream(this, append).use { it.write(text.toByteArray()); it.fd.sync() }

/** After this, the file holds either all of the old text or all of the new text, even if the device loses power. */
internal fun File.replaceWith(text: String) {
    val tmp = File(path + ".tmp")
    tmp.writeSafely(text)
    tmp.moveOver(this)
}

internal fun File.moveOver(target: File) {
    Files.move(toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
