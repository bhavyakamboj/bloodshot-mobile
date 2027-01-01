package studio.bloodshot.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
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
import studio.bloodshot.ai.handoff.Assistant
import studio.bloodshot.ai.handoff.Reply
import studio.bloodshot.core.document.*
import studio.bloodshot.core.storage.Film
import studio.bloodshot.core.storage.ProjectEntry
import studio.bloodshot.export.Backups
import studio.bloodshot.export.Exporter
import studio.bloodshot.export.RenderService
import studio.bloodshot.export.RenderStatus
import studio.bloodshot.handoff.HandoffLauncher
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
    val tick by studio.changed.collectAsState()
    LaunchedEffect(tick) { films = withContext(Dispatchers.IO) { studio.films.list() } }
    Scaffold(topBar = { TopAppBar({ Text("Films") }) }, contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End),
        // A screen reader hears this button's icon, not its text.
        floatingActionButton = { ExtendedFloatingActionButton({ Text("New film") }, { Icon(painterResource(R.drawable.ic_add), "New film") }, { asking = true }) }) { pad ->
        val all = films
        LazyVerticalGrid(GridCells.Adaptive(280.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (all != null && all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("No films yet. Make one to try the editor and the renderer on this device.", Modifier.padding(vertical = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (all != null && all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { RestoreFilms(studio) }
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

/** After a new install, Android asks which folder to read; it opens at the right one. */
@Composable
private fun RestoreFilms(studio: Studio) {
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { folder ->
        if (folder != null) { busy = true; scope.launch { said = withContext(Dispatchers.IO) { runCatching { studio.backups.restore(folder) }.getOrElse { "The films couldn't be read: ${it.message}" } }; busy = false } }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Had films here before? Choose the folder ${Backups.FOLDER} to bring them back.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton({ pick.launch(Backups.START) }, enabled = !busy) { Text(if (busy) "Restoring" else "Restore films") }
        said?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
}

@Composable
private fun HeavyMode(studio: Studio) {
    val on by studio.heavy.collectAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(on, role = Role.Switch) { studio.setHeavy(it) }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text("Heavy mode"); Text("Renders with everything this phone has: up to 6 parts of the film at once. It gets hot, uses more battery and keeps the screen on, and other apps may close. Applies to the next video.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, null)
    }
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

sealed interface Frame { object Drawing : Frame; class Ready(val image: ImageBitmap, val ms: Long) : Frame; class Failed(val why: String) : Frame }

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
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val launcher = remember { HandoffLauncher(ctx, studio) }
    val tick by studio.changed.collectAsState()
    val history = remember(tick) { film.log.revisions }
    val head = history.last().id
    val length = remember(head) { film.length }; val rate = film.project.rate
    var prompt by rememberSaveable { mutableStateOf("") }
    var at by rememberSaveable { mutableIntStateOf(length / 2) }
    var dragged by remember { mutableFloatStateOf(at.toFloat()) }
    var frame by remember { mutableStateOf<Frame>(Frame.Drawing) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var reply by remember { mutableStateOf<Reply?>(null) }
    var asking by remember { mutableStateOf<Assistant?>(null) }
    val now = at.coerceIn(0, (length - 1).coerceAtLeast(0))

    LaunchedEffect(head, now) {
        frame = Frame.Drawing
        frame = if (length == 0) Frame.Failed("This film is empty. Ask for a first scene below.") else withContext(Dispatchers.IO) {
            val t0 = System.nanoTime()
            runCatching { film.snapshot(head); studio.still(film, head, now, 1600) }.fold(
                { Frame.Ready(BitmapFactory.decodeByteArray(it, 0, it.size).asImageBitmap(), (System.nanoTime() - t0) / 1_000_000) },
                { Frame.Failed(if (it is RenderFailed) "Drawing failed (${it.code}): ${it.message}" else "Drawing failed: ${it.message}") })
        }
    }
    fun work(what: String, f: suspend () -> String?) { busy = what; note = null; scope.launch { note = runCatching { f() }.getOrElse { it.message }; busy = null } }
    fun send(app: Assistant) = work("Preparing the message") {
        val m = withContext(Dispatchers.IO) { launcher.prepare(film, app, prompt) }
        if (launcher.open(m)) { prompt = ""; null } else { launcher.copy(m.text); "${app.label} isn't installed or didn't open. The message is copied, so you can paste it into any assistant." }
    }
    fun ask(app: Assistant) { if (ctx.getSharedPreferences("handoff", 0).getBoolean(app.name, false)) send(app) else asking = app }

    reply?.let { ReplyView(studio, it) { done -> reply = null; note = done }; return }
    asking?.let { app ->
        AlertDialog({ asking = null }, title = { Text("Send to ${app.label}?") },
            text = { Text("This gives the ${app.label} app your request, the film's words and settings, and a picture with up to six frames. You still press send there. What happens to it afterwards follows ${app.label}'s own terms.") },
            confirmButton = { Button({ asking = null; ctx.getSharedPreferences("handoff", 0).edit().putBoolean(app.name, true).apply(); send(app) }) { Text("Continue") } },
            dismissButton = { TextButton({ asking = null }) { Text("Cancel") } })
    }

    val picture: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            val c = film.project.canvas
            Box(Modifier.weight(1f, false).fillMaxWidth(), Alignment.Center) {
                Box(Modifier.aspectRatio(c.width / c.height.toFloat(), c.height > c.width).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerLowest), Alignment.Center) {
                    when (val f = frame) {
                        is Frame.Drawing -> CircularProgressIndicator()
                        is Frame.Ready -> Image(f.image, "Frame $now of the film", Modifier.fillMaxSize())
                        is Frame.Failed -> Text(f.why, Modifier.padding(16.dp).verticalScroll(rememberScrollState()), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                    }
                }
            }
            if (length > 1) Slider(dragged.coerceIn(0f, length - 1f), { dragged = it }, valueRange = 0f..(length - 1f), onValueChangeFinished = { at = dragged.toInt() }, modifier = Modifier.semantics { contentDescription = "Moment in the film" })
            Text("%.1f of %.1f seconds".format(dragged.coerceIn(0f, length.toFloat()) / rate, length / rate.toFloat()) + ((frame as? Frame.Ready)?.let { "  ·  drawn in %.1f s".format(it.ms / 1000f) } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val side: @Composable (Modifier) -> Unit = { m ->
        LazyColumn(m, contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(prompt, { prompt = it.take(4000) }, Modifier.fillMaxWidth(), label = { Text("What should change?") }, minLines = 2, enabled = busy == null)
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Button({ ask(Assistant.CLAUDE) }, enabled = busy == null && prompt.isNotBlank()) { Text("Send to Claude") }
                    Box {
                        var open by remember { mutableStateOf(false) }
                        TextButton({ open = true }, enabled = busy == null && prompt.isNotBlank()) { Text("Other app") }
                        DropdownMenu(open, { open = false }) {
                            Assistant.entries.drop(1).forEach { a -> DropdownMenuItem({ Text(a.label) }, { open = false; ask(a) }) }
                        }
                    }
                    OutlinedButton({ work("Reading the reply") {
                        val text = launcher.paste()
                        if (text.isBlank()) "Copy the assistant's reply first, then tap Paste reply." else { reply = withContext(Dispatchers.IO) { studio.replies.read(text, film.project.id) }; null }
                    } }, enabled = busy == null) { Text("Paste reply") }
                }
                busy?.let { Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Text(it) } }
                note?.let { Text(it, Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) }
            }
            item { VideoControls(film.project.id, head, length) { Listen(film, remember(head) { film.log.document }) } }
            item {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("History", style = MaterialTheme.typography.titleMedium)
                    // The first two entries made the film, so there is nothing before them to go back to.
                    TextButton({ work("Undoing") { withContext(Dispatchers.IO) { film.undo(head, Ids.new(), "user") }.let { (it as? EditResult.Refused)?.let { r -> "Not undone: ${r.message}" } } } }, enabled = busy == null && history.size > 2) {
                        Icon(painterResource(R.drawable.ic_undo), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Undo")
                    }
                }
            }
            items(history.asReversed(), key = { it.id }) { r ->
                Column(Modifier.fillMaxWidth()) {
                    Text(r.summary); Text((if (r.author.startsWith("ai:")) "By an assistant  ·  " else "") + local(r.createdAt), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    if (LocalWide.current) Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) { picture(Modifier.weight(1.8f).fillMaxHeight()); side(Modifier.weight(1f).fillMaxHeight()) }
    else Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) { picture(Modifier.weight(1f, false)); side(Modifier.weight(1.2f)) }
}

/** Makes the video and follows it, whatever screen the render was started from. */
@Composable
private fun VideoControls(film: String, head: String, length: Int, more: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val all by RenderService.state.collectAsState(); val s = all
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { RenderService.start(ctx, film) } // works without it, only silently
    // The phone slows its graphics down with the screen off.
    val view = LocalView.current; val awake = s?.running == true && s.heavy && s.step != RenderStatus.Step.PAUSED
    DisposableEffect(awake) { view.keepScreenOn = awake; onDispose { view.keepScreenOn = false } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (s != null && s.film == film) {
            Text(RenderService.words(s) + if (s.step == RenderStatus.Step.DONE && s.revision != head) ". The film has changed since." else "", Modifier.semantics { if (!s.running) liveRegion = LiveRegionMode.Polite },
                color = if (s.step == RenderStatus.Step.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (s.running) LinearProgressIndicator({ s.done / s.total.toFloat() }, Modifier.fillMaxWidth().padding(vertical = 4.dp))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s != null && s.film == film && s.running) {
                if (s.step == RenderStatus.Step.DRAWING) OutlinedButton({ RenderService.tell(ctx, RenderService.PAUSE) }) { Text("Pause") }
                if (s.step == RenderStatus.Step.PAUSED) OutlinedButton({ RenderService.tell(ctx, RenderService.RESUME) }) { Text("Resume") }
                if (s.step != RenderStatus.Step.FINISHING) TextButton({ RenderService.tell(ctx, RenderService.CANCEL) }) { Text("Cancel") }
            } else {
                if (s?.saved != null && s.film == film) {
                    Button({ runCatching { ctx.startActivity(Exporter.play(s.saved)) } }) { Text("Play video") }
                    OutlinedButton({ ctx.startActivity(Exporter.share(s.saved)) }) { Text("Share") }
                }
                if (s?.saved == null || s.film != film || s.revision != head) FilledTonalButton({
                    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS) else RenderService.start(ctx, film)
                }, enabled = length > 0 && s?.running != true) { Text(if (s?.running == true) "Another film is rendering" else "Make video") }
            }
            more()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(studio: Studio) {
    val engine by produceState("Checking…") { value = withContext(Dispatchers.IO) { studio.engine.guide(null).let { if (it.ok) "Working" else "Not working: ${it.message}" } } }
    Scaffold(topBar = { TopAppBar({ Text("Settings") }) }, contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End)) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            HeavyMode(studio)
            LoadGraphs(studio)
            Column { Text("Your films", style = MaterialTheme.typography.titleSmall); RestoreFilms(studio) }
            for ((k, v) in listOf("Version" to BuildConfig.VERSION_NAME, "Device" to "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", "Film engine" to engine,
                "Privacy" to "This version has no access to the internet. Films stay on this device, with a copy of each in ${Backups.FOLDER}, where apps that you let read all files can see it. When you send a film to an assistant app, that app gets what you confirm.")) Column {
                Text(k, style = MaterialTheme.typography.titleSmall); Text(v, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
