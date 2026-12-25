package com.tomatik.blisstranscript

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect

private val Light = Color(0xFFD9E5E5)
private val Dim = Color(0xFF8E9999)
private val Card = Color(0xFF171717)
private val Blue = Color(0xFF1B3E68)
private val Nav = Color(0xFF192233)
private val Sel = Color(0xFF34558B)

@OptIn(ExperimentalTextApi::class)
private val Nunito = FontFamily(
    listOf(400, 600, 700).map {
        Font(R.font.nunito, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    }
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        val prefs = Prefs(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF94B8FF), surface = Card, onSurface = Light, onBackground = Light)) {
                ProvideTextStyle(TextStyle(fontFamily = Nunito, color = Light)) { App(prefs) }
            }
        }
    }
}

@Composable
private fun App(prefs: Prefs) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var params by remember { mutableStateOf(prefs.params) }
    var selected by remember { mutableStateOf(prefs.cipherId) }
    // выбор мог поменяться в панели поверх приложений
    LifecycleResumeEffect(Unit) { selected = prefs.cipherId; onPauseOrDispose { } }
    val update: (Params) -> Unit = { params = it; prefs.params = it }

    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(0f to Color(0xFF323232), 0.55f to Color(0xFF202020)))
            .systemBarsPadding().imePadding()
    ) {
        val id = open
        when {
            id != null -> {
                BackHandler { open = null }
                Detail(Ciphers.byId(id), params, selected == id, { selected = id; prefs.cipherId = id }) { open = null }
            }
            tab == 0 -> CipherGrid(selected) { open = it }
            tab == 1 -> Auto(params)
            tab == 2 -> Languages(params, update)
            else -> SettingsTab(prefs, params, selected, update)
        }
        if (id == null) BottomBar(tab, { tab = it }, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun BottomBar(tab: Int, pick: (Int) -> Unit, modifier: Modifier) {
    val items = listOf(
        Triple("шифры", R.drawable.ic_lock, 94f), Triple("авто", R.drawable.ic_lock_open, 65f),
        Triple("языки", R.drawable.ic_abc, 65f), Triple("настройки", R.drawable.ic_settings, 87f)
    )
    Row(
        modifier.padding(start = 24.dp, end = 24.dp, bottom = 19.dp).fillMaxWidth().height(68.dp)
            .clip(RoundedCornerShape(34.dp)).background(Nav).padding(4.dp)
    ) {
        items.forEachIndexed { i, (label, icon, w) ->
            Column(
                Modifier.weight(w).fillMaxHeight().clip(RoundedCornerShape(30.dp))
                    .background(if (i == tab) Sel else Color.Transparent).clickable { pick(i) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
            ) {
                Icon(painterResource(icon), label, Modifier.size(32.dp), tint = Light)
                Text(label, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun Header(title: String, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 25.dp, end = 18.dp, top = 15.dp, bottom = 18.dp).height(58.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 37.sp, maxLines = 1, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun CipherGrid(selected: String, open: (String) -> Unit) {
    var search by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val list = Ciphers.all.filter { it.name.contains(query.trim(), true) || it.info.contains(query.trim(), true) }
    Column {
        Header("шифры") {
            Box(
                Modifier.size(58.dp).clip(RoundedCornerShape(17.dp)).background(Blue)
                    .clickable { search = !search; query = "" },
                contentAlignment = Alignment.Center
            ) { Icon(painterResource(R.drawable.ic_search), "Поиск", Modifier.size(24.dp), tint = Light) }
        }
        if (search) Field(query, { query = it }, "Найти шифр", Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp))
        LazyVerticalGrid(
            GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 100.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(list, key = { it.id }) { c ->
                Column(
                    Modifier.aspectRatio(162f / 159f).clip(RoundedCornerShape(17.dp)).background(Card)
                        .then(if (c.id == selected) Modifier.border(2.dp, Sel, RoundedCornerShape(17.dp)) else Modifier)
                        .clickable { open(c.id) }.padding(14.dp),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Text(c.name, fontSize = 18.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold)
                    Text(c.info, fontSize = 13.sp, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun Field(value: String, change: (String) -> Unit, hint: String, modifier: Modifier = Modifier, lines: Int = 1) {
    TextField(
        value, change, modifier.fillMaxWidth(), placeholder = { Text(hint, color = Dim) },
        singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 8,
        textStyle = TextStyle(fontFamily = Nunito, fontSize = 17.sp),
        shape = RoundedCornerShape(17.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Card, unfocusedContainerColor = Card,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
        )
    )
}

@Composable
private fun Pill(text: String, active: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(30.dp)).background(if (active) Sel else Nav).clickable(onClick = click)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 15.sp, textAlign = TextAlign.Center) }
}

@Composable
private fun Panel(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (title != null) Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        content()
    }
}

@Composable
private fun Detail(c: Cipher, params: Params, chosen: Boolean, choose: () -> Unit, back: () -> Unit) {
    var input by rememberSaveable(c.id) { mutableStateOf("") }
    var decrypt by rememberSaveable(c.id) { mutableStateOf(false) }
    val result = Ciphers.safe(c, input, params, decrypt)
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("← назад", false, click = back)
        Text(c.name, fontSize = 30.sp, lineHeight = 36.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("зашифровать", !decrypt, Modifier.weight(1f)) { decrypt = false }
            Pill("расшифровать", decrypt, Modifier.weight(1f)) { decrypt = true }
        }
        Field(input, { input = it }, "Пиши здесь", lines = 4)
        Panel("Результат") {
            SelectionContainer { Text(result ?: "Это не похоже на этот шифр", color = if (result == null) Dim else Light) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("копировать", false, Modifier.weight(1f)) {
                if (!result.isNullOrEmpty()) clipboard.setText(AnnotatedString(result))
            }
            Pill("поделиться", false, Modifier.weight(1f)) {
                if (!result.isNullOrEmpty()) context.startActivity(
                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, result), null)
                )
            }
        }
        Pill(if (chosen) "✓ выбран для других приложений" else "выбрать для других приложений", chosen, Modifier.fillMaxWidth(), choose)
    }
}

@Composable
private fun Auto(params: Params) {
    var input by rememberSaveable { mutableStateOf("") }
    val found = remember(input, params) { Ciphers.auto(input, params) }
    val clipboard = LocalClipboardManager.current
    Column {
        Header("авто")
        LazyColumn(contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Field(input, { input = it }, "Вставь шифр, я попробую угадать", lines = 3) }
            item { Pill("вставить из буфера", false) { input = clipboard.getText()?.text.orEmpty() } }
            items(found) { (name, text) ->
                Box(Modifier.clickable { clipboard.setText(AnnotatedString(text)) }) {
                    Panel(name) { Text(text) }
                }
            }
        }
    }
}

@Composable
private fun Languages(params: Params, update: (Params) -> Unit) {
    Column {
        Header("языки")
        Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Алфавит для сдвигов и расшифровки. Латиница работает всегда.", color = Dim, modifier = Modifier.padding(horizontal = 10.dp))
            Ciphers.languages.forEach { (id, name) ->
                Pill(name, params.lang == id, Modifier.fillMaxWidth()) { update(params.copy(lang = id)) }
            }
        }
    }
}

private fun serviceEnabled(context: Context): Boolean {
    val me = ComponentName(context, OverlayService::class.java)
    return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == me }
}

@Composable
private fun SettingsTab(prefs: Prefs, params: Params, selected: String, update: (Params) -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(serviceEnabled(context)) }
    var bubble by remember { mutableStateOf(prefs.bubble) }
    var delay by remember { mutableStateOf(prefs.delayMs) }
    LifecycleResumeEffect(Unit) { enabled = serviceEnabled(context); onPauseOrDispose { } }

    Column {
        Header("настройки")
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Panel("Поверх других приложений") {
                Text(if (enabled) "Включено. Нажми на кружок в любом приложении." else
                    "Включи службу blissTranscript в спец. возможностях. Она читает текст в поле ввода, только пока включён живой перевод или нажата кнопка. Пароли не трогает, никуда ничего не отправляет.")
                Pill(if (enabled) "открыть спец. возможности" else "включить", !enabled, Modifier.fillMaxWidth()) {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
                if (!enabled) {
                    Text("Если Android пишет «настройка с ограниченным доступом»: открой сведения о приложении → ⋮ → «Разрешить ограниченные настройки».", color = Dim, fontSize = 13.sp)
                    Pill("сведения о приложении", false, Modifier.fillMaxWidth()) {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Показывать кружок", Modifier.weight(1f))
                    Switch(bubble, { bubble = it; prefs.bubble = it })
                }
                Text("Пауза перед переводом: $delay мс")
                Slider(delay.toFloat(), { delay = it.toInt() / 100 * 100; prefs.delayMs = delay }, valueRange = 200f..1500f)
            }
            Panel("Шифры") {
                Text("Выбран: " + Ciphers.byId(selected).name)
                Text("Сдвиг Цезаря: ${params.shift}")
                Slider(params.shift.toFloat(), { update(params.copy(shift = Math.round(it))) }, valueRange = 1f..25f, steps = 23)
                Text("Высота изгороди и скиталы: ${params.rails}")
                Slider(params.rails.toFloat(), { update(params.copy(rails = Math.round(it))) }, valueRange = 2f..10f, steps = 7)
                Text("Ключ (Виженер, Бофорт, XOR, перестановка; для Гронсфельда цифры)")
                Field(params.key, { update(params.copy(key = it)) }, "ключ")
            }
            Panel("О приложении") { Text("blissTranscript 1.0 · шифров: ${Ciphers.all.size}") }
        }
    }
}
