package com.cloudfun.app.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

val BOT_NAMES = listOf("Alex", "CreeperKid", "RedstonePro", "Notchy", "Enderka", "Diamondik", "Kirka_228", "Blocky")

val QUICK_REACTIONS = listOf("GG", "EZ", "⚔️", "🧱", "🔥", "💀")

enum class RoomEvent(val system: String, val replies: List<String>) {
    JOIN("Игрок вошёл в комнату", listOf("привет!", "йо", "погнали")),
    DUEL_START("Дуэль началась", listOf("⚔️", "удачи!", "щас будет жарко 🔥")),
    DUEL_END("Дуэль окончена", listOf("GG", "красиво", "реванш? ⚔️")),
    BUILD_START("Стройка началась", listOf("🧱", "у меня есть идея", "не подглядывать!")),
    BUILD_END("Время вышло, голосуем", listOf("еле успел", "🔥", "оцените честно")),
    BUILD_RESULT("Победитель выбран", listOf("GG", "заслуженно", "в следующий раз мой 🧱")),
    NIGHT("Наступила ночь", listOf("ставьте факелы!", "слышу зомби 💀", "прячемся")),
    DAY("Рассвет", listOf("выжили!", "идём за рудой", "GG ночь")),
    DEATH("Игрок погиб", listOf("💀", "F", "осторожнее там"))
}

class RoomRepository(private val scope: CoroutineScope, private val random: Random = Random.Default) {
    private val _rooms = MutableStateFlow(seedRooms())
    val rooms: StateFlow<List<Room>> = _rooms.asStateFlow()

    private val _chats = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    val chats: StateFlow<Map<String, List<ChatMessage>>> = _chats.asStateFlow()

    private var nextMessageId = 1L

    private fun seedRooms(): List<Room> = listOf(
        Room(newCode(), "Арена мечников", RoomConfig(GameMode.DUEL, limit = 2), listOf("Alex")),
        Room(newCode(), "Командный бой", RoomConfig(GameMode.DUEL, teamSize = 2, limit = 4), listOf("Notchy", "Blocky")),
        Room(newCode(), "Стройка у озера", RoomConfig(GameMode.BUILD, theme = "Дом у озера"), listOf("Enderka", "Diamondik")),
        Room(
            newCode(), "Ночные шахтёры",
            RoomConfig(GameMode.SURVIVAL, world = WorldSettings("Шахты", random.nextLong(1, 999_999))),
            listOf("Kirka_228")
        )
    )

    private fun newCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString { repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) } }
    }

    fun create(title: String, config: RoomConfig): Room {
        var code = newCode()
        while (find(code) != null) code = newCode()
        val room = Room(code, title.ifBlank { config.mode.title }, config, emptyList())
        _rooms.update { listOf(room) + it }
        return room
    }

    fun find(code: String): Room? = _rooms.value.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) }

    fun join(code: String, nick: String): Boolean {
        val room = find(code) ?: return false
        if (nick in room.members) return true
        if (room.members.size >= room.config.limit) return false
        var members = room.members + nick
        val free = BOT_NAMES.filter { it !in members }.shuffled(random)
        val wanted = if (room.config.mode == GameMode.DUEL) room.config.teamSize * 2 else minOf(room.config.limit, 4)
        members = members + free.take((wanted - members.size).coerceAtLeast(0))
        replace(room.copy(members = members))
        system(room.code, "$nick вошёл в комнату ${room.code}")
        react(room.code, RoomEvent.JOIN, announce = false)
        return true
    }

    fun leave(code: String, nick: String) {
        val room = find(code) ?: return
        replace(room.copy(members = room.members - nick))
    }

    fun replace(room: Room) {
        _rooms.update { list -> list.map { if (it.code == room.code) room else it } }
    }

    /** Сетевая комната: добавить или обновить. */
    fun put(room: Room) {
        _rooms.update { list -> listOf(room) + list.filter { it.code != room.code } }
    }

    fun remove(code: String) {
        _rooms.update { list -> list.filter { it.code != code } }
        _chats.update { it - code }
    }

    fun receive(code: String, author: String, text: String) {
        val clean = text.trim().take(160)
        if (clean.isNotEmpty()) push(code, author.take(20), clean, system = false)
    }

    fun send(code: String, author: String, text: String) {
        val clean = text.trim().take(160)
        if (clean.isEmpty()) return
        push(code, author, clean, system = false)
        if (find(code)?.net == NetType.OFFLINE && random.nextFloat() < 0.45f) {
            val answers = when (clean) {
                "GG" -> listOf("GG", "GG WP")
                "EZ" -> listOf("ну-ну", "реванш!")
                "⚔️", "🔥" -> listOf("🔥", "⚔️")
                "💀" -> listOf("💀", "F")
                "🧱" -> listOf("🧱", "строим!")
                else -> listOf("ага", "согласен", "ок 👍", "хаха", "понял")
            }
            botSay(code, answers)
        }
    }

    fun system(code: String, text: String) = push(code, "Система", text, system = true)

    fun react(code: String, event: RoomEvent, announce: Boolean = true) {
        if (announce) system(code, event.system)
        botSay(code, event.replies)
    }

    fun botSay(code: String, variants: List<String>) {
        scope.launch {
            delay(random.nextLong(500, 1800))
            val room = find(code)
            val bots = if (room?.net == NetType.OFFLINE) room.members.filter { it in BOT_NAMES } else emptyList()
            if (bots.isNotEmpty()) push(code, bots.random(random), variants.random(random), system = false)
        }
    }

    private fun push(code: String, author: String, text: String, system: Boolean) {
        val message = ChatMessage(nextMessageId++, author, text, system)
        _chats.update { it + (code to (it[code].orEmpty() + message).takeLast(80)) }
    }
}
