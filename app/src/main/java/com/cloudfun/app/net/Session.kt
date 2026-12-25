package com.cloudfun.app.net

data class Member(val id: String, val name: String)

/**
 * Участие в сетевой комнате: список игроков, чат и игровые сообщения.
 * Все публичные поля и колбэки живут в потоке, заданном [post]; [tick] вызывается раз в секунду.
 */
class Session(
    private val link: Link,
    private val nick: String,
    val isHost: Boolean,
    private val limit: Int,
    private val post: (() -> Unit) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis
) {
    val myId: String = link.id
    var me: String = nick
        private set
    var roster: List<Member> = if (isHost) listOf(Member(link.id, nick)) else emptyList()
        private set

    /** Описание комнаты: хост задаёт, гости получают в приветствии. */
    var info: Msg = emptyMap()

    var onRoster: (() -> Unit)? = null
    var onWelcome: (() -> Unit)? = null
    var onChat: ((String, String) -> Unit)? = null
    var onSystem: ((String) -> Unit)? = null
    var onClosed: ((String) -> Unit)? = null

    /** Игровые сообщения; подписывается открытый экран режима. */
    var listener: ((Msg) -> Unit)? = null

    val joined: Boolean get() = isHost || roster.any { it.id == myId }

    private val seen = HashMap<String, Long>()
    private var hostSeen = clock()
    private var opened = false
    private var closed = false
    private var seconds = 0
    private var netErrorShown = false

    fun start() {
        link.start(object : Link.Events {
            override fun opened() = post {
                opened = true
                hostSeen = clock()
                if (!isHost) emit("hello", "nick" to nick)
            }

            override fun message(msg: Msg) = post { handle(msg) }

            override fun closed(reason: String) = post { fail(reason) }
        })
    }

    private fun emit(type: String, vararg pairs: Pair<String, Any?>) {
        if (!closed) link.send(mapOf("t" to type, "from" to myId, *pairs))
    }

    fun send(type: String, vararg pairs: Pair<String, Any?>) = emit(type, *pairs)

    fun sendState(type: String, vararg pairs: Pair<String, Any?>) {
        if (!closed) link.send(mapOf("t" to type, "from" to myId, "state" to true, *pairs), latestOnly = true)
    }

    fun chat(text: String) = emit("chat", "nick" to me, "text" to text)

    fun nameOf(id: String): String? = roster.firstOrNull { it.id == id }?.name

    val hostId: String get() = roster.firstOrNull()?.id.orEmpty()

    private fun uniqueName(wanted: String): String {
        val base = wanted.trim().take(16).ifEmpty { "Игрок" }
        var name = base
        var number = 2
        while (name == "Система" || roster.any { it.name == name }) name = "$base ${number++}"
        return name
    }

    private fun broadcastRoster() {
        emit("roster", "members" to roster.map { mapOf("id" to it.id, "name" to it.name) }, "info" to info)
        onRoster?.invoke()
    }

    private fun handle(msg: Msg) {
        if (closed) return
        val from = msg.str("from")
        if (from.isEmpty() || from == myId) return
        seen[from] = clock()
        if (from == hostId) hostSeen = clock()
        when (msg.str("t")) {
            "neterror" -> Unit
            "hello" -> if (isHost) {
                if (roster.none { it.id == from }) {
                    if (roster.size >= limit) {
                        emit("reject", "to" to from)
                        return
                    }
                    val member = Member(from, uniqueName(msg.str("nick")))
                    roster = roster + member
                    onSystem?.invoke("${member.name} вошёл в комнату")
                }
                broadcastRoster()
                listener?.invoke(mapOf("t" to "joined", "from" to from))
            }
            "roster" -> if (!isHost) {
                val members = msg.list("members").mapNotNull { asMsg(it) }.map { Member(it.str("id"), it.str("name")) }
                // первый в списке — хост; чужие списки не принимаем
                if (members.firstOrNull()?.id != from) return
                val wasJoined = joined
                hostSeen = clock()
                info = msg.map("info")
                roster = members
                members.firstOrNull { it.id == myId }?.let { me = it.name }
                onRoster?.invoke()
                if (!wasJoined && joined) onWelcome?.invoke()
            }
            "reject" -> if (!isHost && msg.str("to") == myId) fail("Комната заполнена")
            "bye" -> {
                if (isHost) {
                    val gone = roster.firstOrNull { it.id == from } ?: return
                    roster = roster - gone
                    onSystem?.invoke("${gone.name} вышел")
                    broadcastRoster()
                    listener?.invoke(mapOf("t" to "left", "from" to from, "name" to gone.name))
                } else if (from == hostId) {
                    fail("Хост закрыл комнату")
                }
            }
            "ping" -> Unit
            "chat" -> {
                val name = nameOf(from) ?: return
                onChat?.invoke(name, msg.str("text"))
            }
            else -> if (roster.any { it.id == from }) listener?.invoke(msg)
        }
    }

    fun tick() {
        if (closed) return
        seconds++
        if (seconds % 2 == 0 && opened) sendState("ping")
        val now = clock()
        if (isHost) {
            val lost = roster.drop(1).filter { now - (seen[it.id] ?: now) > 12_000 }
            lost.forEach { handle(mapOf("t" to "bye", "from" to it.id)) }
        } else if (!joined) {
            if (opened && seconds % 3 == 0) emit("hello", "nick" to nick)
            if (seconds > 15) fail("Хост не отвечает")
        } else if (now - hostSeen > 14_000) {
            fail("Связь с хостом потеряна")
        }
    }

    private fun fail(reason: String) {
        if (closed) return
        close()
        onClosed?.invoke(reason)
    }

    fun close() {
        if (closed) return
        emit("bye")
        closed = true
        link.close()
    }
}
