package com.cloudfun.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cloudfun.app.data.*
import com.cloudfun.app.modes.buildbattle.THEMES
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.TextMuted
import kotlin.random.Random

@Composable
fun <T> ChoiceRow(options: List<T>, label: (T) -> String, selected: (T) -> Boolean, onClick: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { option -> Choice(label(option), selected(option), { onClick(option) }) }
    }
}

/** Поля настройки мира: используются в диалоге комнаты и на вкладке миров. */
@Composable
fun WorldForm(value: WorldSettings, seedText: String, onSeed: (String) -> Unit, onChange: (WorldSettings) -> Unit) {
    PixelTextField(value.name, { onChange(value.copy(name = it.take(24))) }, "Название мира", Modifier.fillMaxWidth())
    PixelTextField(seedText, { onSeed(it.take(32)) }, "Seed (пусто — случайный)", Modifier.fillMaxWidth())
    Text("Размер")
    ChoiceRow(WorldSize.entries, { it.title }, { it == value.size }) { onChange(value.copy(size = it)) }
    Text("Биомы")
    ChoiceRow(Biome.entries, { it.title }, { it in value.biomes }) { biome ->
        val next = if (biome in value.biomes) value.biomes - biome else value.biomes + biome
        if (next.isNotEmpty()) onChange(value.copy(biomes = next))
    }
    Choice(if (value.caves) "Пещеры: есть" else "Пещеры: нет", value.caves, { onChange(value.copy(caves = !value.caves)) })
    Text("Сложность")
    ChoiceRow(Difficulty.entries, { it.title }, { it == value.difficulty }) { onChange(value.copy(difficulty = it)) }
}

fun parseSeed(text: String): Long {
    val clean = text.trim()
    if (clean.isEmpty()) return Random.nextLong(1, 999_999_999)
    return clean.toLongOrNull() ?: clean.hashCode().toLong()
}

@Composable
fun CreateRoomDialog(initial: GameMode, onDismiss: () -> Unit, onCreate: (String, RoomConfig, NetType) -> Unit) {
    var title by remember { mutableStateOf("") }
    var config by remember { mutableStateOf(RoomConfig(mode = initial)) }
    var seed by remember { mutableStateOf("") }
    var net by remember { mutableStateOf(NetType.OFFLINE) }
    PixelDialog("Новая комната", onDismiss, "Создать", {
        val result = config.copy(
            limit = if (config.mode == GameMode.DUEL) config.teamSize * 2 else config.limit,
            world = config.world.copy(seed = parseSeed(seed))
        )
        onCreate(title, result, net)
    }) {
        Text("Как играть")
        ChoiceRow(NetType.entries, { it.title }, { it == net }) { net = it }
        Text(net.hint, color = TextMuted)
        PixelTextField(title, { title = it.take(28) }, "Название комнаты", Modifier.fillMaxWidth())
        ChoiceRow(GameMode.entries, { it.title }, { it == config.mode }) { config = config.copy(mode = it) }
        when (config.mode) {
            GameMode.DUEL -> {
                ChoiceRow(listOf(1, 2), { "${it}v$it" }, { it == config.teamSize }) { config = config.copy(teamSize = it) }
                ChoiceRow(Kit.entries, { it.title }, { it == config.kit }) { config = config.copy(kit = it) }
            }
            GameMode.BUILD -> {
                ChoiceRow(THEMES, { it }, { it == config.theme }) { config = config.copy(theme = it) }
                ChoiceRow(listOf(60, 180, 300), { "${it / 60} мин" }, { it == config.buildSeconds }) {
                    config = config.copy(buildSeconds = it)
                }
            }
            GameMode.SURVIVAL -> WorldForm(config.world, seed, { seed = it }) { config = config.copy(world = it) }
        }
        if (config.mode != GameMode.DUEL) {
            Text("Лимит игроков")
            ChoiceRow(listOf(2, 4, 6), { "$it" }, { it == config.limit }) { config = config.copy(limit = it) }
        }
    }
}
