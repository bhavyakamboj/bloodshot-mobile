package studio.bloodshot.ui

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.bloodshot.*
import studio.bloodshot.R
import studio.bloodshot.core.document.*
import studio.bloodshot.core.storage.Film
import studio.bloodshot.core.storage.ProjectEntry
import studio.bloodshot.render.worker.RenderFailed
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val SHAPES = listOf("Wide 16:9" to Canvas(1920, 1080), "Tall 9:16" to Canvas(1080, 1920), "Square 1:1" to Canvas(1080, 1080), "Portrait 4:5" to Canvas(1080, 1350))
private val WHEN = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private fun local(time: String) = Instant.parse(time).atZone(ZoneId.systemDefault()).format(WHEN)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmsScreen(studio: Studio, open: (String) -> Unit) {
    var films by remember { mutableStateOf<List<ProjectEntry>?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { films = withContext(Dispatchers.IO) { studio.films.list() } }
    Scaffold(topBar = { TopAppBar({ Text("Films") }) }, contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End),
        // A screen reader hears this button's icon, not its text.
        floatingActionButton = { ExtendedFloatingActionButton({ Text("New film") }, { Icon(painterResource(R.drawable.ic_add), "New film") }, { asking = true }) }) { pad ->
        val all = films
        LazyVerticalGrid(GridCells.Adaptive(280.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (all != null && all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("No films yet. Make one to try the editor and the renderer on this device.", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(all.orEmpty(), key = { it.id }) { f ->
                Card({ open(f.id) }, Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(f.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${SHAPES.first { it.second == f.canvas }.first}  ·  ${local(f.changedAt)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            for (why in studio.damaged.values) item(span = { GridItemSpan(maxLineSpan) }) { Text("One film can't be opened: $why", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (asking) NewFilm(studio, { asking = false }) { asking = false; open(it) }
}

@Composable
private fun NewFilm(studio: Studio, close: () -> Unit, made: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var title by rememberSaveable { mutableStateOf("") }
    var shape by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    AlertDialog(close, title = { Text("New film") }, dismissButton = { TextButton(close) { Text("Cancel") } },
        confirmButton = {
            Button({ busy = true; scope.launch {
                runCatching { withContext(Dispatchers.IO) { studio.create(title.trim(), SHAPES[shape].second).project.id } }.onSuccess(made).onFailure { problem = it.message; busy = false }
            } }, enabled = title.isNotBlank() && !busy) { Text(if (busy) "Making it…" else "Make film") }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Title") }, supportingText = { Text("Also the first words on screen") }, singleLine = true)
                Column(Modifier.selectableGroup().padding(top = 8.dp)) {
                    SHAPES.forEachIndexed { i, (name, _) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(shape == i, role = Role.RadioButton) { shape = i }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(shape == i, null); Text(name, Modifier.padding(start = 12.dp))
                        }
                    }
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        })
}

private sealed interface Frame { object Drawing : Frame; class Ready(val image: ImageBitmap, val ms: Long) : Frame; class Failed(val why: String) : Frame }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilmScreen(studio: Studio, id: String, back: () -> Unit) {
    val opened by produceState<Result<Film>?>(null, id) { value = withContext(Dispatchers.IO) { runCatching { studio.open(id) } } }
    Scaffold(topBar = { TopAppBar({ Text(opened?.getOrNull()?.project?.title ?: "Film", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(back) { Icon(painterResource(R.drawable.ic_back), "Back to films") } }) },
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            opened?.onFailure { Text("This film can't be opened: ${it.message}", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }?.onSuccess { FilmBody(studio, it) }
        }
    }
}

@Composable
private fun FilmBody(studio: Studio, film: Film) {
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(film.log.revisions) }
    var words by rememberSaveable { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var at by rememberSaveable { mutableIntStateOf(48) }
    var dragged by remember { mutableFloatStateOf(48f) }
    var frame by remember { mutableStateOf<Frame>(Frame.Drawing) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val head = history.last().id

    LaunchedEffect(head) { saved = withContext(Dispatchers.IO) { studio.wordsOf(film) }; words = saved }
    LaunchedEffect(head, at) {
        frame = Frame.Drawing
        frame = withContext(Dispatchers.IO) {
            val t0 = System.nanoTime()
            runCatching { film.snapshot(head); studio.worker.still(film.dir, head, at, 1600, 1600) }.fold(
                { Frame.Ready(BitmapFactory.decodeByteArray(it, 0, it.size).asImageBitmap(), (System.nanoTime() - t0) / 1_000_000) },
                { Frame.Failed(if (it is RenderFailed) "Drawing failed (${it.code}): ${it.message}" else "Drawing failed: ${it.message}") })
        }
    }
    fun change(f: () -> EditResult) { busy = true; scope.launch {
        val r = withContext(Dispatchers.IO) { runCatching(f) }
        busy = false; history = film.log.revisions
        note = r.fold({ if (it is EditResult.Refused) "Not changed: ${it.message}" else if (it is EditResult.Stale) "The film changed meanwhile. Try again." else null }, { "Not changed: ${it.message}" })
    } }

    val picture: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            val c = film.project.canvas
            Box(Modifier.weight(1f, false).fillMaxWidth(), Alignment.Center) {
                Box(Modifier.aspectRatio(c.width / c.height.toFloat(), c.height > c.width).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerLowest), Alignment.Center) {
                    when (val f = frame) {
                        is Frame.Drawing -> CircularProgressIndicator()
                        is Frame.Ready -> Image(f.image, "Frame $at of the film", Modifier.fillMaxSize())
                        is Frame.Failed -> Text(f.why, Modifier.padding(16.dp).verticalScroll(rememberScrollState()), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    }
                }
            }
            Slider(dragged, { dragged = it }, valueRange = 0f..95f, onValueChangeFinished = { at = dragged.toInt() }, modifier = Modifier.semantics { contentDescription = "Moment in the film" })
            Text("%.1f of 4.0 seconds".format(dragged / 24) + ((frame as? Frame.Ready)?.let { "  ·  drawn on this device in %.1f s".format(it.ms / 1000f) } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val side: @Composable (Modifier) -> Unit = { m ->
        LazyColumn(m, contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(words ?: "", { words = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Words on screen") }, enabled = words != null)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ val w = words!!.trim(); change { studio.changeWords(film, w) } }, enabled = !busy && !words.isNullOrBlank() && words != saved) { Text("Change") }
                    // The first two entries made the film, so there is nothing before them to go back to.
                    OutlinedButton({ change { film.undo(head, Ids.new(), "user") } }, enabled = !busy && history.size > 2) {
                        Icon(painterResource(R.drawable.ic_undo), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Undo")
                    }
                }
                note?.let { Text(it, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
            }
            item { Text("History", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium) }
            items(history.asReversed(), key = { it.id }) { r ->
                Column(Modifier.fillMaxWidth()) {
                    Text(r.summary); Text(local(r.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (LocalWide.current) Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { picture(Modifier.weight(1.8f).fillMaxHeight()); side(Modifier.weight(1f).fillMaxHeight()) }
    else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { picture(Modifier.weight(1f, false)); side(Modifier.weight(1f)) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(studio: Studio) {
    val engine by produceState("Checking…") { value = withContext(Dispatchers.IO) { studio.engine.guide(null).let { if (it.ok) "Working" else "Not working: ${it.message}" } } }
    Scaffold(topBar = { TopAppBar({ Text("Settings") }) }, contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((k, v) in listOf("Version" to BuildConfig.VERSION_NAME, "Device" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", "Film engine" to engine,
                "Privacy" to "This version has no access to the internet. Films stay on this device and aren't backed up.")) Column {
                Text(k, style = MaterialTheme.typography.titleSmall); Text(v, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
