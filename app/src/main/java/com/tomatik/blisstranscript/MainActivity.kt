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
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
        val holder = rememberSaveableStateHolder()
        BackHandler(open != null) { open = null }
        AnimatedContent(
            targetState = open?.let { "c:$it" } ?: "t:$tab",
            transitionSpec = {
                val detail = targetState.startsWith("c:") || initialState.startsWith("c:")
                if (detail) {
                    (fadeIn(tween(260)) + scaleIn(tween(260), 0.92f)) togetherWith
                        (fadeOut(tween(160)) + scaleOut(tween(200), 1.04f))
                } else {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(320)) { it / 4 * dir } + fadeIn(tween(320))) togetherWith
                        (slideOutHorizontally(tween(320)) { -it / 4 * dir } + fadeOut(tween(160)))
                }
            },
            modifier = Modifier.fillMaxSize(), label = "screen"
        ) { screen ->
            holder.SaveableStateProvider(screen) {
                Box(Modifier.fillMaxSize()) {
                    if (screen.startsWith("c:")) {
                        val id = screen.removePrefix("c:")
                        Detail(Ciphers.byId(id), params, selected == id, { selected = id; prefs.cipherId = id }) { open = null }
                    } else when (screen) {
                        "t:0" -> CipherGrid(selected) { open = it }
                        "t:1" -> Auto(params)
                        "t:2" -> Languages(params, update)
                        else -> SettingsTab(prefs, params, selected, update)
                    }
                }
            }
        }
        AnimatedVisibility(
            open == null, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()
        ) { BottomBar(tab) { tab = it } }
    }
}

/** Нажатие с «пружинкой». */
@Composable
private fun Modifier.bouncy(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.93f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "press"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, onClick = onClick)
}

/** Плавное появление снизу; чем больше index, тем позже. */
@Composable
private fun Modifier.appear(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(index.coerceAtMost(8) * 35L); a.animateTo(1f, tween(280)) }
    return graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 24.dp.toPx() }
}

