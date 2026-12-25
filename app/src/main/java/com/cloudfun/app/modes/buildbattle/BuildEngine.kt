package com.cloudfun.app.modes.buildbattle

import com.cloudfun.app.data.Block
import kotlin.random.Random

const val PLOT_SIZE = 12
const val PLOT_HEIGHT = 10

val THEMES = listOf("Башня", "Портал", "Дом у озера", "Мост")

class Plot(val owner: String) {
    private val cells = Array(PLOT_SIZE * PLOT_SIZE * PLOT_HEIGHT) { Block.AIR }
    private val history = ArrayDeque<List<Pair<Int, Block>>>()

    private fun index(x: Int, y: Int, z: Int) = y * PLOT_SIZE * PLOT_SIZE + z * PLOT_SIZE + x

    fun inside(x: Int, y: Int, z: Int) = x in 0 until PLOT_SIZE && y in 0 until PLOT_HEIGHT && z in 0 until PLOT_SIZE

    fun get(x: Int, y: Int, z: Int): Block = if (inside(x, y, z)) cells[index(x, y, z)] else Block.AIR

    fun blockCount(): Int = cells.count { it != Block.AIR }

    fun variety(): Int = cells.filter { it != Block.AIR }.toSet().size

    fun highest(): Int {
        for (y in PLOT_HEIGHT - 1 downTo 0) {
            for (z in 0 until PLOT_SIZE) for (x in 0 until PLOT_SIZE) if (get(x, y, z) != Block.AIR) return y + 1
        }
        return 0
    }

    private fun apply(changes: List<Pair<Int, Block>>): Boolean {
        val real = changes.filter { cells[it.first] != it.second }
        if (real.isEmpty()) return false
        history.addLast(real.map { it.first to cells[it.first] })
        if (history.size > 100) history.removeFirst()
        real.forEach { cells[it.first] = it.second }
        return true
    }

    fun set(x: Int, y: Int, z: Int, block: Block): Boolean =
        inside(x, y, z) && apply(listOf(index(x, y, z) to block))

    fun fillLayer(y: Int, block: Block): Boolean {
        if (y !in 0 until PLOT_HEIGHT) return false
        val changes = mutableListOf<Pair<Int, Block>>()
        for (z in 0 until PLOT_SIZE) for (x in 0 until PLOT_SIZE) {
            if (block == Block.AIR || get(x, y, z) == Block.AIR) changes += index(x, y, z) to block
        }
        return apply(changes)
    }

    fun encode(): String = String(CharArray(cells.size) { 'A' + cells[it].ordinal })

    fun load(data: String) {
        if (data.length != cells.size) return
        for (i in cells.indices) cells[i] = Block.entries.getOrElse(data[i] - 'A') { Block.AIR }
        history.clear()
    }

    fun undo(): Boolean {
        val last = history.removeLastOrNull() ?: return false
        last.forEach { cells[it.first] = it.second }
        return true
    }
}

enum class Phase { BUILDING, VOTING, RESULTS }

data class Standing(val owner: String, val score: Double)

class BuildRound(
    val playerName: String,
    botNames: List<String>,
    val theme: String,
    val seconds: Int,
    private val random: Random = Random.Default,
    /** false — соперники люди: их участки и голоса приходят по сети. */
    val bots: Boolean = true
) {
    val participants: List<String> = listOf(playerName) + botNames.filter { it != playerName }.distinct().take(7)
        .ifEmpty { if (bots) listOf("Alex") else emptyList() }
    private val plots: Map<String, Plot> = participants.associateWith { Plot(it) }
    private val votes = mutableMapOf<String, Int>()

    var phase = Phase.BUILDING
        private set
    var timeLeft = seconds.toFloat()
        private set
    var standings: List<Standing> = emptyList()
        private set

    fun tick(dt: Float) {
        if (phase != Phase.BUILDING) return
        timeLeft = (timeLeft - dt).coerceAtLeast(0f)
        if (timeLeft <= 0f) finishBuilding()
    }

    fun visiblePlot(viewer: String, owner: String): Plot? =
        if (phase == Phase.BUILDING && viewer != owner) null else plots[owner]

    fun editablePlot(editor: String): Plot? = if (phase == Phase.BUILDING) plots[editor] else null

    fun finishBuilding() {
        if (phase != Phase.BUILDING) return
        if (bots) participants.drop(1).forEach { name -> generateBotBuild(plots.getValue(name), theme, random) }
        phase = Phase.VOTING
        timeLeft = 0f
    }

    fun receivePlot(owner: String, data: String) {
        if (phase != Phase.BUILDING && owner != playerName) plots[owner]?.load(data)
    }

    /** Участок соперника, пришедший чуть раньше, чем у нас вышло время. */
    fun plotData(owner: String): String? = plots[owner]?.encode()

    fun myVotes(): Map<String, Int> = votes.toMap()

    /** Подсчёт у хоста: кто -> (за кого -> звёзды). Пропущенный голос равен трём. */
    fun tally(all: Map<String, Map<String, Int>>): List<Standing> = participants.map { owner ->
        val empty = plots.getValue(owner).blockCount() == 0
        val received = participants.filter { it != owner }.map { voter ->
            if (empty) 1.0 else (all[voter]?.get(owner) ?: 3).coerceIn(1, 5).toDouble()
        }
        Standing(owner, if (received.isEmpty()) 0.0 else received.average())
    }.sortedByDescending { it.score }

    fun showResults(result: List<Standing>) {
        if (result.isEmpty()) return
        standings = result
        phase = Phase.RESULTS
        timeLeft = 0f
    }

    fun vote(owner: String, stars: Int): Boolean {
        if (phase != Phase.VOTING || owner == playerName || owner !in plots) return false
        votes[owner] = stars.coerceIn(1, 5)
        return true
    }

    fun voteOf(owner: String): Int = votes[owner] ?: 0

    fun finishVoting() {
        if (phase != Phase.VOTING) return
        standings = participants.map { owner ->
            val plot = plots.getValue(owner)
            val quality = if (plot.blockCount() == 0) 0.0 else
                (1.0 + minOf(plot.blockCount(), 120) / 60.0 + minOf(plot.variety(), 5) * 0.3 + plot.highest() * 0.05)
                    .coerceAtMost(5.0)
            val received = participants.filter { it != owner }.map { voter ->
                if (voter == playerName) (votes[owner] ?: 3).toDouble()
                else if (quality == 0.0) 1.0
                else (quality + random.nextDouble(-0.6, 0.6)).coerceIn(1.0, 5.0)
            }
            Standing(owner, received.average())
        }.sortedByDescending { it.score }
        phase = Phase.RESULTS
    }
}

