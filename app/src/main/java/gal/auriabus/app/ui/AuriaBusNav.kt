package gal.auriabus.app.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import gal.auriabus.app.AuriaBusApp
import gal.auriabus.app.R
import gal.auriabus.app.ui.data.DataScreen
import gal.auriabus.app.ui.favorites.FavoritesScreen
import gal.auriabus.app.ui.lines.LineDetailScreen
import gal.auriabus.app.ui.lines.LinesScreen
import gal.auriabus.app.ui.map.MapScreen
import gal.auriabus.app.ui.notices.NoticesScreen
import gal.auriabus.app.ui.stop.StopScreen
import gal.auriabus.app.ui.theme.BrandTeal

private data class Tab(val route: String, val label: Int, val icon: ImageVector)

private val TABS = listOf(
    Tab("map", R.string.tab_map, Icons.Filled.Map),
    Tab("lines", R.string.tab_lines, Icons.Filled.DirectionsBus),
    Tab("favorites", R.string.tab_favorites, Icons.Filled.Star),
    Tab("notices", R.string.tab_notices, Icons.Filled.Campaign),
)

@Composable
fun AuriaBusNav() {
    val container = (LocalContext.current.applicationContext as AuriaBusApp).container
    // null mientras se consulta la base de datos; 0 = todavía no se ha descargado la red.
    val stopCount by container.lines.stopCount.collectAsStateWithLifecycle(initialValue = null)

    // Avisos de Avanza sin leer: se avisa con una chapa sobre la pestaña.
    val unreadNotices by container.notices.unreadCount.collectAsStateWithLifecycle(initialValue = 0)

    when (stopCount) {
        null -> Box(Modifier.fillMaxSize().background(BrandTeal))
        0 -> DataScreen(onBack = null)
        else -> MainScaffold(unreadNotices)
    }
}

@Composable
private fun MainScaffold(unreadNotices: Int) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "map"

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (TABS.any { it.route == route }) {
                NavigationBar {
                    TABS.forEach { tab ->
                        val badge = if (tab.route == "notices") unreadNotices else 0
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.openTab(tab.route) },
                            icon = {
                                BadgedBox(
                                    badge = { if (badge > 0) Badge { Text(badge.toString()) } },
                                    content = { Icon(tab.icon, contentDescription = null) },
                                )
                            },
                            label = { Text(stringResource(tab.label)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "map", modifier = Modifier.padding(padding)) {
            composable("map") {
                MapScreen(onOpenStop = { nav.navigate("stop/${Uri.encode(it)}") }, onOpenData = { nav.navigate("data") })
            }
            composable("lines") {
                LinesScreen(onOpenLine = { nav.navigate("line/${Uri.encode(it)}") }, onOpenData = { nav.navigate("data") })
            }
            composable("favorites") {
                FavoritesScreen(onOpenStop = { nav.navigate("stop/${Uri.encode(it)}") })
            }
            composable("notices") {
                NoticesScreen()
            }
            composable("line/{name}") { entry ->
                LineDetailScreen(
                    lineName = entry.arguments?.getString("name").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onOpenStop = { nav.navigate("stop/${Uri.encode(it)}") },
                )
            }
            composable("stop/{id}") { entry ->
                StopScreen(stopId = entry.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
            }
            composable("data") {
                DataScreen(onBack = { nav.popBackStack() })
            }
        }
    }
}

private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
