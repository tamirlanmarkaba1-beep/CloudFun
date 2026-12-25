package com.cloudfun.app.modes.survival

import com.cloudfun.app.data.Biome
import com.cloudfun.app.data.Block
import com.cloudfun.app.data.WorldSettings
import kotlin.math.floor
import kotlin.random.Random

const val WORLD_HEIGHT = 64
const val CHUNK = 16
const val SEA_LEVEL = 30

class WorldGen(private val settings: WorldSettings) {
    private fun hash(x: Int, y: Int, salt: Int): Float {
        var h = settings.seed xor (x * 374761393L) xor (y * 668265263L) xor (salt * 2147483647L)
        h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
        h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
        h = h xor (h ushr 31)
        return ((h ushr 40).toInt() and 0xFFFFFF) / 16777216f
    }

    private fun smooth(t: Float) = t * t * (3 - 2 * t)

    private fun noise(x: Float, y: Float, salt: Int): Float {
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val tx = smooth(x - x0)
        val ty = smooth(y - y0)
        val top = hash(x0, y0, salt) * (1 - tx) + hash(x0 + 1, y0, salt) * tx
        val bottom = hash(x0, y0 + 1, salt) * (1 - tx) + hash(x0 + 1, y0 + 1, salt) * tx
        return top * (1 - ty) + bottom * ty
    }

    fun biome(x: Int): Biome {
        val list = Biome.entries.filter { it in settings.biomes }.ifEmpty { listOf(Biome.PLAINS) }
        val value = noise(x / 48f, 0f, 11)
        return list[(value * list.size).toInt().coerceIn(0, list.size - 1)]
    }

    private fun amplitude(biome: Biome) = when (biome) {
        Biome.PLAINS -> 3f
        Biome.FOREST -> 6f
        Biome.MOUNTAINS -> 18f
    }

    fun surface(x: Int): Int {
        var amp = 0f
        for (offset in -8..8 step 4) amp += amplitude(biome(x + offset))
        amp /= 5f
        val rough = (noise(x / 14f, 3f, 5) - 0.45f) * 2f * amp + (noise(x / 5f, 7f, 6) - 0.5f) * 2f
        val lift = if (biome(x) == Biome.MOUNTAINS) amp * 0.35f else 0f
        return (SEA_LEVEL - 1 - rough - lift).toInt().coerceIn(8, SEA_LEVEL + 7)
    }

    private fun base(x: Int, y: Int, top: Int): Block {
        if (y >= WORLD_HEIGHT - 1) return Block.BEDROCK
        if (y < top) return if (y >= SEA_LEVEL) Block.WATER else Block.AIR
        val biome = biome(x)
        val beach = top >= SEA_LEVEL - 1
        if (y == top) return when {
            beach -> Block.SAND
            biome == Biome.MOUNTAINS && top < 17 -> Block.SNOW
            else -> Block.GRASS
        }
        if (y <= top + 3) return if (beach) Block.SAND else Block.DIRT
        if (settings.caves && y > top + 5) {
            if (noise(x / 9f, y / 6f, 21) > 0.68f) {
                return if (y > WORLD_HEIGHT - 8) Block.LAVA else Block.AIR
            }
        }
        val roll = hash(x, y, 31)
        val depth = y - top
        return when {
            y > 46 && roll < 0.012f -> Block.DIAMOND_ORE
            y > 40 && roll < 0.026f -> Block.GOLD_ORE
            depth > 8 && roll < 0.062f -> Block.IRON_ORE
            roll > 0.91f -> Block.COAL_ORE
            else -> Block.STONE
        }
    }

    private fun treeAt(x: Int): Int {
        val top = surface(x)
        if (top >= SEA_LEVEL - 1 || x % 4 != 0) return 0
        val chance = when (biome(x)) {
            Biome.FOREST -> 0.8f
            Biome.PLAINS -> 0.18f
            Biome.MOUNTAINS -> 0.12f
        }
        if (hash(x, 1, 41) > chance) return 0
        return 3 + (hash(x, 2, 42) * 3).toInt()
    }

    fun chunk(cx: Int): Array<Block> {
        val data = Array(CHUNK * WORLD_HEIGHT) { Block.AIR }
        for (local in 0 until CHUNK) {
            val x = cx * CHUNK + local
            val top = surface(x)
            for (y in 0 until WORLD_HEIGHT) data[y * CHUNK + local] = base(x, y, top)
        }
        for (x in cx * CHUNK - 2 until cx * CHUNK + CHUNK + 2) {
            val height = treeAt(x)
            if (height == 0) continue
            val top = surface(x)
            fun put(wx: Int, wy: Int, block: Block) {
                val local = wx - cx * CHUNK
                if (local in 0 until CHUNK && wy in 0 until WORLD_HEIGHT && data[wy * CHUNK + local] == Block.AIR) {
                    data[wy * CHUNK + local] = block
                }
            }
            for (i in 1..height) put(x, top - i, Block.LOG)
            for (dx in -2..2) for (dy in -2..0) {
                if (!(kotlin.math.abs(dx) == 2 && dy == -2)) put(x + dx, top - height + dy, Block.LEAVES)
            }
        }
        return data
    }

    fun spawnX(): Int {
        val middle = settings.size.width / 2
        val range = settings.size.width / 2 - 4
        for (offset in 0 until range) {
            for (x in intArrayOf(middle + offset, middle - offset)) {
                if (surface(x) < SEA_LEVEL - 1 && treeAt(x) == 0) return x
            }
        }
        return middle
    }

    fun random(salt: Long) = Random(settings.seed xor salt)
}

class World(val settings: WorldSettings) {
    val gen = WorldGen(settings)
    val width = settings.size.width
    private val chunks = HashMap<Int, Array<Block>>()
    val changes = HashMap<Int, Block>()

    private fun key(x: Int, y: Int) = y * width + x

    fun get(x: Int, y: Int): Block {
        if (x < 0 || x >= width || y >= WORLD_HEIGHT) return Block.BEDROCK
        if (y < 0) return Block.AIR
        val chunk = chunks.getOrPut(x / CHUNK) {
            val data = gen.chunk(x / CHUNK)
            changes.forEach { (k, block) ->
                val cx = k % width
                if (cx / CHUNK == x / CHUNK) data[(k / width) * CHUNK + cx % CHUNK] = block
            }
            data
        }
        return chunk[y * CHUNK + x % CHUNK]
    }

    fun set(x: Int, y: Int, block: Block) {
        if (x < 0 || x >= width || y < 0 || y >= WORLD_HEIGHT - 1) return
        get(x, y)
        chunks.getValue(x / CHUNK)[y * CHUNK + x % CHUNK] = block
        changes[key(x, y)] = block
    }

    fun loadChange(index: Int, block: Block) {
        changes[index] = block
        chunks.clear()
    }
}
