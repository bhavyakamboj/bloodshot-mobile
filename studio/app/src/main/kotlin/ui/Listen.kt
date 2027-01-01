package studio.bloodshot.ui

import android.media.MediaPlayer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import studio.bloodshot.core.sound.Sounds
import studio.bloodshot.core.storage.Film
import java.io.File

/** Plays the sound of a whole film without its pictures. Shows nothing for a silent film. */
@Composable
fun Listen(film: Film, doc: JsonObject) {
    if (remember(doc) { Sounds.clips(doc).isEmpty() }) return
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var player by remember(doc) { mutableStateOf<MediaPlayer?>(null) }; var busy by remember(doc) { mutableStateOf(false) }; var failed by remember(doc) { mutableStateOf(false) }
    fun stop() { player?.release(); player = null }
    DisposableEffect(doc) { onDispose { player?.release() } }
    OutlinedButton({
        if (player != null) stop() else { busy = true; scope.launch {
            val p = withContext(Dispatchers.IO) { runCatching {
                val f = File(ctx.cacheDir, "listen.wav"); Sounds(film.dir).mix(doc, Film.length(doc))!!.write(f)
                MediaPlayer().apply { setDataSource(f.path); prepare() }
            } }
            busy = false; failed = p.isFailure
            p.onSuccess { it.setOnCompletionListener { stop() }; it.start(); player = it }
        } }
    }, enabled = !busy) { Text(if (busy) "Mixing the sound" else if (player != null) "Stop sound" else if (failed) "Sound can't be played" else "Play sound") }
}
