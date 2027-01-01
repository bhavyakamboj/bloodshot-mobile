package studio.bloodshot.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import studio.bloodshot.R
import studio.bloodshot.Studio
import studio.bloodshot.ai.handoff.Reply
import studio.bloodshot.core.document.Ids
import studio.bloodshot.core.storage.Film
import studio.bloodshot.handoff.HandoffLauncher

/** What an assistant's reply would do, before it does it. [close] gets a short message when something was done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplyView(studio: Studio, reply: Reply, close: (String?) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    BackHandler { close(null) }
    Scaffold(topBar = { TopAppBar({ Text(if (reply is Reply.Ready) "Check the edit" else "This reply can't be used") }, navigationIcon = { IconButton({ close(null) }) { Icon(painterResource(R.drawable.ic_back), "Back") } }) },
        contentWindowInsets = WindowInsets.safeDrawing) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (reply) {
                is Reply.Ready -> {
                    Text(reply.summary, style = MaterialTheme.typography.titleMedium)
                    if (reply.older) Text("The film changed after you sent it. This edit still fits, and your later changes stay.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    BeforeAndAfter(studio, reply)
                    val film by produceState<Film?>(null) { value = withContext(Dispatchers.IO) { studio.open(reply.packet.film) } }
                    film?.let { Listen(it, reply.after) }
                    reply.warning?.let { w -> Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
                        Text(w, color = MaterialTheme.colorScheme.onErrorContainer)
                        reply.repair?.let { fix -> TextButton({ HandoffLauncher(ctx, studio).copy(fix); close("Copied. Paste it into the chat.") }) { Text("Ask ${reply.packet.app.label} to fix it") } }
                    } }
                    Text("What changes", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    if (reply.changes.isEmpty()) Text("Nothing you would see or hear.")
                    reply.changes.take(40).forEach { Text("•  $it") }
                    if (reply.changes.size > 40) Text("And ${reply.changes.size - 40} more")
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ busy = true; scope.launch {
                            val r = withContext(Dispatchers.IO) { runCatching { studio.replies.accept(reply) } }; busy = false
                            r.onSuccess { if (it.ok) close("Edit applied") else problem = it.json["message"]?.jsonPrimitive?.contentOrNull }.onFailure { problem = it.message }
                        } }, enabled = !busy) { Text("Apply") }
                        OutlinedButton({ close(null) }) { Text("Don't apply") }
                    }
                }
                is Reply.AlreadyDone -> { Text("This edit was already applied, so nothing changed."); Button({ close(null) }) { Text("OK") } }
                is Reply.Problem -> {
                    Text(reply.message)
                    if (reply.sendAgain) Text("Send the film again to get an edit for how it is now.")
                    reply.correction?.let { fix ->
                        Text("You can send this back to ${reply.packet?.app?.label ?: "the assistant"}, in the same chat:")
                        Text(fix, Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                        Button({ HandoffLauncher(ctx, studio).copy(fix); close("Copied. Paste it into the chat.") }) { Text("Copy this message") }
                    } ?: OutlinedButton({ close(null) }) { Text("OK") }
                }
            }
        }
    }
}

/** The same moment before and after, in the middle of the first part that changes. */
@Composable
private fun BeforeAndAfter(studio: Studio, reply: Reply.Ready) {
    val pictures by produceState<Result<List<Pair<String, ImageBitmap?>>>?>(null, reply) {
        value = withContext(Dispatchers.IO) { runCatching {
            val film = studio.open(reply.packet.film); val now = film.log.head.id; val was = film.length; val will = Film.length(reply.after)
            val d = reply.dirty.firstOrNull() ?: (0 until will)
            val at = ((d.first + d.last) / 2).coerceIn(0, (will - 1).coerceAtLeast(0))
            fun draw(name: String) = studio.still(film, name, at, 960).let { BitmapFactory.decodeByteArray(it, 0, it.size).asImageBitmap() }
            val name = "preview-" + Ids.new(); val file = film.snapshot(name, reply.after)
            try {
                film.snapshot(now)
                listOf("Before" to if (at < was) draw(now) else null, "After" to if (will > 0) draw(name) else null)
            } finally { file.delete() }
        } }
    }
    val p = pictures
    if (p == null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { CircularProgressIndicator(Modifier.size(28.dp)); Text("Drawing the edit") }
    else p.onFailure { Text("The edit can't be drawn: ${it.message}", color = MaterialTheme.colorScheme.error) }.onSuccess { both ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            both.forEach { (label, image) -> Column(Modifier.weight(1f)) {
                if (image != null) Image(image, "$label the edit", Modifier.fillMaxWidth().aspectRatio(image.width / image.height.toFloat()).clip(MaterialTheme.shapes.small)) else Text("Nothing here yet")
                Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
        }
    }
}
