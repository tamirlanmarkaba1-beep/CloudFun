package com.cloudfun.app.net

import java.io.BufferedReader
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingDeque
import kotlin.concurrent.thread

const val LAN_PORT = 47821

/** Канал комнаты. Сообщения от других участников приходят в [Events.message] из фонового потока. */
interface Link {
    val id: String

    interface Events {
        fun opened()
        fun message(msg: Msg)
        fun closed(reason: String)
    }

    fun start(events: Events)

    /** [latestOnly] — снимок состояния: новый заменяет ещё не отправленный. */
    fun send(msg: Msg, latestOnly: Boolean = false)

    fun close()
}

fun newPeerId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

/** Очередь отправки в одном потоке; устаревшие снимки выбрасываются. */
internal class Outbox(private val deliver: (Msg, Boolean) -> Unit, private val onError: (Exception) -> Unit) {
    private class Item(val msg: Msg, val latestOnly: Boolean)

    private val queue = LinkedBlockingDeque<Item>(512)

    @Volatile
    private var running = true

    private val worker = thread(isDaemon = true, name = "cloudfun-out") {
        while (running || queue.isNotEmpty()) {
            val item = try {
                queue.take()
            } catch (e: InterruptedException) {
                break
            }
            try {
                deliver(item.msg, item.latestOnly)
            } catch (e: Exception) {
                if (running) onError(e)
            }
        }
    }

    fun add(msg: Msg, latestOnly: Boolean) {
        if (!running) return
        if (latestOnly) queue.removeIf { it.latestOnly && it.msg["t"] == msg["t"] && it.msg["from"] == msg["from"] }
        queue.offerLast(Item(msg, latestOnly))
    }

    /** Дожидается отправки очереди (не дольше секунды) и останавливает поток. */
    fun finish(after: () -> Unit) {
        running = false
        thread(isDaemon = true) {
            worker.join(1000)
            worker.interrupt()
            runCatching(after)
        }
    }
}

object LanCode {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val LENGTH = 7

    fun encode(ip: String): String {
        var value = ip.split('.').fold(0L) { acc, part -> acc * 256 + part.toLong() }
        val chars = CharArray(LENGTH)
        for (i in LENGTH - 1 downTo 0) {
            chars[i] = ALPHABET[(value % 32).toInt()]
            value /= 32
        }
        return String(chars)
    }

    fun decode(code: String): String? {
        if (code.length != LENGTH) return null
        var value = 0L
        for (c in code.uppercase()) {
            val digit = ALPHABET.indexOf(c)
            if (digit < 0) return null
            value = value * 32 + digit
        }
        if (value > 0xFFFFFFFFL) return null
        return listOf(24, 16, 8, 0).joinToString(".") { ((value shr it) and 255).toString() }
    }

    /** IPv4 телефона в локальной сети (Wi-Fi или точка доступа). */
    fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()
}

private const val MAX_LINE = 200_000

private fun BufferedReader.readBounded(): String? {
    val out = StringBuilder()
    while (true) {
        val c = read()
        if (c < 0) return null
        if (c == '\n'.code) return out.toString()
        if (out.length >= MAX_LINE) return null
        out.append(c.toChar())
    }
}

private fun OutputStream.writeLine(text: String) {
    write((text + "\n").toByteArray(Charsets.UTF_8))
    flush()
}

/** Телефон хоста сам является сервером и пересылает сообщения гостей друг другу. */
class LanHostLink(private val port: Int = LAN_PORT) : Link {
    override val id = newPeerId()

    private class Client(val socket: Socket) {
        @Volatile
        var peerId = ""
        lateinit var outbox: Outbox
    }

    private var server: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Client>()

    @Volatile
    private var closed = false

    /** Бросает исключение, если порт занят. */
    fun bind() {
        server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress(port))
        }
    }

    override fun start(events: Link.Events) {
        val socket = server ?: return
        thread(isDaemon = true, name = "cloudfun-accept") {
            while (!closed) {
                val accepted = runCatching { socket.accept() }.getOrNull() ?: break
                if (clients.size >= 8) {
                    runCatching { accepted.close() }
                    continue
                }
                serve(accepted, events)
            }
        }
        events.opened()
    }

    private fun serve(socket: Socket, events: Link.Events) {
        socket.tcpNoDelay = true
        socket.soTimeout = 15_000
        val client = Client(socket)
        client.outbox = Outbox({ msg, _ -> socket.getOutputStream().writeLine(Json.encode(msg)) }, { drop(client, events) })
        clients += client
        thread(isDaemon = true, name = "cloudfun-client") {
            try {
                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                while (!closed) {
                    val line = reader.readBounded() ?: break
                    val msg = asMsg(Json.decode(line)) ?: continue
                    val from = msg.str("from")
                    // участник не может писать от имени хоста или другого гостя
                    if (client.peerId.isEmpty()) {
                        if (from.isEmpty() || from == id || clients.any { it.peerId == from }) break
                        client.peerId = from
                    } else if (from != client.peerId) continue
                    val state = msg.bool("state")
                    clients.filter { it !== client }.forEach { it.outbox.add(msg, state) }
                    events.message(msg)
                }
            } catch (e: Exception) {
                // разрыв соединения или мусор в канале
            }
            drop(client, events)
        }
    }

    private fun drop(client: Client, events: Link.Events) {
        if (!clients.remove(client)) return
        runCatching { client.socket.close() }
        client.outbox.finish {}
        if (!closed && client.peerId.isNotEmpty()) events.message(mapOf("t" to "bye", "from" to client.peerId))
    }

    override fun send(msg: Msg, latestOnly: Boolean) {
        clients.forEach { it.outbox.add(msg, latestOnly) }
    }

    override fun close() {
        closed = true
        runCatching { server?.close() }
        clients.forEach { client -> client.outbox.finish { client.socket.close() } }
    }
}

