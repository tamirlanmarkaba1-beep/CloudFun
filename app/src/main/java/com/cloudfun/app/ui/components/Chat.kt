package com.cloudfun.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cloudfun.app.data.Block
import com.cloudfun.app.data.ChatMessage
import com.cloudfun.app.data.QUICK_REACTIONS
import com.cloudfun.app.ui.theme.*

/** По сети реакции ходят строками, а на экране рисуются пиксельными значками. */
@Composable
private fun Reaction(code: String) {
    when (code) {
        "⚔️" -> PixelIcon(PixelArt.SWORD, size = 20.dp)
        "🧱" -> BlockIcon(Block.BRICK, size = 20.dp)
        "🔥" -> PixelIcon(PixelArt.FIRE, size = 20.dp)
        "💀" -> PixelIcon(PixelArt.SKULL, size = 20.dp)
        else -> Text(code, color = Gold, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun ChatPanel(messages: List<ChatMessage>, me: String, onSend: (String) -> Unit, modifier: Modifier = Modifier) {
    var draft by remember { mutableStateOf("") }
    val state = rememberLazyListState()
    LaunchedEffect(messages.lastOrNull()?.id) {
        if (messages.isNotEmpty()) state.animateScrollToItem(messages.lastIndex)
    }
    fun submit() {
        onSend(draft)
        draft = ""
    }
    Column(modifier.background(CardDark).padding(6.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state) {
            items(messages, key = { it.id }) { message ->
                val color = when {
                    message.system -> Gold
                    message.author == me -> Emerald
                    else -> TextMain
                }
                if (!message.system && message.text in QUICK_REACTIONS) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${message.author}: ", color = color, style = MaterialTheme.typography.bodySmall)
                        Reaction(message.text)
                    }
                } else {
                    Text(
                        if (message.system) "· ${message.text}" else "${message.author}: ${message.text}",
                        color = color,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            QUICK_REACTIONS.forEach { reaction ->
                Box(
                    Modifier.clickable { onSend(reaction) }.pixelBox(CardLight).size(36.dp),
                    contentAlignment = Alignment.Center
                ) { Reaction(reaction) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            PixelTextField(
                value = draft,
                onValueChange = { draft = it.take(160) },
                hint = "Сообщение",
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() })
            )
            BlockButton("", { submit() }, Modifier.width(44.dp), art = PixelArt.RIGHT, color = CardLight)
        }
    }
}
