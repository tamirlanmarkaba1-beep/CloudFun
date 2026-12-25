package com.cloudfun.app.modes.duel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.Block
import com.cloudfun.app.data.Kit
import com.cloudfun.app.data.Room
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*

@Composable
fun DuelScreen(app: AppViewModel, room: Room, onHud: (String) -> Unit, modifier: Modifier = Modifier) {
    val vm: DuelViewModel = viewModel()
    DisposableEffect(Unit) {
        vm.bind(app, room)
        onDispose { vm.unbind() }
    }
    val game = vm.engine
    if (game == null) {
        LaunchedEffect(Unit) { onHud("Выбор кита") }
        KitSelection(vm.kit ?: room.config.kit, room.host, { vm.choose(it) }, { vm.start(app, room) }, modifier)
        return
    }
    GameLoop { vm.step(it, app, room) }
    val frame = vm.frame
    val me = game.player
    val timer = formatTime(game.timeLeft)
    LaunchedEffect(timer) { onHud(timer) }

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            if (vm.frame >= 0) drawArena(game)
        }
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (team in 0..1) {
                Column(Modifier.width(150.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    game.fighters.filter { it.team == team }.forEach {
                        StatBar(
                            "${it.name} · ${it.kit.title} · ${it.hp.toInt()} HP",
                            it.hp / it.kit.hp,
                            if (team == 0) Emerald else Redstone
                        )
                    }
                }
            }
        }
        if (game.winner == null) {
            Row(
                Modifier.align(Alignment.BottomStart).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HoldButton("", { vm.steer(-1, it) }, art = PixelArt.LEFT)
                HoldButton("", { vm.steer(1, it) }, art = PixelArt.RIGHT)
            }
            Column(
                Modifier.align(Alignment.BottomEnd).padding(8.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (me.kit == Kit.BOMBER) {
                        HoldButton("Укрытие\n${me.covers}", { if (it) vm.act("cover") }, size = 52.dp)
                    }
                    if (me.kit == Kit.SWORDSMAN || me.kit == Kit.TANK) {
                        val label = if (me.kit == Kit.TANK) "Зелье" else "Яблоко"
                        HoldButton("$label\n${me.heals}${cooldown(me.healCd)}", { if (it) vm.act("heal") }, size = 52.dp)
                    }
                    if (me.kit == Kit.ARCHER) {
                        HoldButton("Стрела\n${me.arrows}${cooldown(me.shotCd)}", { if (it) vm.act("shoot") }, size = 52.dp)
                    }
                    if (me.kit == Kit.BOMBER) {
                        HoldButton("TNT\n${me.bombs}${cooldown(me.shotCd)}", { if (it) vm.act("shoot") }, size = 52.dp)
                    }
                    HoldButton("Рывок${cooldown(me.dashCd)}", { if (it) vm.act("dash") }, size = 52.dp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HoldButton(if (me.kit == Kit.SWORDSMAN) "Щит" else "Блок", { vm.act("block", if (it) 1 else 0) })
                    HoldButton("Прыжок", { if (it) vm.act("jump") })
                    val attack = if (me.kit == Kit.BOMBER) "Поджечь" else "Удар"
                    HoldButton("$attack${cooldown(me.meleeCd)}", { if (it) vm.act("melee") }, color = Color(0xFF5A2328))
                }
            }
        }
        val reward = vm.reward
        if (reward != null && frame >= 0) {
            val won = game.winner == me.team
            BlockCard(Modifier.align(Alignment.Center).width(260.dp), border = if (won) Emerald else Redstone) {
                Text(if (won) "Победа!" else "Поражение", style = MaterialTheme.typography.headlineSmall)
                Text("ELO: ${if (reward.eloDelta >= 0) "+" else ""}${reward.eloDelta}")
                Text("Изумруды: +${reward.emeralds}", color = Emerald)
                Text("XP: +${reward.xp}", color = Gold)
                if (room.host) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BlockButton("Реванш", { vm.start(app, room) })
                        BlockButton("Сменить кит", { vm.toLobby() }, color = Diamond)
                    }
                } else {
                    Text("Ждём хоста…", color = TextMuted)
                }
            }
        }
    }
}

private fun cooldown(value: Float) = if (value > 0.05f) "\n%.1f".format(value) else ""

@Composable
private fun KitSelection(selected: Kit, host: Boolean, onSelect: (Kit) -> Unit, onStart: () -> Unit, modifier: Modifier) {
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Выбери стартовый кит", style = MaterialTheme.typography.titleLarge)
        Kit.entries.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { kit ->
                    BlockCard(
                        Modifier.weight(1f),
                        border = if (kit == selected) Emerald else Outline,
                        onClick = { onSelect(kit) }
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            when (kit) {
                                Kit.SWORDSMAN -> {
                                    PixelIcon(PixelArt.SWORD)
                                    PixelIcon(PixelArt.SHIELD)
                                    PixelIcon(PixelArt.APPLE)
                                }
                                Kit.ARCHER -> PixelIcon(PixelArt.BOW)
                                Kit.TANK -> {
                                    PixelIcon(PixelArt.SHIELD)
                                    PixelIcon(PixelArt.POTION)
                                }
                                Kit.BOMBER -> {
                                    BlockIcon(Block.TNT)
                                    BlockIcon(Block.TORCH)
                                    BlockIcon(Block.COBBLE)
                                }
                            }
                        }
                        Text(kit.title, style = MaterialTheme.typography.titleMedium)
                        Text(kit.contents, style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
            }
        }
        if (host) BlockButton("В бой!", onStart, Modifier.fillMaxWidth())
        else Text("Выбери кит и жди: бой начинает хост", color = Gold)
    }
}

