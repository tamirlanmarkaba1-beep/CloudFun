package com.cloudfun.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.Block
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*

private val TABS = listOf("rooms" to "Комнаты", "modes" to "Режимы", "worlds" to "Миры", "profile" to "Профиль")

@Composable
fun AppRoot() {
    Surface(Modifier.fillMaxSize(), color = Deepslate, contentColor = TextMain) { Content() }
}

@Composable
private fun Content() {
    val app: AppViewModel = viewModel()
    val profile by app.profile.collectAsStateWithLifecycle()
    if (profile == null) {
        Box(contentAlignment = Alignment.Center) { PixelLoader() }
        return
    }
    val navigation = rememberNavController()
    val entry by navigation.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val openRoom: (String) -> Unit = { code -> navigation.navigate("room/$code") { launchSingleTop = true } }
    val inRoom = route?.startsWith("room/") == true

    Column(Modifier.fillMaxSize()) {
        app.notice?.let { notice ->
            Row(
                Modifier.fillMaxWidth().background(Redstone).clickable { app.notice = null }.padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(notice, color = Deepslate, style = MaterialTheme.typography.labelLarge)
                Text("OK", color = Deepslate, style = MaterialTheme.typography.labelLarge)
            }
        }
        NavHost(navigation, startDestination = "rooms", modifier = Modifier.weight(1f)) {
            composable("rooms") { RoomsScreen(app, openRoom) }
            composable("modes") { ModesScreen(app, openRoom) }
            composable("worlds") { WorldsScreen(app, openRoom) }
            composable("profile") { ProfileScreen(app) }
            composable("room/{code}") { backStack ->
                val code = backStack.arguments?.getString("code").orEmpty()
                RoomScreen(app, code) { navigation.popBackStack() }
            }
        }
        if (route != null && !inRoom) {
            Row(
                Modifier.fillMaxWidth().background(CardDark).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TABS.forEach { (target, title) ->
                    val selected = route == target
                    Row(
                        Modifier
                            .weight(1f)
                            .clickable {
                                navigation.navigate(target) {
                                    popUpTo("rooms") { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            .pixelBox(if (selected) CardLight else CardDark, if (selected) Emerald else Outline, selected)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        when (target) {
                            "rooms" -> PixelIcon(PixelArt.PEOPLE, size = 20.dp)
                            "modes" -> PixelIcon(PixelArt.SWORD, size = 20.dp)
                            "worlds" -> BlockIcon(Block.GRASS, size = 20.dp)
                            else -> PixelIcon(PixelArt.FACE, size = 20.dp)
                        }
                        Text(title, color = if (selected) Emerald else TextMain, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
