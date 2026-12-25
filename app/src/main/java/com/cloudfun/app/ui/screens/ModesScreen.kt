package com.cloudfun.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.GameMode
import com.cloudfun.app.ui.components.BlockButton
import com.cloudfun.app.ui.components.BlockCard
import com.cloudfun.app.ui.theme.*

@Composable
fun ModesScreen(app: AppViewModel, openRoom: (String) -> Unit) {
    var configuring by remember { mutableStateOf<GameMode?>(null) }
    Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GameMode.entries.forEach { mode ->
            val accent = when (mode) {
                GameMode.DUEL -> Redstone
                GameMode.BUILD -> Diamond
                GameMode.SURVIVAL -> Emerald
            }
            BlockCard(Modifier.weight(1f).fillMaxHeight(), border = accent) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ModeIcon(mode)
                    Text(mode.title, style = MaterialTheme.typography.titleLarge, color = accent)
                    Text(mode.description, color = TextMuted)
                }
                BlockButton("Играть", { configuring = mode }, Modifier.fillMaxWidth(), color = accent)
            }
        }
    }
    configuring?.let { mode ->
        CreateRoomDialog(mode, { configuring = null }) { title, config, net ->
            configuring = null
            app.host(title, config, net, openRoom)
        }
    }
}