private fun DrawScope.drawArena(game: DuelEngine) {
    drawRect(Color(0xFF101B22))
    val unit = size.width / ARENA_WIDTH
    val ground = size.height * 0.56f
    val tile = 40f * unit
    var column = 0
    while (column * tile < size.width) {
        drawBlock(Block.GRASS, Offset(column * tile, ground), tile, column)
        var row = 1
        while (ground + row * tile < size.height) {
            drawBlock(Block.STONE, Offset(column * tile, ground + row * tile), tile, column + row)
            row++
        }
        column++
    }
    val s = unit.coerceAtMost(size.height / 420f)
    fun at(x: Float, y: Float) = Offset(x * unit, ground - y * s)
    game.covers.forEach {
        val side = 36f * s
        drawBlock(Block.PLANKS, at(it.x, 0f) - Offset(side / 2, side), side)
        drawBlock(Block.PLANKS, at(it.x, 0f) - Offset(side / 2, side * 2), side)
    }
    game.fighters.forEach { drawFighter(it, at(it.x, it.y), s, it === game.player) }
    game.projectiles.forEach {
        val position = at(it.x, it.y)
        if (it.bomb) {
            drawBlock(Block.TNT, position - Offset(10f * s, 10f * s), 20f * s)
        } else {
            val tail = if (it.vx > 0) -30f * s else 30f * s
            drawLine(Color(0xFFE6D3A3), position, position + Offset(tail, 0f), 4f * s)
            drawRect(Color.White, position - Offset(3f * s, 3f * s), Size(6f * s, 6f * s))
        }
    }
    game.blasts.forEach {
        val radius = 110f * s * (1f - it.life)
        drawRect(Gold.copy(alpha = (it.life * 2f).coerceIn(0f, 1f)), at(it.x, it.y) - Offset(radius, radius), Size(radius * 2, radius * 2))
        drawRect(Redstone.copy(alpha = it.life), at(it.x, it.y) - Offset(radius * 0.6f, radius * 0.6f), Size(radius * 1.2f, radius * 1.2f))
    }
}

private fun DrawScope.drawFighter(f: Fighter, feet: Offset, s: Float, mine: Boolean) {
    val body = if (f.hurt > 0f) Color.White else if (f.team == 0) Color(0xFF0FA67A) else Color(0xFFC23A45)
    if (!f.alive) {
        drawRect(body.copy(alpha = 0.4f), feet - Offset(45f * s, 20f * s), Size(90f * s, 20f * s))
        return
    }
    fun rect(x: Float, y: Float, w: Float, h: Float, color: Color) =
        drawRect(color, feet + Offset(x * s, -y * s), Size(w * s, h * s))
    rect(-14f, 28f, 12f, 28f, Color(0xFF33436B))
    rect(2f, 28f, 12f, 28f, Color(0xFF2A3859))
    rect(-17f, 62f, 34f, 34f, body)
    rect(-15f, 92f, 30f, 30f, Color(0xFFE0AC7E))
    rect(-15f, 92f, 30f, 8f, Color(0xFF5B3A1E))
    rect(f.facing * 7f - 3f, 80f, 6f, 6f, Color.Black)
    if (f.kit == Kit.TANK) rect(-19f, 62f, 38f, 16f, Color(0xFF9AA3A6))
    if (f.kit == Kit.ARCHER) {
        rect(-14f, 7f, 12f, 7f, Gold)
        rect(2f, 7f, 12f, 7f, Gold)
    }
    val art = when (f.kit) {
        Kit.SWORDSMAN -> PixelArt.SWORD
        Kit.ARCHER -> PixelArt.BOW
        Kit.TANK -> PixelArt.PICKAXE
        Kit.BOMBER -> PixelArt.LAVA_BUCKET
    }
    val reach = if (f.swing > 0f) 36f else 18f
    val side = 36f * s
    val handX = feet.x + f.facing * reach * s
    val top = feet.y - 68f * s
    scale(scaleX = f.facing.toFloat(), scaleY = 1f, pivot = Offset(handX - side / 2, top)) {
        drawPixelArt(art, Offset(if (f.facing > 0) handX else handX - side, top), side)
    }
    if (f.blocking) {
        val shield = 46f * s
        drawPixelArt(PixelArt.SHIELD, Offset(feet.x + f.facing * 24f * s - shield / 2, feet.y - 70f * s), shield)
    }
    if (f.burning > 0f) rect(-8f, 118f, 16f, 20f, Color(0xFFFF6D00))
    if (mine) rect(-5f, 132f, 10f, 10f, Gold)
}
