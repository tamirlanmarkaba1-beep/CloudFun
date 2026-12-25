package com.cloudfun.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudfun.app.R
import com.cloudfun.app.data.*
import com.cloudfun.app.net.LanCode
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun ModeIcon(mode: GameMode) {
    when (mode) {
        GameMode.DUEL -> PixelIcon(PixelArt.SWORD, size = 32.dp)
        GameMode.BUILD -> BlockIcon(Block.PLANKS, size = 32.dp)
        GameMode.SURVIVAL -> BlockIcon(Block.GRASS, size = 32.dp)
    }
}

private fun detail(config: RoomConfig): String = when (config.mode) {
    GameMode.DUEL -> "${config.teamSize}v${config.teamSize}"
    GameMode.BUILD -> config.theme
    GameMode.SURVIVAL -> "seed ${config.world.seed}"
}

@Composable
private fun RoomCard(title: String, config: RoomConfig, players: Int, footer: String, onClick: () -> Unit) {
    BlockCard(onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeIcon(config.mode)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text("${config.mode.title} · ${detail(config)}", color = TextMuted, maxLines = 1)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PixelIcon(PixelArt.PEOPLE, size = 16.dp)
            Text("$players/${config.limit} · $footer", color = Gold, maxLines = 1)
        }
    }
}

@Composable
fun RoomsScreen(app: AppViewModel, openRoom: (String) -> Unit) {
    val rooms by app.repository.rooms.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            app.refreshOnline()
            delay(8000)
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Image(
                bitmap = ImageBitmap.imageResource(R.drawable.logo),
                contentDescription = "CloudFun",
                modifier = Modifier.size(40.dp),
                filterQuality = FilterQuality.None
            )
            Text("CloudFun", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = Diamond)
            if (app.busy) PixelLoader()
            PixelTextField(code, { code = it.uppercase().take(LanCode.LENGTH) }, "Код комнаты", Modifier.width(160.dp))
            BlockButton("Войти", { app.join(code, openRoom) }, color = Diamond, enabled = !app.busy && code.length >= 6)
            BlockButton("Создать", { creating = true }, enabled = !app.busy)
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(240.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (app.onlineRooms.isEmpty()) "Онлайн-комнат пока нет" else "Онлайн-комнаты",
                    style = MaterialTheme.typography.titleMedium,
                    color = Emerald
                )
            }
            items(app.onlineRooms, key = { "online_" + it.code }) { entry ->
                RoomCard(entry.title, entry.config, entry.players, "хост ${entry.host}") {
                    app.join(entry.code, openRoom)
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Игра с ботами", style = MaterialTheme.typography.titleMedium, color = Emerald)
            }
            items(rooms.filter { it.net == NetType.OFFLINE }, key = { it.code }) { room ->
                RoomCard(room.title, room.config, room.members.size, room.code) { app.join(room.code, openRoom) }
            }
        }
    }
    if (creating) {
        CreateRoomDialog(GameMode.DUEL, { creating = false }) { title, config, net ->
            creating = false
            app.host(title, config, net, openRoom)
        }
    }
}
