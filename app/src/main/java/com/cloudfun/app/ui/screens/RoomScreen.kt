package com.cloudfun.app.ui.screens

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.GameMode
import com.cloudfun.app.data.NetType
import com.cloudfun.app.modes.buildbattle.BuildScreen
import com.cloudfun.app.modes.duel.DuelScreen
import com.cloudfun.app.modes.survival.SurvivalScreen
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*

fun shareCode(context: Context, code: String) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "Заходи в CloudFun! Код комнаты: $code")
    context.startActivity(Intent.createChooser(intent, "Поделиться кодом"))
}

@Composable
fun RoomScreen(app: AppViewModel, code: String, onExit: () -> Unit) {
    val rooms by app.repository.rooms.collectAsStateWithLifecycle()
    val chats by app.repository.chats.collectAsStateWithLifecycle()
    val profile by app.profile.collectAsStateWithLifecycle()
    val room = rooms.firstOrNull { it.code == code }
    if (room == null) {
        LaunchedEffect(Unit) { onExit() }
        return
    }
    val context = LocalContext.current
    var hud by remember { mutableStateOf("") }
    var chatOpen by remember { mutableStateOf(true) }
    val exit = {
        // комнату убирает leave, а переход назад делает проверка выше
        if (room.net == NetType.OFFLINE) {
            app.leave(code)
            onExit()
        } else {
            app.leave(code)
        }
    }
    BackHandler(onBack = exit)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(CardLight).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BlockButton("Выйти", exit, art = PixelArt.LEFT, color = Redstone)
            Column(Modifier.weight(1f)) {
                Text(room.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${room.net.title} · код $code · игроков ${room.members.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1
                )
            }
            PixelIcon(PixelArt.CLOCK, size = 16.dp)
            Text(hud, color = Gold, style = MaterialTheme.typography.titleSmall)
            BlockButton("Код", { shareCode(context, code) }, color = Diamond)
            BlockButton(
                "",
                { app.updateProfile { it.copy(sound = !it.sound) } },
                art = if (profile?.sound == true) PixelArt.SPEAKER else PixelArt.MUTE,
                color = Outline
            )
            BlockButton(if (chatOpen) "Скрыть чат" else "Чат", { chatOpen = !chatOpen }, color = Gold)
        }
        Row(Modifier.weight(1f)) {
            val game = Modifier.weight(1f).fillMaxHeight()
            when (room.config.mode) {
                GameMode.DUEL -> DuelScreen(app, room, { hud = it }, game)
                GameMode.BUILD -> BuildScreen(app, room, { hud = it }, game)
                GameMode.SURVIVAL -> SurvivalScreen(app, room, { hud = it }, game)
            }
            if (chatOpen) {
                ChatPanel(
                    messages = chats[code].orEmpty(),
                    me = app.nameIn(room),
                    onSend = { app.chat(room, it) },
                    modifier = Modifier.width(210.dp).fillMaxHeight()
                )
            }
        }
    }
}
