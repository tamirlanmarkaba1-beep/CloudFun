package com.cloudfun.app.data

import android.app.Application
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cloudfun.app.audio.Sfx
import com.cloudfun.app.net.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

data class LobbyEntry(val code: String, val title: String, val config: RoomConfig, val host: String, val players: Int)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val storage = Storage(application)
    private val main = Handler(Looper.getMainLooper())
    val repository = RoomRepository(viewModelScope)

    private val _profile = MutableStateFlow<Profile?>(null)
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    private val _worlds = MutableStateFlow<List<WorldSave>>(emptyList())
    val worlds: StateFlow<List<WorldSave>> = _worlds.asStateFlow()

    var cloudStatus by mutableStateOf("Подключение к Firebase…")
        private set
    var email by mutableStateOf("")
        private set
    var databaseUrl by mutableStateOf(FirebaseConfig.DEFAULT_DATABASE_URL)
        private set
    var onlineRooms by mutableStateOf<List<LobbyEntry>>(emptyList())
        private set

    /** Сообщение о проблеме с сетью или комнатой. */
    var notice by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
        private set

    var session: Session? = null
        private set
    private var sessionCode = ""

    private var client: FirebaseClient? = null
    private var refreshToken: String? = null
    private var profileUpdated = 0L
    private var uploadJob: Job? = null

    init {
        viewModelScope.launch {
            _worlds.value = storage.loadWorlds()
            val account = storage.loadAccount()
            refreshToken = account.refreshToken
            email = account.email
            profileUpdated = account.updated
            databaseUrl = account.databaseUrl ?: FirebaseConfig.DEFAULT_DATABASE_URL
            val loaded = storage.loadProfile()
            Sfx.enabled = loaded.sound
            _profile.value = loaded
            syncProfile()
        }
        viewModelScope.launch {
            var seconds = 0
            while (true) {
                delay(1000)
                seconds++
                session?.tick()
                if (seconds % 10 == 0) heartbeat()
            }
        }
    }

    val nick: String get() = _profile.value?.nick ?: "Steve"

    /** Имя игрока внутри комнаты: в сетевой комнате хост делает имена уникальными. */
    fun nameIn(room: Room): String = if (room.net == NetType.OFFLINE) nick else session?.me ?: nick

    // ---------- Firebase и профиль ----------

    private suspend fun cloud(): FirebaseClient = withContext(Dispatchers.IO) {
        synchronized(this@AppViewModel) {
            client ?: FirebaseClient(databaseUrl).also { created ->
                created.onAuthChanged = { state ->
                    main.post {
                        refreshToken = state.refreshToken
                        email = state.email
                        viewModelScope.launch { storage.saveToken(state.refreshToken, state.email) }
                    }
                }
                created.signIn(refreshToken, email)
                client = created
            }
        }
    }

    private suspend fun syncProfile(preferCloud: Boolean = false) {
        try {
            val firebase = cloud()
            val uid = firebase.auth?.uid ?: return
            val remote = withContext(Dispatchers.IO) { asMsg(firebase.get("cloudfun/users/$uid")) }
            val local = _profile.value ?: return
            if (remote != null && (preferCloud || remote.long("updated") > profileUpdated)) {
                val merged = profileFromMsg(remote, local)
                profileUpdated = remote.long("updated")
                _profile.value = merged
                storage.saveProfile(merged, profileUpdated)
            } else {
                upload(firebase, local)
            }
            cloudStatus = "Профиль сохранён в облаке"
        } catch (e: Exception) {
            cloudStatus = "Офлайн: ${e.message ?: "нет сети"}"
        }
    }

    private suspend fun upload(firebase: FirebaseClient, profile: Profile) {
        val uid = firebase.auth?.uid ?: return
        withContext(Dispatchers.IO) { firebase.put("cloudfun/users/$uid", profileToMsg(profile, profileUpdated)) }
    }

    fun updateProfile(change: (Profile) -> Profile) {
        val current = _profile.value ?: return
        val next = change(current)
        _profile.value = next
        Sfx.enabled = next.sound
        profileUpdated = System.currentTimeMillis()
        viewModelScope.launch { storage.saveProfile(_profile.value ?: next, profileUpdated) }
        uploadJob?.cancel()
        uploadJob = viewModelScope.launch {
            delay(1500)
            try {
                upload(cloud(), _profile.value ?: next)
                cloudStatus = "Профиль сохранён в облаке"
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                cloudStatus = "Офлайн: ${e.message ?: "нет сети"}"
            }
        }
    }

    fun setDatabase(url: String) {
        val clean = url.trim().trimEnd('/')
        if (!clean.startsWith("https://")) {
            cloudStatus = "Адрес базы должен начинаться с https://"
            return
        }
        databaseUrl = clean
        client = null
        cloudStatus = "Подключение…"
        viewModelScope.launch {
            storage.saveDatabaseUrl(clean)
            syncProfile()
        }
    }

    /** register = true привязывает почту к нынешнему профилю, false — входит в существующий. */
    fun account(mail: String, password: String, register: Boolean) {
        viewModelScope.launch {
            busy = true
            try {
                val firebase = cloud()
                withContext(Dispatchers.IO) {
                    if (register) firebase.linkEmail(mail.trim(), password) else firebase.signInEmail(mail.trim(), password)
                }
                email = mail.trim()
                syncProfile(preferCloud = !register)
            } catch (e: Exception) {
                cloudStatus = e.message ?: "Не удалось войти"
            }
            busy = false
        }
    }

    // ---------- Миры ----------

    fun saveWorld(save: WorldSave) {
        _worlds.update { list -> listOf(save) + list.filter { it.id != save.id } }
        viewModelScope.launch { storage.saveWorlds(_worlds.value) }
    }

    fun deleteWorld(id: String) {
        _worlds.update { list -> list.filter { it.id != id } }
        viewModelScope.launch { storage.saveWorlds(_worlds.value) }
    }

    // ---------- Комнаты ----------

    private fun attach(link: Link, code: String, isHost: Boolean, limit: Int): Session {
        session?.close()
        val created = Session(link, nick, isHost, limit, { block -> main.post(block) })
        session = created
        sessionCode = code
        created.onChat = { author, text -> repository.receive(code, author, text) }
        created.onSystem = { repository.system(code, it) }
        created.onRoster = {
            repository.find(code)?.let { room ->
                repository.replace(room.copy(members = created.roster.map { it.name }))
            }
        }
        created.onClosed = { reason ->
            notice = reason
            busy = false
            if (session === created) {
                session = null
                repository.remove(code)
            }
        }
        return created
    }

    fun host(title: String, config: RoomConfig, net: NetType, onReady: (String) -> Unit) {
        notice = null
        if (net == NetType.OFFLINE) {
            val room = repository.create(title, config)
            repository.join(room.code, nick)
            onReady(room.code)
            return
        }
        viewModelScope.launch {
            busy = true
            try {
                val name = title.ifBlank { config.mode.title }
                val code: String
                val link: Link
                if (net == NetType.LAN) {
                    val address = withContext(Dispatchers.IO) { LanCode.localAddress() }
                        ?: error("Подключись к Wi-Fi или включи точку доступа")
                    val server = LanHostLink()
                    session?.close()
                    session = null
                    withContext(Dispatchers.IO) {
                        // порт прошлой комнаты освобождается не мгновенно
                        runCatching { server.bind() }.onFailure {
                            Thread.sleep(1200)
                            server.bind()
                        }
                    }
                    code = LanCode.encode(address)
                    link = server
                } else {
                    val firebase = cloud()
                    val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
                    code = String(CharArray(6) { alphabet[Random.nextInt(alphabet.length)] })
                    withContext(Dispatchers.IO) {
                        firebase.delete("cloudfun/live/$code")
                        firebase.put("cloudfun/lobby/$code", lobbyNode(roomToMsg(name, config), 1))
                    }
                    link = FireLink(firebase, code, true)
                }
                val created = attach(link, code, true, config.limit)
                created.info = roomToMsg(name, config)
                repository.put(Room(code, name, config, listOf(nick), net, host = true))
                created.start()
                repository.system(code, "Комната открыта. Код: $code")
                busy = false
                onReady(code)
            } catch (e: Exception) {
                busy = false
                notice = e.message ?: "Не удалось создать комнату"
            }
        }
    }

    private fun lobbyNode(info: Msg, players: Int): Msg =
        info + mapOf("host" to nick, "players" to players, "updated" to mapOf(".sv" to "timestamp"))

    private suspend fun heartbeat() {
        val current = session ?: return
        val room = repository.find(sessionCode) ?: return
        if (!current.isHost || room.net != NetType.ONLINE) return
        runCatching {
            val firebase = cloud()
            withContext(Dispatchers.IO) {
                firebase.put("cloudfun/lobby/$sessionCode", lobbyNode(current.info, current.roster.size))
            }
        }
    }

    fun refreshOnline() {
        viewModelScope.launch {
            try {
                val firebase = cloud()
                val data = withContext(Dispatchers.IO) { asMsg(firebase.get("cloudfun/lobby")) }.orEmpty()
                val now = System.currentTimeMillis()
                onlineRooms = data.mapNotNull { (code, value) ->
                    val node = asMsg(value) ?: return@mapNotNull null
                    // запас на расхождение часов телефона и сервера
                    if (now - node.long("updated") > 120_000) return@mapNotNull null
                    LobbyEntry(code, node.str("title").take(28), configFromMsg(node), node.str("host"), node.int("players", 1))
                }
            } catch (e: Exception) {
                onlineRooms = emptyList()
                cloudStatus = "Офлайн: ${e.message ?: "нет сети"}"
            }
        }
    }

    fun join(rawCode: String, onReady: (String) -> Unit) {
        val code = rawCode.trim().uppercase()
        notice = null
        val local = repository.find(code)
        if (local != null && local.net == NetType.OFFLINE) {
            if (repository.join(code, nick)) onReady(code) else notice = "Комната заполнена"
            return
        }
        viewModelScope.launch {
            busy = true
            try {
                val net: NetType
                val link: Link
                if (code.length == LanCode.LENGTH) {
                    net = NetType.LAN
                    link = LanClientLink(LanCode.decode(code) ?: error("Неверный код"))
                } else {
                    net = NetType.ONLINE
                    val firebase = cloud()
                    val node = withContext(Dispatchers.IO) { firebase.get("cloudfun/lobby/$code") }
                    if (node == null) error("Комната не найдена")
                    link = FireLink(firebase, code, false)
                }
                val created = attach(link, code, false, 8)
                created.onWelcome = {
                    val config = configFromMsg(created.info)
                    repository.put(
                        Room(code, created.info.str("title"), config, created.roster.map { it.name }, net, host = false)
                    )
                    busy = false
                    onReady(code)
                }
                created.start()
            } catch (e: Exception) {
                busy = false
                notice = e.message ?: "Не удалось подключиться"
            }
        }
    }

    fun leave(code: String) {
        val room = repository.find(code) ?: return
        if (room.net == NetType.OFFLINE) {
            repository.leave(code, nick)
        } else {
            session?.close()
            session = null
            repository.remove(code)
        }
    }

    fun chat(room: Room, text: String) {
        repository.send(room.code, nameIn(room), text)
        if (room.net != NetType.OFFLINE && text.isNotBlank()) session?.chat(text.trim().take(160))
    }

    override fun onCleared() {
        session?.close()
    }
}
