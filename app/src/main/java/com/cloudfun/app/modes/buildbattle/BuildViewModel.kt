package com.cloudfun.app.modes.buildbattle

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import com.cloudfun.app.audio.Sfx
import com.cloudfun.app.data.AppViewModel
import com.cloudfun.app.data.Block
import com.cloudfun.app.data.Room
import com.cloudfun.app.data.RoomEvent
import com.cloudfun.app.data.NetType
import com.cloudfun.app.net.*
import com.cloudfun.app.modes.duel.Sound

enum class Tool(val title: String) { PLACE("Ставить"), REMOVE("Ломать") }

class BuildViewModel : ViewModel() {
    var round by mutableStateOf<BuildRound?>(null)
        private set
    var version by mutableIntStateOf(0)
        private set
    var secondsLeft by mutableIntStateOf(0)
        private set
    var block by mutableStateOf(Block.PLANKS)
    var tool by mutableStateOf(Tool.PLACE)
    var layer by mutableIntStateOf(0)
        private set
    var flight by mutableStateOf(false)
        private set
    var pan by mutableStateOf(Offset.Zero)
        private set
    var zoom by mutableFloatStateOf(1f)
        private set
    var viewing by mutableStateOf("")

    private var session: Session? = null
    private val pendingPlots = HashMap<String, String>()
    private val receivedVotes = HashMap<String, Map<String, Int>>()

    var votesSent by mutableStateOf(false)
        private set
    var votesReceived by mutableIntStateOf(0)
        private set

    fun bind(app: AppViewModel, room: Room) {
        session = if (room.net == NetType.OFFLINE) null else app.session
        session?.listener = { onMessage(it, app, room) }
    }

    fun unbind() {
        session?.listener = null
    }

    fun start(app: AppViewModel, room: Room) {
        val net = session
        if (net == null) {
            begin(app.nick, room.members, room.config.theme, room.config.buildSeconds, true, app, room)
        } else if (net.isHost) {
            val names = net.roster.map { it.name }
            net.send("buildStart", "names" to names, "theme" to room.config.theme, "seconds" to room.config.buildSeconds)
            begin(net.me, names, room.config.theme, room.config.buildSeconds, names.size < 2, app, room)
        }
    }

    private fun begin(
        me: String, names: List<String>, theme: String, seconds: Int, bots: Boolean, app: AppViewModel, room: Room
    ) {
        val created = BuildRound(me, names, theme, seconds, bots = bots)
        round = created
        pendingPlots.clear()
        receivedVotes.clear()
        votesSent = false
        votesReceived = 0
        viewing = created.playerName
        secondsLeft = created.seconds
        layer = 0
        flight = false
        resetCamera()
        version++
        app.repository.react(room.code, RoomEvent.BUILD_START)
        app.repository.system(room.code, "Тема раунда: $theme")
    }

    fun toLobby() {
        round = null
    }

    private fun onMessage(msg: Msg, app: AppViewModel, room: Room) {
        val net = session ?: return
        val from = msg.str("from")
        val fromHost = !net.isHost && from == net.hostId
        val game = round
        when (msg.str("t")) {
            "buildStart" -> if (fromHost) {
                val names = msg.list("names").filterIsInstance<String>()
                if (net.me in names) {
                    begin(net.me, names, msg.str("theme"), msg.int("seconds", 180), names.size < 2, app, room)
                }
            }
            "buildEnd" -> if (fromHost) finishLocal(app, room)
            "plot" -> {
                val name = net.nameOf(from) ?: return
                if (game == null || game.phase == Phase.BUILDING) pendingPlots[name] = msg.str("cells")
                else game.receivePlot(name, msg.str("cells"))
                version++
            }
            "votes" -> if (net.isHost) {
                val name = net.nameOf(from) ?: return
                receivedVotes[name] = msg.list("votes").mapNotNull { row ->
                    val v = row as? List<*> ?: return@mapNotNull null
                    v.getOrNull(0).toString() to ((v.getOrNull(1) as? Number)?.toInt() ?: 3)
                }.toMap()
                votesReceived = receivedVotes.size
            }
            "results" -> if (fromHost && game != null) {
                val result = msg.list("rows").mapNotNull { row ->
                    val v = row as? List<*> ?: return@mapNotNull null
                    Standing(v.getOrNull(0).toString(), (v.getOrNull(1) as? Number)?.toDouble() ?: 0.0)
                }
                game.showResults(result)
                reward(app, room)
            }
        }
    }

