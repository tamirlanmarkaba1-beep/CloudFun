package com.cloudfun.app.modes.survival

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.cloudfun.app.audio.Sfx
import com.cloudfun.app.data.*
import com.cloudfun.app.net.*

private const val CHANGES_PER_MESSAGE = 4000

class SurvivalViewModel : ViewModel() {
    /** null у гостя, пока хост не прислал мир. */
    var engine by mutableStateOf<SurvivalEngine?>(null)
        private set
    var frame by mutableLongStateOf(0L)
        private set
    var crafting by mutableStateOf(false)
    private var session: Session? = null
    private var worldId = ""
    private var sinceSave = 0f
    private var sinceXp = 0f
    private var sinceState = 0f
    private val incoming = LinkedHashMap<Int, Block>()

    fun bind(app: AppViewModel, room: Room) {
        session = if (room.net == NetType.OFFLINE) null else app.session
        session?.listener = { onMessage(it) }
        if (room.host) load(app, room) else requestWorld()
    }

    fun unbind() {
        session?.listener = null
    }

    fun requestWorld() {
        if (engine == null) session?.send("needWorld")
    }

    private fun load(app: AppViewModel, room: Room) {
        if (engine != null) return
        worldId = room.config.worldId ?: "w_${room.code}_${room.config.world.seed}"
        val save = app.worlds.value.firstOrNull { it.id == worldId }
        val settings = save?.settings ?: room.config.world
        val world = World(settings)
        save?.changes?.forEach { (index, name) ->
            Block.entries.firstOrNull { it.name == name }?.let { world.loadChange(index, it) }
        }
        val game = SurvivalEngine(world)
        if (save != null) {
            game.day = save.day
            game.time = save.time
            game.hp = save.hp
            game.hunger = save.hunger
            save.x?.let { game.player.x = it }
            save.y?.let { game.player.y = it }
            save.inventory.forEach { (name, amount) ->
                Item.entries.firstOrNull { it.name == name }?.let { game.give(it, amount) }
            }
        } else {
            starterKit(game)
        }
        engine = game
    }

    private fun starterKit(game: SurvivalEngine) {
        game.give(Item.TORCH, 4)
        game.give(Item.APPLE, 3)
    }

    private fun sendWorld(to: String) {
        val net = session ?: return
        val game = engine ?: return
        val chunks = game.world.changes.entries.map { "${it.key}:${it.value.ordinal}" }
            .chunked(CHANGES_PER_MESSAGE).ifEmpty { listOf(emptyList()) }
        chunks.forEachIndexed { index, part ->
            net.send(
                "world", "to" to to, "settings" to worldToMsg(game.world.settings),
                "changes" to part.joinToString(";"), "time" to game.time, "day" to game.day,
                "first" to (index == 0), "last" to (index == chunks.lastIndex)
            )
        }
    }

    private fun receiveWorld(msg: Msg) {
        if (msg.bool("first")) incoming.clear()
        msg.str("changes").split(';').forEach { pair ->
            val index = pair.substringBefore(':').toIntOrNull() ?: return@forEach
            val block = pair.substringAfter(':').toIntOrNull()?.let { Block.entries.getOrNull(it) } ?: return@forEach
            incoming[index] = block
        }
        if (!msg.bool("last")) return
        val world = World(worldFromMsg(msg.map("settings")))
        incoming.forEach { (index, block) -> world.loadChange(index, block) }
        val game = SurvivalEngine(world)
        game.mirror = true
        game.time = msg.float("time")
        game.day = msg.int("day", 1)
        starterKit(game)
        engine = game
    }

    private fun onMessage(msg: Msg) {
        val net = session ?: return
        val from = msg.str("from")
        val game = engine
        when (msg.str("t")) {
            "needWorld" -> if (net.isHost) sendWorld(from)
            "world" -> if (!net.isHost && from == net.hostId && msg.str("to") == net.myId && game == null) receiveWorld(msg)
            "block" -> {
                val block = Block.entries.getOrNull(msg.int("b", -1)) ?: return
                game?.remoteChange(msg.int("x"), msg.int("y"), block)
            }
            "surv" -> {
                val name = net.nameOf(from) ?: return
                game ?: return
                game.remotePlayer(name, msg.float("x"), msg.float("y"), msg.int("f", 1))
                if (!net.isHost && from == net.hostId) {
                    game.time = msg.float("time", game.time)
                    game.day = msg.int("day", game.day)
                    game.applyMobs(msg.list("mobs"))
                }
            }
            "hit" -> if (net.isHost) game?.remoteHit(msg.int("id"), msg.float("d"))
            "left" -> game?.removePlayer(msg.str("name"))
        }
    }

    fun save(app: AppViewModel) {
        val game = engine ?: return
        if (game.mirror) return
        app.saveWorld(
            WorldSave(
                id = worldId,
                settings = game.world.settings,
                day = game.day,
                time = game.time,
                hp = game.hp,
                hunger = game.hunger,
                x = game.player.x,
                y = game.player.y,
                inventory = game.inventory.entries.associate { it.key.name to it.value },
                changes = game.world.changes.entries.associate { it.key to it.value.name },
                updated = System.currentTimeMillis()
            )
        )
    }

    fun step(dt: Float, app: AppViewModel, room: Room) {
        val game = engine ?: return
        game.update(dt)
        val net = session
        game.events.forEach { event ->
            when (event) {
                is WorldEvent.Message -> app.repository.system(room.code, event.text)
                WorldEvent.Nightfall -> app.repository.react(room.code, RoomEvent.NIGHT)
                WorldEvent.Dawn -> app.repository.react(room.code, RoomEvent.DAY)
                WorldEvent.Death -> app.repository.react(room.code, RoomEvent.DEATH)
                is WorldEvent.BlockChanged ->
                    net?.send("block", "x" to event.x, "y" to event.y, "b" to event.block.ordinal)
            }
        }
        game.events.clear()
        if (net != null) {
            game.hits.forEach { (id, damage) -> net.send("hit", "id" to id, "d" to damage) }
            sinceState += dt
            if (sinceState >= 0.12f) {
                sinceState = 0f
                val p = game.player
                if (net.isHost) {
                    net.sendState(
                        "surv", "x" to p.x, "y" to p.y, "f" to p.facing,
                        "time" to game.time, "day" to game.day, "mobs" to game.mobSnapshot()
                    )
                } else {
                    net.sendState("surv", "x" to p.x, "y" to p.y, "f" to p.facing)
                }
            }
        }
        game.hits.clear()
        Sfx.drain(game.sounds)
        sinceSave += dt
        sinceXp += dt
        if (sinceSave >= 20f) {
            sinceSave = 0f
            save(app)
        }
        if (sinceXp >= 60f) {
            sinceXp = 0f
            app.updateProfile { it.copy(xp = it.xp + 15, emeralds = it.emeralds + 3) }
        }
        frame++
    }

    fun refresh() {
        frame++
    }
}
