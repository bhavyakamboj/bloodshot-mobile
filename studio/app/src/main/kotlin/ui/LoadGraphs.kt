package studio.bloodshot.ui

import android.os.PowerManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import studio.bloodshot.Studio
import studio.bloodshot.export.Load
import studio.bloodshot.export.Monitor
import java.util.Locale

/** What the phone is doing, live, over the last minute. Watches only while it is on screen. */
@Composable
fun LoadGraphs(studio: Studio) {
    LifecycleStartEffect(studio) { val stop = studio.monitor.watch(); onStopOrDispose { stop() } }
    val all by studio.monitor.recent.collectAsState(); val now = all.lastOrNull(); val last by studio.lastRender.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("This phone, last minute", style = MaterialTheme.typography.titleSmall)
        Graph("CPU", now?.let { percent(it.cpu) }, now?.let { String.format(Locale.US, "The studio uses %.1f of %d cores", it.cpu * studio.monitor.cores, studio.monitor.cores) }, all.map { it.cpu })
        if (now != null && all.all { it.gpu == null }) Column { Text("GPU", style = MaterialTheme.typography.labelLarge); Text("This phone doesn't tell apps how busy its graphics chip is.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else Graph("GPU", now?.gpu?.let(::percent), now?.let { "The whole phone" }, all.map { it.gpu })
        Graph("Memory", now?.let { percent(it.memoryShare) }, now?.let { "${gb(it.memory)} of ${gb(it.memoryTotal)} GB in use, the studio ${gb(it.studioMemory)} GB" }, all.map { it.memoryShare })
        now?.let { Text("Heat: ${heat(it.heat)}", style = MaterialTheme.typography.bodyMedium) }
        last?.let { Text("Last video: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun percent(x: Float) = "${(x * 100 + .5f).toInt()}%"
private fun gb(b: Long) = String.format(Locale.US, "%.1f", b / 1e9)
private fun heat(s: Int) = when { s <= PowerManager.THERMAL_STATUS_NONE -> "normal"; s < PowerManager.THERMAL_STATUS_SEVERE -> "warm, the phone may slow down a little"; else -> "hot, the phone is slowing down" }

@Composable
private fun Graph(name: String, value: String?, detail: String?, points: List<Float?>) {
    val line = MaterialTheme.colorScheme.primary; val grid = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth().widthIn(max = 640.dp).semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) { Text(name, style = MaterialTheme.typography.labelLarge); Text(value ?: "…", style = MaterialTheme.typography.titleMedium) }
        Canvas(Modifier.fillMaxWidth().height(64.dp).padding(vertical = 4.dp).clearAndSetSemantics { contentDescription = "" }) {
            for (y in listOf(0f, .5f, 1f)) drawLine(grid, Offset(0f, size.height * y), Offset(size.width, size.height * y), 1.dp.toPx())
            val step = size.width / (Monitor.SPAN - 1); val first = Monitor.SPAN - points.size; val path = Path(); var from = -1; var end = Offset.Zero
            fun finish() { if (from >= 0) { val area = Path().apply { addPath(path); lineTo(end.x, size.height); lineTo((first + from) * step, size.height); close() }; drawPath(area, line, alpha = .12f); drawPath(path, line, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)); path.reset(); from = -1 } }
            points.forEachIndexed { i, v ->
                if (v == null) finish() else { end = Offset((first + i) * step, size.height * (1 - v)); if (from < 0) { from = i; path.moveTo(end.x, end.y) } else path.lineTo(end.x, end.y) }
            }
            val open = from >= 0; finish(); if (open) drawCircle(line, 4.dp.toPx(), end)
        }
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