    private fun resetCamera() {
        pan = Offset.Zero
        zoom = 1f
    }

    fun toggleFlight() {
        flight = !flight
        if (!flight) {
            layer = layer.coerceAtMost(2)
            resetCamera()
        }
    }

    fun changeLayer(delta: Int) {
        layer = (layer + delta).coerceIn(0, if (flight || round?.phase != Phase.BUILDING) PLOT_HEIGHT - 1 else 2)
    }

    fun transform(move: Offset, scale: Float) {
        if (!flight && round?.phase == Phase.BUILDING) return
        pan += move
        zoom = (zoom * scale).coerceIn(0.5f, 3f)
    }

    fun step(dt: Float, app: AppViewModel, room: Room) {
        val game = round ?: return
        if (game.phase != Phase.BUILDING) return
        game.tick(dt)
        secondsLeft = kotlin.math.ceil(game.timeLeft).toInt()
        if (game.phase == Phase.VOTING) {
            if (session?.isHost == true) session?.send("buildEnd")
            onBuildingEnded(app, room)
        }
    }

    /** Досрочное окончание: в сетевой комнате только по решению хоста. */
    fun finishNow(app: AppViewModel, room: Room) {
        if (session?.isHost == false) return
        if (round?.phase != Phase.BUILDING) return
        session?.send("buildEnd")
        finishLocal(app, room)
    }

    private fun finishLocal(app: AppViewModel, room: Room) {
        val game = round ?: return
        if (game.phase != Phase.BUILDING) return
        game.finishBuilding()
        onBuildingEnded(app, room)
    }

    private fun onBuildingEnded(app: AppViewModel, room: Room) {
        val game = round ?: return
        // свой участок отправляется только после окончания стройки
        session?.send("plot", "cells" to (game.plotData(game.playerName) ?: ""))
        pendingPlots.forEach { (name, cells) -> game.receivePlot(name, cells) }
        pendingPlots.clear()
        viewing = game.participants.getOrElse(1) { game.playerName }
        secondsLeft = 0
        resetCamera()
        version++
        app.repository.react(room.code, RoomEvent.BUILD_END)
    }

    private fun edit(change: (Plot) -> Boolean) {
        val game = round ?: return
        val plot = game.editablePlot(game.playerName) ?: return
        if (change(plot)) {
            Sfx.play(Sound.BLOCK)
            version++
        }
    }

    /** floorCell лежит на плоскости слоя, topCell — под верхней гранью блоков слоя. */
    fun tap(floorCell: Pair<Int, Int>, topCell: Pair<Int, Int>) = edit { plot ->
        if (tool == Tool.PLACE) {
            plot.set(floorCell.first, layer, floorCell.second, block)
        } else {
            val cell = if (plot.get(topCell.first, layer, topCell.second) != Block.AIR) topCell else floorCell
            plot.set(cell.first, layer, cell.second, Block.AIR)
        }
    }

    fun fill() = edit { it.fillLayer(layer, if (tool == Tool.PLACE) block else Block.AIR) }

    fun undo() = edit { it.undo() }

    fun vote(owner: String, stars: Int) {
        if (round?.vote(owner, stars) == true) version++
    }

    fun sendVotes() {
        val game = round ?: return
        val net = session ?: return
        net.send("votes", "votes" to game.myVotes().map { listOf(it.key, it.value) })
        votesSent = true
    }

    fun finishVoting(app: AppViewModel, room: Room) {
        val game = round ?: return
        if (game.phase != Phase.VOTING) return
        val net = session
        if (net != null && !net.isHost) return
        if (game.bots) {
            game.finishVoting()
        } else {
            game.showResults(game.tally(receivedVotes + (game.playerName to game.myVotes())))
        }
        net?.send("results", "rows" to game.standings.map { listOf(it.owner, it.score) })
        reward(app, room)
    }

    private fun reward(app: AppViewModel, room: Room) {
        val game = round ?: return
        val winner = game.standings.firstOrNull()?.owner ?: return
        version++
        val won = winner == game.playerName
        app.updateProfile {
            it.copy(
                buildWins = it.buildWins + if (won) 1 else 0,
                emeralds = it.emeralds + if (won) 50 else 10,
                xp = it.xp + if (won) 80 else 30
            )
        }
        Sfx.play(if (won) Sound.WIN else Sound.LOSE)
        app.repository.system(room.code, "Победитель стройки: $winner")
        app.repository.react(room.code, RoomEvent.BUILD_RESULT, announce = false)
    }
}
