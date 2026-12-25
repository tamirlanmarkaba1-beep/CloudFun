package com.cloudfun.app.modes.duel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.cloudfun.app.audio.Sfx
import com.cloudfun.app.data.*
import com.cloudfun.app.net.*
import kotlin.random.Random

class DuelViewModel : ViewModel() {
    var engine by mutableStateOf<DuelEngine?>(null)
        private set
    var frame by mutableLongStateOf(0L)
        private set
    var reward by mutableStateOf<DuelReward?>(null)
        private set
    var kit by mutableStateOf<Kit?>(null)
        private set

    private var session: Session? = null
    private val picks = HashMap<String, Kit>()
    private var sinceSnapshot = 0f
    private var left = false
    private var right = false

    val isGuest: Boolean get() = session?.isHost == false

    fun bind(app: AppViewModel, room: Room) {
        session = if (room.net == NetType.OFFLINE) null else app.session
        session?.listener = { onMessage(it, app, room) }
    }

    fun unbind() {
        session?.listener = null
    }

    fun choose(value: Kit) {
        kit = value
        val net = session ?: return
        if (!net.isHost) net.send("kit", "kit" to value.name)
    }

    fun start(app: AppViewModel, room: Room) {
        val net = session
        if (net != null && !net.isHost) return
        val mine = kit ?: room.config.kit
        val humans = if (net == null) {
            listOf(app.nick to mine)
        } else {
            net.roster.take(room.config.teamSize * 2).map {
                it.name to (if (it.id == net.myId) mine else picks[it.id] ?: room.config.kit)
            }
        }
        val bots = if (net == null) room.members else BOT_NAMES
        val slots = duelSlots(humans, room.config.teamSize, bots)
        net?.send("duelStart", "slots" to slots.map { listOf(it.name, it.kit.name, it.team, it.human) })
        begin(slots, app, room)
    }

    private fun begin(slots: List<Slot>, app: AppViewModel, room: Room) {
        reward = null
        left = false
        right = false
        engine = DuelEngine(slots, app.nameIn(room))
        app.repository.react(room.code, RoomEvent.DUEL_START)
    }

    fun toLobby() {
        if (isGuest) return
        engine = null
        reward = null
        session?.send("duelLobby")
    }

    fun act(action: String, value: Int = 0) {
        val game = engine ?: return
        val net = session
        if (net != null && !net.isHost) net.send("input", "a" to action, "v" to value)
        else game.act(game.player.name, action, value)
    }

    fun steer(direction: Int, pressed: Boolean) {
        if (direction < 0) {
            if (left == pressed) return
            left = pressed
        } else {
            if (right == pressed) return
            right = pressed
        }
        act("move", if (pressed) direction else if (left) -1 else if (right) 1 else 0)
    }

    private fun onMessage(msg: Msg, app: AppViewModel, room: Room) {
        val net = session ?: return
        val from = msg.str("from")
        if (net.isHost) {
            when (msg.str("t")) {
                "kit" -> Kit.entries.firstOrNull { it.name == msg.str("kit") }?.let { picks[from] = it }
                "input" -> net.nameOf(from)?.let { engine?.act(it, msg.str("a"), msg.int("v")) }
                "left" -> engine?.forfeit(msg.str("name"))
            }
            return
        }
        if (from != net.hostId) return
        when (msg.str("t")) {
            "duelStart" -> {
                val slots = msg.list("slots").mapNotNull { row ->
                    val v = row as? List<*> ?: return@mapNotNull null
                    val chosen = Kit.entries.firstOrNull { it.name == v.getOrNull(1) } ?: return@mapNotNull null
                    Slot(v.getOrNull(0).toString(), chosen, (v.getOrNull(2) as? Number)?.toInt() ?: 0, v.getOrNull(3) == true)
                }
                if (slots.size >= 2) begin(slots, app, room)
            }
            "duel", "duelEnd" -> engine?.apply(msg.map("s"))
            "duelLobby" -> {
                engine = null
                reward = null
            }
        }
    }

    fun step(dt: Float, app: AppViewModel, room: Room) {
        val game = engine ?: return
        val net = session
        if (net != null && !net.isHost) {
            game.extrapolate(dt)
        } else {
            val running = game.winner == null
            game.update(dt)
            if (net != null) {
                sinceSnapshot += dt
                if (running && game.winner != null) {
                    net.send("duelEnd", "s" to game.snapshot())
                } else if (running && sinceSnapshot >= 0.1f) {
                    sinceSnapshot = 0f
                    net.sendState("duel", "s" to game.snapshot())
                }
            }
        }
        Sfx.drain(game.sounds)
        frame++
        val winner = game.winner ?: return
        if (reward != null) return
        val won = winner == game.player.team
        val elo = app.profile.value?.elo ?: 1000
        val result = duelReward(elo, elo + Random.nextInt(-80, 81), won)
        reward = result
        app.updateProfile {
            it.copy(
                elo = (it.elo + result.eloDelta).coerceAtLeast(0),
                duelWins = it.duelWins + if (won) 1 else 0,
                duelLosses = it.duelLosses + if (won) 0 else 1,
                emeralds = it.emeralds + result.emeralds,
                xp = it.xp + result.xp
            )
        }
        app.repository.react(room.code, RoomEvent.DUEL_END)
    }
}
