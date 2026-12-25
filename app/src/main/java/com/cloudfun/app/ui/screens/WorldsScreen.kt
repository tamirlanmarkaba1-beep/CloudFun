package com.cloudfun.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudfun.app.data.*
import com.cloudfun.app.ui.components.BlockButton
import com.cloudfun.app.ui.components.BlockCard
import com.cloudfun.app.ui.components.BlockIcon
import com.cloudfun.app.ui.components.PixelDialog
import com.cloudfun.app.ui.theme.*

@Composable
fun WorldsScreen(app: AppViewModel, openRoom: (String) -> Unit) {
    val worlds by app.worlds.collectAsStateWithLifecycle()
    var settings by remember { mutableStateOf(WorldSettings()) }
    var seed by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<WorldSave?>(null) }

    var net by remember { mutableStateOf(NetType.OFFLINE) }

    fun play(id: String, world: WorldSettings) {
        val config = RoomConfig(GameMode.SURVIVAL, world = world, worldId = id, limit = 4)
        app.host(world.name, config, net, openRoom)
    }

    Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BlockCard(Modifier.weight(1f).fillMaxHeight()) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Создать мир", style = MaterialTheme.typography.titleLarge)
                Text("Кто может зайти")
                ChoiceRow(NetType.entries, { it.title }, { it == net }) { net = it }
                WorldForm(settings, seed, { seed = it }) { settings = it }
                BlockButton("Сгенерировать", {
                    val created = settings.copy(
                        name = settings.name.ifBlank { "Мой мир" },
                        seed = parseSeed(seed)
                    )
                    play("w_${System.currentTimeMillis()}", created)
                }, Modifier.fillMaxWidth())
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Сохранённые миры", style = MaterialTheme.typography.titleLarge) }
            if (worlds.isEmpty()) item { Text("Пока нет ни одного мира", color = TextMuted) }
            items(worlds, key = { it.id }) { save ->
                BlockCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BlockIcon(Block.GRASS, size = 32.dp)
                        Column(Modifier.weight(1f)) {
                            Text(save.settings.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "День ${save.day} · seed ${save.settings.seed}\n" +
                                    "${save.settings.size.title} · ${save.settings.difficulty.title}",
                                color = TextMuted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BlockButton("Играть", { play(save.id, save.settings) })
                        BlockButton("Удалить", { deleting = save }, color = Redstone)
                    }
                }
            }
        }
    }
    deleting?.let { save ->
        PixelDialog("Удалить мир?", { deleting = null }, "Удалить", {
            app.deleteWorld(save.id)
            deleting = null
        }) {
            Text("«${save.settings.name}» будет удалён без возможности восстановления.")
        }
    }
}
