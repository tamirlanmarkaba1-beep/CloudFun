package com.cloudfun.app.modes.buildbattle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.BUILD_PALETTE
import com.cloudfun.app.data.Block
import com.cloudfun.app.data.NetType
import com.cloudfun.app.data.Room
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*
import kotlin.math.floor

@Composable
fun BuildScreen(app: AppViewModel, room: Room, onHud: (String) -> Unit, modifier: Modifier = Modifier) {
    val vm: BuildViewModel = viewModel()
    DisposableEffect(Unit) {
        vm.bind(app, room)
        onDispose { vm.unbind() }
    }
    val round = vm.round
    if (round == null) {
        LaunchedEffect(Unit) { onHud("Ожидание") }
        Column(
            modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Тема: ${room.config.theme}", style = MaterialTheme.typography.headlineSmall)
            Text("Время на стройку: ${formatTime(room.config.buildSeconds.toFloat())}")
            Text("Участники: ${room.members.joinToString()}", color = TextMuted)
            Text("Пока идёт стройка, ты видишь только свой участок.", color = TextMuted)
            if (room.host) BlockButton("Начать раунд", { vm.start(app, room) })
            else Text("Раунд начинает хост", color = Gold)
        }
        return
    }
    GameLoop { vm.step(it, app, room) }
    val version = vm.version
    val phase = remember(version) { round.phase }
    val timer = when (phase) {
        Phase.BUILDING -> formatTime(vm.secondsLeft.toFloat())
        Phase.VOTING -> "Голосование"
        Phase.RESULTS -> "Итоги"
    }
    LaunchedEffect(timer) { onHud(timer) }
    val owner = if (phase == Phase.BUILDING) round.playerName else vm.viewing

    Row(modifier) {
        Box(Modifier.weight(1f).fillMaxHeight()) {
            PlotCanvas(vm, round, owner, Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.TopStart).padding(6.dp)) {
                Text("${round.theme} · участок: $owner", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Слой ${vm.layer + 1}/$PLOT_HEIGHT",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
            Column(
                Modifier.align(Alignment.CenterEnd).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HoldButton("", { if (it) vm.changeLayer(1) }, size = 44.dp, art = PixelArt.UP)
                HoldButton("", { if (it) vm.changeLayer(-1) }, size = 44.dp, art = PixelArt.DOWN)
            }
        }
        Column(
            Modifier.width(150.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (phase) {
                Phase.BUILDING -> {
                    Choice(
                        if (vm.flight) "Полёт: вкл" else "Полёт: выкл",
                        vm.flight,
                        { vm.toggleFlight() },
                        Modifier.fillMaxWidth()
                    )
                    Tool.entries.forEach { tool ->
                        Choice(tool.title, vm.tool == tool, { vm.tool = tool }, Modifier.fillMaxWidth())
                    }
                    BlockButton("Залить слой", { vm.fill() }, Modifier.fillMaxWidth(), color = Diamond)
                    BlockButton("Отмена", { vm.undo() }, Modifier.fillMaxWidth(), color = Gold)
                    BUILD_PALETTE.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { block ->
                                BlockIcon(
                                    block,
                                    Modifier
                                        .border(2.dp, if (vm.block == block) Emerald else Color.Transparent)
                                        .clickable {
                                            vm.block = block
                                            vm.tool = Tool.PLACE
                                        }
                                        .padding(3.dp),
                                    size = 40.dp
                                )
                            }
                        }
                    }
                    Text(vm.block.title, style = MaterialTheme.typography.labelSmall)
                    if (room.host) BlockButton("Завершить", { vm.finishNow(app, room) }, Modifier.fillMaxWidth())
                }
                Phase.VOTING -> {
                    Text("Оцени участки", style = MaterialTheme.typography.titleSmall)
                    round.participants.forEach { name ->
                        val stars = remember(version, name) { round.voteOf(name) }
                        val mark = if (stars > 0) " · $stars" else ""
                        Choice(name + mark, vm.viewing == name, { vm.viewing = name }, Modifier.fillMaxWidth())
                    }
                    if (vm.viewing != round.playerName) {
                        val current = round.voteOf(vm.viewing)
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            (1..5).forEach { star ->
                                PixelIcon(
                                    if (star <= current) PixelArt.STAR else PixelArt.STAR_EMPTY,
                                    Modifier.clickable { vm.vote(vm.viewing, star) }.padding(3.dp),
                                    size = 24.dp
                                )
                            }
                        }
                    } else {
                        Text("За себя голосовать нельзя", style = MaterialTheme.typography.labelSmall)
                    }
                    if (room.net != NetType.OFFLINE && !room.host) {
                        BlockButton(
                            if (vm.votesSent) "Отправлено" else "Отправить голоса",
                            { vm.sendVotes() },
                            Modifier.fillMaxWidth(),
                            enabled = !vm.votesSent
                        )
                    } else {
                        if (room.net != NetType.OFFLINE) {
                            Text(
                                "Голосов гостей: ${vm.votesReceived}/${round.participants.size - 1}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        BlockButton("Подвести итоги", { vm.finishVoting(app, room) }, Modifier.fillMaxWidth())
                    }
                }
                Phase.RESULTS -> {
                    Text("Победитель", color = TextMuted)
                    Text(round.standings.first().owner, style = MaterialTheme.typography.headlineSmall, color = Gold)
                    round.standings.forEachIndexed { index, standing ->
                        Choice(
                            "${index + 1}. ${standing.owner}\nбалл ${"%.1f".format(standing.score)}",
                            vm.viewing == standing.owner,
                            { vm.viewing = standing.owner },
                            Modifier.fillMaxWidth()
                        )
                    }
                    BlockButton("Дальше", { vm.toLobby() }, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

private class Projection(val originX: Float, val originY: Float, val half: Float) {
    fun point(x: Int, y: Int, z: Int) =
        Offset(originX + (x - z) * half, originY + (x + z) * half / 2f - y * half)

    fun cell(position: Offset, planeY: Int): Pair<Int, Int> {
        val a = (position.x - originX) / half
        val b = (position.y - originY + planeY * half) / (half / 2f)
        return floor((a + b) / 2f).toInt() to floor((b - a) / 2f).toInt()
    }
}

private fun projection(width: Float, height: Float, vm: BuildViewModel): Projection {
    val half = minOf(width / (PLOT_SIZE * 2.3f), height / (PLOT_SIZE * 1.5f)) * vm.zoom
    return Projection(
        width / 2f + vm.pan.x,
        height / 2f + vm.pan.y - PLOT_SIZE * half / 2f + vm.layer * half,
        half
    )
}

@Composable
private fun PlotCanvas(vm: BuildViewModel, round: BuildRound, owner: String, modifier: Modifier) {
    Canvas(
        modifier
            .clipToBounds()
            .pointerInput(round) {
                detectTapGestures { position ->
                    val view = projection(size.width.toFloat(), size.height.toFloat(), vm)
                    vm.tap(view.cell(position, vm.layer), view.cell(position, vm.layer + 1))
                }
            }
            .pointerInput(round) {
                detectTransformGestures { _, pan, zoom, _ -> vm.transform(pan, zoom) }
            }
    ) {
        if (vm.version < 0) return@Canvas
        drawRect(Color(0xFF111917))
        val plot = round.visiblePlot(round.playerName, owner) ?: return@Canvas
        val view = projection(size.width, size.height, vm)
        val layer = vm.layer
        drawGrid(view, 0, Color(0xFF2C3B37))
        for (y in 0 until PLOT_HEIGHT) {
            if (y == layer && layer > 0) drawGrid(view, layer, Emerald.copy(alpha = 0.55f))
            for (z in 0 until PLOT_SIZE) for (x in 0 until PLOT_SIZE) {
                val block = plot.get(x, y, z)
                if (block != Block.AIR) drawCube(view, x, y, z, block, if (y > layer) 0.18f else 1f)
            }
        }
    }
}

private fun DrawScope.drawGrid(view: Projection, y: Int, color: Color) {
    for (i in 0..PLOT_SIZE) {
        drawLine(color, view.point(i, y, 0), view.point(i, y, PLOT_SIZE), 1.5f)
        drawLine(color, view.point(0, y, i), view.point(PLOT_SIZE, y, i), 1.5f)
    }
}

private fun DrawScope.face(a: Offset, b: Offset, c: Offset, d: Offset, color: Color, alpha: Float) {
    val path = Path().apply {
        moveTo(a.x, a.y)
        lineTo(b.x, b.y)
        lineTo(c.x, c.y)
        lineTo(d.x, d.y)
        close()
    }
    drawPath(path, color, alpha = alpha)
    drawPath(path, Color.Black, alpha = 0.3f * alpha, style = Stroke(1f))
}

private fun DrawScope.drawCube(view: Projection, x: Int, y: Int, z: Int, block: Block, alpha: Float) {
    if (block == Block.TORCH) {
        val base = view.point(x, y, z) + Offset(0f, view.half / 2f)
        val w = view.half * 0.24f
        drawRect(Color(block.color), base - Offset(w / 2, view.half * 0.7f), Size(w, view.half * 0.7f), alpha = alpha)
        drawRect(Gold, base - Offset(w / 2, view.half * 0.95f), Size(w, view.half * 0.28f), alpha = alpha)
        return
    }
    val side = Color(block.color)
    val top = if (block == Block.GRASS || block == Block.TNT) Color(block.accent) else lerp(side, Color.White, 0.18f)
    val a = view.point(x, y + 1, z)
    val b = view.point(x + 1, y + 1, z)
    val c = view.point(x + 1, y + 1, z + 1)
    val d = view.point(x, y + 1, z + 1)
    val down = Offset(0f, view.half)
    face(d, c, c + down, d + down, lerp(side, Color.Black, 0.15f).copy(alpha = side.alpha), alpha)
    face(c, b, b + down, c + down, lerp(side, Color.Black, 0.35f).copy(alpha = side.alpha), alpha)
    face(a, b, c, d, top.copy(alpha = side.alpha), alpha)
}