class LanClientLink(private val host: String, private val port: Int = LAN_PORT) : Link {
    override val id = newPeerId()
    private val socket = Socket()

    @Volatile
    private var closed = false
    private var outbox: Outbox? = null

    override fun start(events: Link.Events) {
        thread(isDaemon = true, name = "cloudfun-join") {
            var reason = "Хост закрыл комнату"
            try {
                socket.connect(InetSocketAddress(host, port), 6000)
                socket.tcpNoDelay = true
                socket.soTimeout = 15_000
                outbox = Outbox({ msg, _ -> socket.getOutputStream().writeLine(Json.encode(msg)) }, { })
                events.opened()
                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                while (!closed) {
                    val line = reader.readBounded() ?: break
                    events.message(asMsg(Json.decode(line)) ?: continue)
                }
            } catch (e: Exception) {
                reason = if (outbox == null) "Не удалось подключиться: проверь, что вы в одной сети Wi-Fi" else "Связь с хостом потеряна"
            }
            if (!closed) events.closed(reason)
        }
    }

    override fun send(msg: Msg, latestOnly: Boolean) {
        outbox?.add(msg, latestOnly)
    }

    override fun close() {
        closed = true
        val pending = outbox
        if (pending == null) runCatching { socket.close() } else pending.finish { socket.close() }
    }
}

/** Комната в Realtime Database: события добавляются в список, снимки перезаписываются по игроку. */
class FireLink(private val client: FirebaseClient, private val code: String, private val isHost: Boolean) : Link {
    override val id = newPeerId()
    private val root = "cloudfun/live/$code"

    @Volatile
    private var closed = false
    private var outbox: Outbox? = null

    @Volatile
    private var stream: java.net.HttpURLConnection? = null

    override fun start(events: Link.Events) {
        outbox = Outbox(
            { msg, latestOnly -> if (latestOnly) client.put("$root/state/$id", msg) else client.push("$root/events", msg) },
            { error -> if (!closed) events.message(mapOf("t" to "neterror", "from" to id, "text" to (error.message ?: "нет сети"))) }
        )
        thread(isDaemon = true, name = "cloudfun-stream") {
            var first = true
            var failures = 0
            while (!closed && failures < 5) {
                try {
                    val connection = client.stream(root)
                    stream = connection
                    var event = ""
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        while (!closed) {
                            val line = reader.readLine() ?: break
                            if (line.startsWith("event:")) {
                                event = line.substring(6).trim()
                            } else if (line.startsWith("data:")) {
                                if (event == "cancel" || event == "auth_revoked") break
                                if (event != "put" && event != "patch") continue
                                val data = asMsg(Json.decode(line.substring(5).trim())) ?: continue
                                failures = 0
                                if (data.str("path") == "/") {
                                    // то, что уже лежало в комнате до нас, повторно не проигрываем
                                    if (first) {
                                        first = false
                                        events.opened()
                                    }
                                } else {
                                    deliver(data.str("path"), data["data"], events)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    failures++
                    if (first && !closed) {
                        events.closed(e.message ?: "Нет соединения с Firebase")
                        return@thread
                    }
                    runCatching { Thread.sleep(1000L * failures) }
                }
            }
            if (!closed) events.closed("Связь с Firebase потеряна")
        }
    }

    private fun deliver(path: String, data: Any?, events: Link.Events) {
        if (path.startsWith("/events/") || path.startsWith("/state/")) {
            val msg = asMsg(data) ?: return
            if (msg.str("from") != id) events.message(msg)
        }
    }

    override fun send(msg: Msg, latestOnly: Boolean) {
        outbox?.add(msg, latestOnly)
    }

    override fun close() {
        closed = true
        val pending = outbox ?: return
        pending.finish {
            client.delete("$root/state/$id")
            if (isHost) {
                client.delete("cloudfun/lobby/$code")
                client.delete(root)
            }
            stream?.disconnect()
        }
    }
}
