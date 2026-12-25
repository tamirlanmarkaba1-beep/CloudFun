package com.cloudfun.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cloudfun.app.data.AVATAR_COLORS
import com.cloudfun.app.ui.theme.*
import kotlinx.coroutines.delay

/** Пиксельная рамка: срезанные «ступенькой» углы и объёмная фаска. */
fun Modifier.pixelBox(
    fill: Color,
    border: Color = Color.Black,
    pressed: Boolean = false,
    bevel: Boolean = true
): Modifier = drawBehind {
    val p = 3.dp.toPx()
    val w = size.width
    val h = size.height
    drawRect(border, Offset(p, 0f), Size(w - 2 * p, h))
    drawRect(border, Offset(0f, p), Size(w, h - 2 * p))
    drawRect(fill, Offset(p, p), Size(w - 2 * p, h - 2 * p))
    if (bevel) {
        val light = Color.White.copy(alpha = 0.28f)
        val dark = Color.Black.copy(alpha = 0.32f)
        val top = if (pressed) dark else light
        val bottom = if (pressed) light else dark
        drawRect(top, Offset(p, p), Size(w - 2 * p, p))
        drawRect(top, Offset(p, 2 * p), Size(p, h - 4 * p))
        drawRect(bottom, Offset(p, h - 2 * p), Size(w - 2 * p, p))
        drawRect(bottom, Offset(w - 2 * p, 2 * p), Size(p, h - 4 * p))
    }
}

private fun Modifier.pixelClick(source: MutableInteractionSource, enabled: Boolean, onClick: () -> Unit): Modifier =
    clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)

@Composable
fun BlockCard(
    modifier: Modifier = Modifier,
    border: Color = Outline,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val clickable = if (onClick != null) modifier.pixelClick(source, true, onClick) else modifier
    Column(
        clickable.pixelBox(CardDark, border, bevel = false).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

@Composable
fun BlockButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Emerald,
    enabled: Boolean = true,
    art: PixelArt? = null
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        modifier
            .pixelClick(source, enabled, onClick)
            .pixelBox(if (enabled) color else Outline, pressed = pressed)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (art != null) PixelIcon(art, size = 16.dp)
        if (text.isNotEmpty()) {
            Text(
                text,
                color = if (color == CardLight || !enabled) TextMain else Deepslate,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Text(
        text,
        modifier
            .pixelClick(source, true, onClick)
            .pixelBox(if (selected) Color(0xFF0C4A38) else CardLight, if (selected) Emerald else Outline, selected)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        color = if (selected) Emerald else TextMain,
        style = MaterialTheme.typography.labelLarge,
        textAlign = TextAlign.Center
    )
}

/** Кнопка, которая сообщает о нажатии и отпускании (для движения и блока). */
@Composable
fun HoldButton(
    text: String,
    onHold: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    color: Color = CardLight,
    art: PixelArt? = null
) {
    val callback by rememberUpdatedState(onHold)
    var pressed by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { callback(false) } }
    Box(
        modifier
            .size(size)
            .pixelBox(if (pressed) Emerald.copy(alpha = 0.6f) else color.copy(alpha = 0.85f), pressed = pressed)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    callback(true)
                    waitForUpOrCancellation()
                    pressed = false
                    callback(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (art != null) PixelIcon(art, size = size * 0.45f)
        else Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun PixelTextField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextMain),
        cursorBrush = SolidColor(Emerald),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { field ->
            Box(
                Modifier.pixelBox(Deepslate, Outline, pressed = true).padding(horizontal = 12.dp, vertical = 11.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) Text(hint, color = TextMuted, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                field()
            }
        }
    )
}

@Composable
fun PixelDialog(
    title: String,
    onDismiss: () -> Unit,
    confirm: String,
    onConfirm: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalContentColor provides TextMain) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth(0.8f).heightIn(max = 340.dp)
                    .pixelBox(CardDark, Emerald, bevel = false).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Emerald)
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
                Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BlockButton("Отмена", onDismiss, color = CardLight)
                    BlockButton(confirm, onConfirm)
                }
            }
        }
    }
}

@Composable
fun PixelLoader(modifier: Modifier = Modifier) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(180)
            step = (step + 1) % 4
        }
    }
    Canvas(modifier.size(width = 88.dp, height = 16.dp)) {
        val side = size.height
        repeat(4) { i ->
            drawRect(if (i == step) Emerald else Outline, Offset(i * side * 1.5f, 0f), Size(side, side))
        }
    }
}

@Composable
fun StatBar(label: String, fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            val cell = size.width / 20f
            val full = (fraction.coerceIn(0f, 1f) * 20f + 0.99f).toInt()
            for (i in 0 until 20) {
                drawRect(
                    if (i < full) color else Color.Black.copy(alpha = 0.6f),
                    Offset(i * cell, 0f), Size(cell - 1.5f, size.height)
                )
            }
        }
    }
}

@Composable
fun PixelAvatar(pixels: List<Int>, frame: Color?, modifier: Modifier = Modifier, size: Dp = 64.dp) {
    Canvas(modifier.size(size).border(3.dp, frame ?: Outline).padding(3.dp)) {
        val p = this.size.width / 8f
        pixels.forEachIndexed { index, color ->
            drawRect(
                Color(AVATAR_COLORS[color.coerceIn(0, AVATAR_COLORS.lastIndex)]),
                Offset(index % 8 * p, index / 8 * p),
                Size(p + 0.6f, p + 0.6f)
            )
        }
    }
}

/** Игровой цикл: работает только пока экран активен. */
@Composable
fun GameLoop(onFrame: (Float) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val current by rememberUpdatedState(onFrame)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                current(((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f))
                last = now
            }
        }
    }
}

fun formatTime(seconds: Float): String {
    val total = seconds.toInt().coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}
