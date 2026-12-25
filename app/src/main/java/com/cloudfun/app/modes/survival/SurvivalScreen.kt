package com.cloudfun.app.modes.survival

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.Block
import com.cloudfun.app.data.NetType
import com.cloudfun.app.data.Room
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

private const val ROWS_ON_SCREEN = 13f

@Composable
fun SurvivalScreen(app: AppViewModel, room: Room, onHud: (String) -> Unit, modifier: Modifier = Modifier) {
    val vm: SurvivalViewModel = viewModel()
    DisposableEffect(Unit) {
        vm.bind(app, room)
        onDispose {
            vm.save(app)
            vm.unbind()
        }
    }
    val game = vm.engine
    if (game == null) {
        LaunchedEffect(Unit) {
            onHud("Загрузка мира")
            while (true) {
                delay(3000)
                vm.requestWorld()
            }
        }
        Column(modifier, Arrangement.Center, Alignment.CenterHorizontally) {
            PixelLoader()
            Text("Получаем мир от хоста…")
        }
        return
    }
    GameLoop { vm.step(it, app, room) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.save(app) }

    val frame = vm.frame
    val hud = "День ${game.day} · ${if (game.isNight) "ночь" else "день"}"
    LaunchedEffect(hud) { onHud(hud) }
    val inventory = if (frame >= 0) game.inventory.entries.map { it.key to it.value } else emptyList()

    Box(modifier) {
        WorldCanvas(vm, game, Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.TopStart).padding(6.dp).width(150.dp)) {
            StatBar("HP ${game.hp.toInt()}/20", game.hp / 20f, Redstone)
            StatBar("Голод ${game.hunger.toInt()}/20", game.hunger / 20f, Gold)
            val biome = game.world.gen.biome(floor(game.player.x).toInt()).title
            Text(
                "$biome · X ${game.player.x.toInt()} · seed ${game.world.settings.seed}",
                style = MaterialTheme.typography.labelSmall
            )
        }
        Column(
            Modifier.align(Alignment.TopEnd).padding(6.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BlockButton(if (vm.crafting) "Закрыть" else "Крафт", { vm.crafting = !vm.crafting }, color = Gold)
            val friends = game.companions.size
            if (room.net == NetType.OFFLINE) {
                BlockButton(
                    if (friends == 0) "Позвать ботов" else "Ботов в мире: $friends",
                    {
                        game.openToRoom(room.members.filter { it != app.nick })
                        vm.refresh()
                    },
                    color = Diamond,
                    enabled = friends == 0 && room.members.size > 1
                )
            } else {
                Text("Друзей в мире: $friends", style = MaterialTheme.typography.labelMedium)
            }
            if (room.host) {
                BlockButton("Сохранить", {
                    vm.save(app)
                    app.repository.system(room.code, "Мир сохранён")
                })
            }
        }
        Row(
            Modifier.align(Alignment.BottomStart).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HoldButton("", { game.moving = if (it) -1 else if (game.moving == -1) 0 else game.moving }, art = PixelArt.LEFT)
            HoldButton("", { game.moving = if (it) 1 else if (game.moving == 1) 0 else game.moving }, art = PixelArt.RIGHT)
        }
        Row(
            Modifier.align(Alignment.BottomEnd).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HoldButton("Удар", { if (it) game.attack() }, color = Color(0xFF5A2328))
            HoldButton("Прыжок", { game.jumping = it })
        }
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp, start = 136.dp, end = 136.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            inventory.forEach { (item, amount) ->
                Column(
                    Modifier
                        .background(CardDark.copy(alpha = 0.9f))
                        .border(2.dp, if (game.selected == item) Emerald else Outline)
                        .clickable {
                            game.selected = if (game.selected == item) null else item
                            vm.refresh()
                        }
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ItemIcon(item)
                    Text("$amount", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        val selected = game.selected
        if (selected != null) {
            Text(
                selected.title + if (selected.food > 0f) " · коснись экрана, чтобы съесть" else "",
                Modifier.align(Alignment.BottomCenter).padding(bottom = 62.dp),
                style = MaterialTheme.typography.labelMedium
            )
        }
        if (vm.crafting) {
            val bench = game.nearBench()
            BlockCard(Modifier.align(Alignment.Center).width(320.dp).fillMaxHeight(0.8f), border = Gold) {
                Text(
                    if (bench) "Крафт · верстак рядом" else "Крафт · * нужен верстак рядом",
                    style = MaterialTheme.typography.titleSmall
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(RECIPES) { recipe ->
                        // чтение кадра заставляет строку обновляться после крафта
                        if (vm.frame < 0) return@items
                        val cost = recipe.cost.entries.joinToString { "${it.key.title} ${game.count(it.key)}/${it.value}" }
                        RecipeRow(recipe, cost, game.canCraft(recipe)) {
                            game.craft(recipe)
                            vm.refresh()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeRow(recipe: Recipe, cost: String, enabled: Boolean, onCraft: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ItemIcon(recipe.result)
        Column(Modifier.weight(1f)) {
            Text(
                "${recipe.result.title} ×${recipe.count}${if (recipe.bench) " *" else ""}",
                style = MaterialTheme.typography.labelLarge
            )
            Text(cost, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        BlockButton("Создать", onCraft, enabled = enabled)
    }
}

private fun camera(game: SurvivalEngine, width: Float, height: Float): Pair<Offset, Float> {
    val tile = height / ROWS_ON_SCREEN
    val columns = width / tile
    val x = (game.player.x - columns / 2f).coerceIn(0f, max(0f, game.world.width - columns))
    val y = (game.player.y - ROWS_ON_SCREEN * 0.55f).coerceIn(-4f, WORLD_HEIGHT - ROWS_ON_SCREEN)
    return Offset(x, y) to tile
}

@Composable
private fun WorldCanvas(vm: SurvivalViewModel, game: SurvivalEngine, modifier: Modifier) {
    Canvas(
        modifier
            .clipToBounds()
            .pointerInput(game) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val (origin, tile) = camera(game, size.width.toFloat(), size.height.toFloat())
                    val x = floor(origin.x + down.position.x / tile).toInt()
                    val y = floor(origin.y + down.position.y / tile).toInt()
                    game.startMining(x, y)
                    val up = waitForUpOrCancellation()
                    game.stopMining()
                    if (up != null && up.uptimeMillis - down.uptimeMillis < 250) game.interact(x, y)
                }
            }
    ) {
        if (vm.frame >= 0) drawWorld(game)
    }
}

private fun DrawScope.drawWorld(game: SurvivalEngine) {
    val (origin, tile) = camera(game, size.width, size.height)
    fun screen(x: Float, y: Float) = Offset((x - origin.x) * tile, (y - origin.y) * tile)
    val day = game.daylight
    drawRect(lerp(Color(0xFF070B18), Color(0xFF7FC4F0), (day - 0.25f) / 0.75f))
    val phase = game.time / DAY_LENGTH
    val night = phase > 0.55f
    val arc = if (night) (phase - 0.55f) / 0.45f else phase / 0.55f
    val body = Offset(size.width * arc, size.height * (0.35f - 0.25f * (1f - (2f * arc - 1f) * (2f * arc - 1f))))
    drawRect(if (night) Color(0xFFD8E4F0) else Gold, body, Size(tile, tile))

    val firstX = floor(origin.x).toInt()
    val lastX = firstX + (size.width / tile).toInt() + 1
    val firstY = floor(origin.y).toInt()
    val lastY = firstY + ROWS_ON_SCREEN.toInt() + 1
    val torches = mutableListOf<Pair<Int, Int>>()
    for (x in firstX - 5..lastX + 5) for (y in firstY - 5..lastY + 5) {
        if (game.world.get(x, y) == Block.TORCH) torches += x to y
    }
    for (x in firstX..lastX) {
        val surface = game.world.gen.surface(x)
        for (y in firstY..lastY) {
            val block = game.world.get(x, y)
            val position = screen(x.toFloat(), y.toFloat())
            val underground = y > surface + 1
            if (underground && !block.solid) drawRect(Color(0xFF241C18), position, Size(tile + 1f, tile + 1f))
            drawBlock(block, position, tile, x * 7 + y)
            var light = if (underground) 0.1f else day
            torches.forEach { (tx, ty) ->
                light = max(light, 1f - hypot((tx - x).toFloat(), (ty - y).toFloat()) / 6f)
            }
            light = max(light, 0.65f - hypot(x + 0.5f - game.player.x, y - game.player.y + 1f) / 9f)
            if (light < 1f && (block != Block.AIR || underground)) {
                drawRect(Color.Black, position, Size(tile + 1f, tile + 1f), alpha = (1f - light).coerceIn(0f, 0.92f))
            }
        }
    }
    game.miningTarget?.let { (x, y) ->
        val position = screen(x.toFloat(), y.toFloat())
        drawRect(Color.White, position, Size(tile, tile), style = Stroke(3f))
        drawRect(Emerald, position + Offset(0f, tile * 0.85f), Size(tile * game.miningProgress, tile * 0.15f))
    }
    game.mobs.forEach { mob ->
        val feet = screen(mob.x, mob.y)
        fun rect(x: Float, y: Float, w: Float, h: Float, color: Color) = drawRect(
            if (mob.hurt > 0f) Color.White else color,
            feet + Offset(x * tile, -y * tile),
            Size(w * tile, h * tile)
        )
        when (mob.type) {
            MobType.ZOMBIE -> {
                rect(-0.25f, 0.7f, 0.5f, 0.7f, Color(0xFF33436B))
                rect(-0.3f, 1.3f, 0.6f, 0.6f, Color(0xFF2F8F8F))
                rect(-0.27f, 1.8f, 0.54f, 0.5f, Color(0xFF4E8B45))
                rect(-0.15f, 1.6f, 0.1f, 0.08f, Color.Black)
                rect(0.08f, 1.6f, 0.1f, 0.08f, Color.Black)
            }
            MobType.SLIME -> {
                rect(-0.45f, 0.8f, 0.9f, 0.8f, Color(0xFF7BCB52))
                rect(-0.2f, 0.55f, 0.1f, 0.12f, Color.Black)
                rect(0.12f, 0.55f, 0.1f, 0.12f, Color.Black)
            }
            MobType.PIG -> {
                rect(-0.45f, 0.8f, 0.9f, 0.55f, Color(0xFFE8939C))
                rect(mob.facing * 0.4f - 0.2f, 1f, 0.4f, 0.4f, Color(0xFFF0A9B0))
                rect(-0.35f, 0.25f, 0.2f, 0.25f, Color(0xFFC9707A))
                rect(0.15f, 0.25f, 0.2f, 0.25f, Color(0xFFC9707A))
            }
        }
    }
    fun person(x: Float, y: Float, facing: Int, shirt: Color) {
        val feet = screen(x, y)
        fun rect(dx: Float, dy: Float, w: Float, h: Float, color: Color) =
            drawRect(color, feet + Offset(dx * tile, -dy * tile), Size(w * tile, h * tile))
        rect(-0.22f, 0.65f, 0.44f, 0.65f, Color(0xFF33436B))
        rect(-0.27f, 1.3f, 0.54f, 0.65f, shirt)
        rect(-0.25f, 1.8f, 0.5f, 0.5f, Color(0xFFE0AC7E))
        rect(-0.25f, 1.8f, 0.5f, 0.14f, Color(0xFF5B3A1E))
        rect(facing * 0.12f - 0.05f, 1.6f, 0.1f, 0.1f, Color.Black)
    }
    game.companions.forEach { person(it.x, it.y, it.facing, Diamond) }
    person(game.player.x, game.player.y, game.player.facing, Emerald)
}