@Composable
private fun BottomBar(tab: Int, pick: (Int) -> Unit) {
    val items = listOf(
        Triple("шифры", R.drawable.ic_lock, 94f), Triple("авто", R.drawable.ic_lock_open, 65f),
        Triple("языки", R.drawable.ic_abc, 65f), Triple("настройки", R.drawable.ic_settings, 87f)
    )
    val total = items.sumOf { it.third.toDouble() }.toFloat()
    val widths = items.map { it.third / total }
    val centers = widths.indices.map { i -> widths.take(i).sum() + widths[i] / 2 }
    fun indexAt(f: Float) = widths.indices.firstOrNull { f < widths.take(it + 1).sum() } ?: widths.lastIndex
    fun widthAt(c: Float): Float {
        val i = centers.indexOfLast { it <= c }
        if (i < 0) return widths.first()
        if (i == centers.lastIndex) return widths.last()
        val t = (c - centers[i]) / (centers[i + 1] - centers[i])
        return widths[i] + (widths[i + 1] - widths[i]) * t
    }

    val scope = rememberCoroutineScope()
    val center = remember { Animatable(centers[tab]) }
    var held by remember { mutableStateOf(false) }
    val onPick by rememberUpdatedState(pick)
    val current by rememberUpdatedState(tab)
    val bounce = spring<Float>(0.7f, Spring.StiffnessMediumLow)
    LaunchedEffect(tab) { center.animateTo(centers[tab], bounce) }
    val grow by animateFloatAsState(if (held) 1.1f else 1f, label = "grow")

    BoxWithConstraints(
        Modifier.padding(start = 24.dp, end = 24.dp, bottom = 19.dp).fillMaxWidth().height(68.dp)
            .clip(RoundedCornerShape(34.dp)).background(Nav).padding(4.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    held = true
                    var x = down.position.x
                    var dragging = false
                    var released = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        x = change.position.x
                        if (!change.pressed) { released = true; break }
                        if (kotlin.math.abs(x - down.position.x) > viewConfiguration.touchSlop) dragging = true
                        if (dragging) {
                            change.consume()
                            val f = (x / size.width).coerceIn(centers.first(), centers.last())
                            scope.launch { center.snapTo(f) }
                        }
                    }
                    held = false
                    // size уже без внутренних отступов
                    val i = if (released) indexAt(x / size.width) else current
                    if (released) onPick(i)
                    scope.launch { center.animateTo(if (released) centers[i] else centers[current], bounce) }
                }
            }
    ) {
        val full = maxWidth
        val pill = widthAt(center.value)
        Box(
            Modifier.offset { androidx.compose.ui.unit.IntOffset(((center.value - pill / 2) * full.toPx()).toInt(), 0) }
                .width(full * pill).fillMaxHeight()
                .graphicsLayer { scaleX = grow; scaleY = grow }
                .clip(RoundedCornerShape(30.dp)).background(Sel)
        )
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, (label, icon, w) ->
                val near = indexAt(center.value) == i
                val scale by animateFloatAsState(if (near) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "icon")
                Column(
                    Modifier.weight(w).fillMaxHeight().semantics {
                        role = Role.Tab
                        selected = i == tab
                        onClick { onPick(i); true }
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Icon(painterResource(icon), null, Modifier.size(32.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = Light)
                    Text(label, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 1, softWrap = false)
                }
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
                    .bouncy { search = !search; query = "" },
                contentAlignment = Alignment.Center
            ) { Icon(painterResource(R.drawable.ic_search), "Поиск", Modifier.size(24.dp), tint = Light) }
        }
        AnimatedVisibility(search, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Field(query, { query = it }, "Найти шифр", Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp))
        }
        LazyVerticalGrid(
            GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 100.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(list, key = { _, c -> c.id }) { index, c ->
                Column(
                    Modifier.animateItem().appear(index).aspectRatio(162f / 159f).clip(RoundedCornerShape(17.dp)).background(Card)
                        .then(if (c.id == selected) Modifier.border(2.dp, Sel, RoundedCornerShape(17.dp)) else Modifier)
                        .bouncy { open(c.id) }.padding(14.dp),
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
    val color by animateColorAsState(if (active) Sel else Nav, tween(250), label = "pill")
    Box(
        modifier.bouncy(click).clip(RoundedCornerShape(30.dp)).background(color)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) { AnimatedContent(text, label = "text") { Text(it, fontSize = 15.sp, textAlign = TextAlign.Center) } }
}

@Composable
private fun Panel(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().animateContentSize().clip(RoundedCornerShape(17.dp)).background(Card).padding(16.dp),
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
            items(found, key = { it.second }) { (name, text) ->
                Box(Modifier.animateItem().bouncy { clipboard.setText(AnnotatedString(text)) }) {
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
            Ciphers.languages.forEachIndexed { i, (id, name) ->
                Pill(name, params.lang == id, Modifier.appear(i).fillMaxWidth()) { update(params.copy(lang = id)) }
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
    var quick by remember { mutableStateOf(prefs.quick) }
    LifecycleResumeEffect(Unit) { enabled = serviceEnabled(context); onPauseOrDispose { } }
    // переключатель могли нажать в панели поверх приложений
    LifecycleResumeEffect(Unit) { quick = prefs.quick; onPauseOrDispose { } }

    Column {
        Header("настройки")
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Panel("Поверх других приложений") {
                Text(if (enabled) "Включено. Кружки работают поверх любого приложения." else
                    "Включи службу blissTranscript в спец. возможностях. Она читает поле ввода только после нажатия на кнопку. Пароли не трогает, никуда ничего не отправляет.")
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Кружок «перевести»", Modifier.weight(1f))
                    Switch(quick, { quick = it; prefs.quick = it })
                }
                Text("Напиши текст и нажми синий кружок. Второе нажатие вернёт оригинал.", color = Dim, fontSize = 13.sp)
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
            Panel("О приложении") { Text("blissTranscript 1.2 · шифров: ${Ciphers.all.size}") }
        }
    }
}
