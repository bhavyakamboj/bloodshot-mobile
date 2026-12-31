package studio.bloodshot.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.bloodshot.R
import studio.bloodshot.Studio

private enum class Place(val route: String, val label: String, val icon: Int) { FILMS("films", "Films", R.drawable.ic_film), SETTINGS("settings", "Settings", R.drawable.ic_settings) }

/** Room for two panes side by side: a tablet held sideways, or a large folding phone. */
val LocalWide = compositionLocalOf { false }

/** The frame around every screen: a bar at the bottom on a phone held upright, a rail at the side when there is room. */
@Composable
fun StudioScaffold(start: () -> Studio) {
    // The studio reads the films folder when it starts, which must not hold up the screen.
    val studio by produceState<Result<Studio>?>(null) { value = withContext(Dispatchers.IO) { runCatching(start) } }
    val width: Dp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    fun go(p: Place) = nav.navigate(p.route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
    fun here(p: Place) = route == p.route || p == Place.FILMS && route?.startsWith("film/") == true

    CompositionLocalProvider(LocalWide provides (width >= 840.dp)) {
        Surface(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize()) {
                if (width >= 600.dp) NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Place.entries.forEach { p -> NavigationRailItem(here(p), { go(p) }, { Icon(painterResource(p.icon), null) }, label = { Text(p.label) }) }
                }
                Column(Modifier.weight(1f)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        val s = studio
                        if (s == null) Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        else s.onFailure { Text("The studio couldn't start: ${it.message}", Modifier.safeDrawingPadding().padding(24.dp)) }.onSuccess { st ->
                            NavHost(nav, Place.FILMS.route) {
                                composable(Place.FILMS.route) { FilmsScreen(st) { nav.navigate("film/$it") } }
                                composable("film/{id}") { FilmScreen(st, it.arguments!!.getString("id")!!) { nav.popBackStack() } }
                                composable(Place.SETTINGS.route) { SettingsScreen(st) }
                            }
                        }
                    }
                    if (width < 600.dp) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                        Place.entries.forEach { p -> NavigationBarItem(here(p), { go(p) }, { Icon(painterResource(p.icon), null) }, label = { Text(p.label) }) }
                    }
                }
            }
        }
    }
}