fun generateBotBuild(plot: Plot, theme: String, random: Random) {
    val wall = listOf(Block.COBBLE, Block.STONE, Block.BRICK, Block.PLANKS, Block.SNOW).random(random)
    val trim = listOf(Block.LOG, Block.PLANKS, Block.OBSIDIAN, Block.BRICK).random(random)
    when (theme) {
        "Башня" -> {
            val height = random.nextInt(5, PLOT_HEIGHT - 1)
            for (y in 0 until height) for (x in 4..7) for (z in 4..7) {
                val edge = x == 4 || x == 7 || z == 4 || z == 7
                if (edge) plot.set(x, y, z, if (y % 3 == 2 && (x in 5..6 || z in 5..6)) Block.GLASS else wall)
            }
            for (x in 3..8) for (z in 3..8) if (x == 3 || x == 8 || z == 3 || z == 8) plot.set(x, height - 1, z, trim)
            plot.set(4, height, 4, Block.TORCH)
            plot.set(7, height, 7, Block.TORCH)
        }
        "Портал" -> {
            for (x in 1..10) for (z in 4..8) plot.set(x, 0, z, if ((x + z) % 3 == 0) Block.OBSIDIAN else wall)
            val top = random.nextInt(5, 8)
            for (x in 3..8) for (y in 1..top) {
                val frame = x == 3 || x == 8 || y == 1 || y == top
                plot.set(x, y, 6, if (frame) Block.OBSIDIAN else Block.PORTAL)
            }
            plot.set(2, 1, 6, Block.TORCH)
            plot.set(9, 1, 6, Block.TORCH)
        }
        "Дом у озера" -> {
            for (x in 0 until PLOT_SIZE) for (z in 0 until PLOT_SIZE) {
                plot.set(x, 0, z, if (z >= 8) Block.WATER else Block.GRASS)
            }
            for (y in 1..3) for (x in 2..7) for (z in 2..6) {
                if (x == 2 || x == 7 || z == 2 || z == 6) {
                    val door = z == 6 && x == 4 && y < 3
                    if (!door) plot.set(x, y, z, if (y == 2 && (x == 6 || z == 4)) Block.GLASS else wall)
                }
            }
            for (step in 0..2) for (x in 2..7) for (z in (2 + step)..(6 - step)) plot.set(x, 4 + step, z, trim)
            plot.set(9, 1, 3, Block.LOG)
            plot.set(9, 2, 3, Block.LOG)
            for (x in 8..10) for (z in 2..4) plot.set(x, 3, z, Block.LEAVES)
        }
        else -> {
            for (x in 0 until PLOT_SIZE) for (z in 0 until PLOT_SIZE) plot.set(x, 0, z, Block.WATER)
            for (x in 0 until PLOT_SIZE) {
                val rise = if (x in 4..7) 3 else if (x in 2..9) 2 else 1
                for (z in 4..7) plot.set(x, rise, z, wall)
                plot.set(x, rise + 1, 4, trim)
                plot.set(x, rise + 1, 7, trim)
            }
            for (x in listOf(2, 9)) for (y in 1..1) for (z in listOf(4, 7)) plot.set(x, y, z, Block.LOG)
            plot.set(5, 5, 4, Block.TORCH)
            plot.set(6, 5, 7, Block.TORCH)
        }
    }
}
