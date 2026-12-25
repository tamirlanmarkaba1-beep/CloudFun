package com.cloudfun.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudfun.app.data.*
import com.cloudfun.app.ui.components.*
import com.cloudfun.app.ui.theme.*

@Composable
fun ProfileScreen(app: AppViewModel) {
    val loaded by app.profile.collectAsStateWithLifecycle()
    val worlds by app.worlds.collectAsStateWithLifecycle()
    val profile = loaded ?: return
    var nick by remember { mutableStateOf(profile.nick) }
    var status by remember { mutableStateOf(profile.status) }
    var paint by remember { mutableIntStateOf(3) }
    var mail by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var database by remember(app.databaseUrl) { mutableStateOf(app.databaseUrl) }
    // профиль из облака может прийти позже, чем открылся экран
    LaunchedEffect(profile.nick, profile.status) {
        nick = profile.nick
        status = profile.status
    }
    val frame = SHOP.firstOrNull { it.id == profile.frame }?.let { Color(it.color) }
    val nickColor = SHOP.firstOrNull { it.id == profile.nickColor }?.let { Color(it.color) } ?: TextMain

    Row(Modifier.fillMaxSize().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BlockCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PixelAvatar(profile.avatar, frame, size = 72.dp)
                    Column {
                        Text(profile.nick, style = MaterialTheme.typography.headlineSmall, color = nickColor)
                        Text(profile.status, color = TextMuted)
                        Text("Уровень ${profile.level} · XP ${profile.xp}", color = Gold)
                    }
                }
                PixelTextField(nick, { nick = it.take(16) }, "Ник", Modifier.fillMaxWidth())
                PixelTextField(status, { status = it.take(40) }, "Статус", Modifier.fillMaxWidth())
                BlockButton("Сохранить", {
                    val clean = nick.trim()
                    val allowed = clean.isNotEmpty() && clean != "Система" && clean !in BOT_NAMES
                    app.updateProfile { it.copy(nick = if (allowed) clean else it.nick, status = status.trim()) }
                    if (!allowed) nick = profile.nick
                })
            }
            BlockCard(Modifier.fillMaxWidth(), border = Gold) {
                Text("Облачный профиль", style = MaterialTheme.typography.titleMedium)
                Text(app.cloudStatus, color = TextMuted, style = MaterialTheme.typography.bodySmall)
                if (app.email.isNotEmpty()) {
                    Text("Аккаунт: ${app.email}", color = Emerald)
                } else {
                    Text("Привяжи почту, чтобы не потерять профиль", style = MaterialTheme.typography.bodySmall)
                    PixelTextField(mail, { mail = it.take(60) }, "Почта", Modifier.fillMaxWidth())
                    PixelTextField(password, { password = it.take(40) }, "Пароль", Modifier.fillMaxWidth(), password = true)
                    val ready = !app.busy && mail.isNotBlank() && password.length >= 6
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BlockButton("Привязать", { app.account(mail, password, true) }, enabled = ready)
                        BlockButton("Войти", { app.account(mail, password, false) }, color = Diamond, enabled = ready)
                    }
                }
                PixelTextField(database, { database = it.take(120) }, "Адрес Realtime Database", Modifier.fillMaxWidth())
                BlockButton("Подключить базу", { app.setDatabase(database) }, color = Gold)
            }
            BlockCard(Modifier.fillMaxWidth()) {
                Text("Пиксельный аватар", style = MaterialTheme.typography.titleMedium)
                Canvas(
                    Modifier.size(192.dp).pointerInput(Unit) {
                        detectTapGestures { position ->
                            val column = (position.x / (size.width / 8f)).toInt().coerceIn(0, 7)
                            val row = (position.y / (size.height / 8f)).toInt().coerceIn(0, 7)
                            app.updateProfile { current ->
                                current.copy(avatar = current.avatar.toMutableList().also { it[row * 8 + column] = paint })
                            }
                        }
                    }
                ) {
                    val p = size.width / 8f
                    profile.avatar.forEachIndexed { index, color ->
                        val corner = Offset(index % 8 * p, index / 8 * p)
                        drawRect(Color(AVATAR_COLORS[color.coerceIn(0, AVATAR_COLORS.lastIndex)]), corner, Size(p - 1f, p - 1f))
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AVATAR_COLORS.forEachIndexed { index, color ->
                        Box(
                            Modifier
                                .size(30.dp)
                                .background(Color(color))
                                .border(2.dp, if (paint == index) Emerald else Outline)
                                .clickable { paint = index }
                        )
                    }
                }
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BlockCard(Modifier.fillMaxWidth(), border = Diamond) {
                Text("Статистика", style = MaterialTheme.typography.titleMedium)
                Text("Рейтинг дуэлей (ELO): ${profile.elo}")
                Text("Дуэли: ${profile.duelWins} побед / ${profile.duelLosses} поражений")
                Text("Победы в битвах построек: ${profile.buildWins}")
                Text("Миры выживания: ${worlds.size}")
                worlds.take(5).forEach {
                    Text("• ${it.settings.name} — день ${it.day}", color = TextMuted)
                }
                Choice(
                    if (profile.sound) "Звук включён" else "Звук выключен",
                    profile.sound,
                    { app.updateProfile { it.copy(sound = !it.sound) } }
                )
            }
            BlockCard(Modifier.fillMaxWidth(), border = Emerald) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PixelIcon(PixelArt.DIAMOND)
                    Text("Магазин · ${profile.emeralds} изумрудов", style = MaterialTheme.typography.titleMedium)
                }
                SHOP.forEach { item ->
                    val owned = item.id in profile.owned
                    val equipped = profile.frame == item.id || profile.nickColor == item.id
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.title, Modifier.weight(1f), color = Color(item.color))
                        BlockButton(
                            when {
                                equipped -> "Снять"
                                owned -> "Надеть"
                                else -> "${item.price} изумр."
                            },
                            { app.updateProfile { if (owned) it.toggleEquip(item) else it.buy(item) } },
                            enabled = owned || profile.emeralds >= item.price
                        )
                    }
                }
            }
        }
    }
}
