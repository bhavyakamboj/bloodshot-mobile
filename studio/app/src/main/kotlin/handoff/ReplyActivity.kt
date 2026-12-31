package studio.bloodshot.handoff

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.bloodshot.Studio
import studio.bloodshot.StudioApp
import studio.bloodshot.ai.handoff.Reply
import studio.bloodshot.ui.ReplyView
import studio.bloodshot.ui.StudioTheme

/** Opens when an assistant's reply is shared to the studio. The text may come from any app, so nothing happens without a tap here. */
class ReplyActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        val text = intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT).orEmpty().take(500_000)
        setContent { StudioTheme { Surface(Modifier.fillMaxSize()) {
            val read by produceState<Result<Pair<Studio, Reply>>?>(null) { value = withContext(Dispatchers.IO) { runCatching { (application as StudioApp).studio.let { it to it.replies.read(text) } } } }
            val r = read
            if (r == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            else r.onFailure { Text("The studio couldn't read this: ${it.message}", Modifier.safeDrawingPadding()) }.onSuccess { (studio, reply) ->
                ReplyView(studio, reply) { done -> if (done != null) Toast.makeText(this, done, Toast.LENGTH_LONG).show(); finish() }
            }
        } } }
    }
}
