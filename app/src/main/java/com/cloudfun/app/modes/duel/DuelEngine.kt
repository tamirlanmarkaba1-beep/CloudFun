package com.cloudfun.app.modes.duel

import com.cloudfun.app.data.Kit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

const val ARENA_WIDTH = 1000f
const val FIGHTER_HEIGHT = 90f
const val DUEL_SECONDS = 120f

enum class Sound { HIT, SHOT, BLOCK, HEAL, BOOM, JUMP, WIN, LOSE }

class Fighter(val name: String, val team: Int, val kit: Kit, var x: Float, val human: Boolean) {
    var hp = kit.hp
    var y = 0f
    var vy = 0f
    var facing = if (team == 0) 1 else -1
    var moving = 0
    var blocking = false
    var meleeCd = 0f
    var shotCd = 0f
    var dashCd = 0f
    var healCd = 0f
    var specialCd = 0f
    var dashTime = 0f
    var swing = 0f
    var hurt = 0f
    var regen = 0f
    var burning = 0f
    var arrows = if (kit == Kit.ARCHER) 20 else 0
    var bombs = if (kit == Kit.BOMBER) 8 else 0
    var covers = if (kit == Kit.BOMBER) 3 else 0
    var heals = when (kit) {
        Kit.SWORDSMAN -> 2
        Kit.TANK -> 1
        else -> 0
    }
    var think = 0f
    val alive: Boolean get() = hp > 0f
    val canShoot: Boolean get() = (kit == Kit.ARCHER && arrows > 0) || (kit == Kit.BOMBER && bombs > 0)
}

class Projectile(var x: Float, var y: Float, var vx: Float, var vy: Float, val team: Int, val bomb: Boolean, val damage: Float)

class Cover(val x: Float, var hp: Float)

class Blast(val x: Float, val y: Float, var life: Float = 0.45f)

data class Slot(val name: String, val kit: Kit, val team: Int, val human: Boolean)

/** Дополняет людей ботами до двух равных команд. */
fun duelSlots(
    humans: List<Pair<String, Kit>>,
    teamSize: Int,
    botNames: List<String>,
    random: Random = Random.Default
): List<Slot> {
    val taken = humans.map { it.first }.toSet()
    val bots = (botNames + listOf("Bot-A", "Bot-B", "Bot-C", "Bot-D")).filter { it !in taken }.distinct().iterator()
    // порядок мест: синяя, красная, синяя, красная
    return List(teamSize * 2) { i ->
        val human = humans.getOrNull(i)
        if (human != null) Slot(human.first, human.second, i % 2, true)
        else Slot(bots.next(), Kit.entries.random(random), i % 2, false)
    }
}

class DuelEngine(
    slots: List<Slot>,
    meName: String,
    private val random: Random = Random.Default
) {
    val fighters: List<Fighter>
    val projectiles = mutableListOf<Projectile>()
    val covers = mutableListOf<Cover>()
    val blasts = mutableListOf<Blast>()
    val sounds = mutableListOf<Sound>()
    var timeLeft = DUEL_SECONDS
        private set
    var winner: Int? = null
        private set
    val player: Fighter

    init {
        val count = IntArray(2)
        fighters = slots.map {
            val index = count[it.team]++
            val x = if (it.team == 0) 180f - index * 90f else 820f + index * 90f
            Fighter(it.name, it.team, it.kit, x, it.human)
        }
        // зритель (не попал в состав) следит за первым бойцом
        player = fighters.firstOrNull { it.name == meName } ?: fighters.first()
    }

    /** Действие игрока: локальное или присланное гостем. */
    fun act(name: String, action: String, value: Int) {
        val f = fighters.firstOrNull { it.name == name && it.human } ?: return
        if (winner != null) return
        when (action) {
            "move" -> move(f, value.coerceIn(-1, 1))
            "jump" -> jump(f)
            "dash" -> dash(f)
            "block" -> setBlock(f, value == 1)
            "melee" -> melee(f)
            "shoot" -> shoot(f)
            "heal" -> heal(f)
            "cover" -> placeCover(f)
        }
    }

    /** Боец вышел из игры. */
    fun forfeit(name: String) {
        fighters.firstOrNull { it.name == name }?.hp = 0f
    }

    fun snapshot(): Map<String, Any?> = mapOf(
        "time" to timeLeft,
        "winner" to (winner ?: -1),
        "f" to fighters.map {
            listOf(
                it.x, it.y, it.hp, it.facing, it.moving, if (it.blocking) 1 else 0, it.swing, it.hurt, it.burning,
                it.arrows, it.bombs, it.covers, it.heals, it.meleeCd, it.shotCd, it.dashCd, it.healCd
            )
        },
        "p" to projectiles.map { listOf(it.x, it.y, it.vx, it.vy, it.team, if (it.bomb) 1 else 0) },
        "c" to covers.map { listOf(it.x, it.hp) },
        "b" to blasts.map { listOf(it.x, it.y, it.life) }
    )

    private fun numbers(value: Any?): List<Float> =
        (value as? List<*>)?.map { (it as? Number)?.toFloat() ?: 0f } ?: emptyList()

    private fun rows(value: Any?, size: Int): List<List<Float>> =
        (value as? List<*>)?.map { numbers(it) }?.filter { it.size >= size } ?: emptyList()

    fun apply(state: Map<String, Any?>) {
        timeLeft = (state["time"] as? Number)?.toFloat() ?: timeLeft
        rows(state["f"], 17).zip(fighters).forEach { (v, f) ->
            if (v[2] < f.hp - 0.5f) sounds += Sound.HIT
            f.x = v[0]
            f.y = v[1]
            f.hp = v[2]
            f.facing = v[3].toInt()
            f.moving = v[4].toInt()
            f.blocking = v[5] == 1f
            f.swing = v[6]
            f.hurt = v[7]
            f.burning = v[8]
            f.arrows = v[9].toInt()
            f.bombs = v[10].toInt()
            f.covers = v[11].toInt()
            f.heals = v[12].toInt()
            f.meleeCd = v[13]
            f.shotCd = v[14]
            f.dashCd = v[15]
            f.healCd = v[16]
        }
        projectiles.clear()
        rows(state["p"], 6).forEach {
            projectiles += Projectile(it[0], it[1], it[2], it[3], it[4].toInt(), it[5] == 1f, 0f)
        }
        covers.clear()
        rows(state["c"], 2).forEach { covers += Cover(it[0], it[1]) }
        if (rows(state["b"], 3).size > blasts.size) sounds += Sound.BOOM
        blasts.clear()
        rows(state["b"], 3).forEach { blasts += Blast(it[0], it[1], it[2]) }
        val result = (state["winner"] as? Number)?.toInt() ?: -1
        if (result >= 0 && winner == null) {
            winner = result
            sounds += if (result == player.team) Sound.WIN else Sound.LOSE
        }
    }

    /** Плавность у гостя между снимками: без урона и решений, только движение. */
    fun extrapolate(dt: Float) {
        if (winner != null) return
        timeLeft = max(0f, timeLeft - dt)
        fighters.filter { it.alive }.forEach {
            it.x = (it.x + it.moving * 210f * it.kit.speed * dt).coerceIn(30f, ARENA_WIDTH - 30f)
        }
        projectiles.forEach {
            it.x += it.vx * dt
            it.y += it.vy * dt
        }
        blasts.forEach { it.life = max(0f, it.life - dt) }
    }

    fun move(f: Fighter, direction: Int) {
        f.moving = direction
        if (direction != 0) f.facing = direction
    }

    fun jump(f: Fighter) {
        if (f.alive && f.y <= 0f) {
            f.vy = 520f
            if (f === player) sounds += Sound.JUMP
        }
    }

    fun dash(f: Fighter) {
        if (!f.alive || f.dashCd > 0f) return
        f.dashTime = 0.18f
        f.dashCd = 2.2f
    }

    fun setBlock(f: Fighter, active: Boolean) {
        f.blocking = active && f.alive
    }

    fun melee(f: Fighter) {
        if (!f.alive || f.meleeCd > 0f || f.blocking || winner != null) return
        f.meleeCd = f.kit.meleeCooldown
        f.swing = 0.2f
        val target = fighters.filter { it.alive && it.team != f.team }
            .filter { (it.x - f.x) * f.facing in -20f..100f && abs(it.y - f.y) < 75f }
            .minByOrNull { abs(it.x - f.x) }
        if (target != null) {
            damage(target, f.kit.melee, f.x)
            if (f.kit == Kit.BOMBER) target.burning = 3f
        } else {
            covers.firstOrNull { (it.x - f.x) * f.facing in 0f..90f }?.let { it.hp -= f.kit.melee }
        }
    }

    fun shoot(f: Fighter) {
        if (!f.alive || f.shotCd > 0f || f.blocking || !f.canShoot || winner != null) return
        val startY = f.y + FIGHTER_HEIGHT * 0.65f
        if (f.kit == Kit.ARCHER) {
            f.arrows--
            f.shotCd = 0.8f
            projectiles += Projectile(f.x + f.facing * 30f, startY, f.facing * 760f, 90f, f.team, false, 14f)
        } else {
            f.bombs--
            f.shotCd = 1.6f
            projectiles += Projectile(f.x + f.facing * 30f, startY, f.facing * 390f, 280f, f.team, true, 28f)
        }
        sounds += Sound.SHOT
    }

    fun heal(f: Fighter) {
        if (!f.alive || f.healCd > 0f || f.heals <= 0 || winner != null) return
        f.heals--
        f.healCd = 5f
        if (f.kit == Kit.TANK) f.regen = 8f else f.hp = min(f.kit.hp, f.hp + 35f)
        sounds += Sound.HEAL
    }

    fun placeCover(f: Fighter) {
        if (!f.alive || f.covers <= 0 || f.specialCd > 0f || winner != null) return
        f.covers--
        f.specialCd = 3f
        covers += Cover((f.x + f.facing * 60f).coerceIn(30f, ARENA_WIDTH - 30f), 40f)
        sounds += Sound.BLOCK
    }

    private fun damage(target: Fighter, raw: Float, fromX: Float) {
        var amount = raw * (1f - target.kit.armor)
        val facingAttack = (fromX - target.x) * target.facing >= 0f
        if (target.blocking && facingAttack) {
            amount *= if (target.kit == Kit.SWORDSMAN) 0.15f else 0.55f
            sounds += Sound.BLOCK
        } else {
            sounds += Sound.HIT
        }
        target.hp = max(0f, target.hp - amount)
        target.hurt = 0.2f
        target.x = (target.x + if (target.x >= fromX) 14f else -14f).coerceIn(30f, ARENA_WIDTH - 30f)
        if (!target.alive) {
            target.blocking = false
            target.moving = 0
        }
    }

    private fun explode(x: Float, y: Float, team: Int, power: Float) {
        blasts += Blast(x, y)
        sounds += Sound.BOOM
        fighters.filter { it.alive && it.team != team }.forEach {
            val distance = abs(it.x - x) + abs(it.y + 40f - y) * 0.5f
            if (distance < 130f) damage(it, power * (1f - distance / 220f), x)
        }
        covers.filter { abs(it.x - x) < 100f }.forEach { it.hp -= power }
    }

    fun update(dt: Float) {
        if (winner != null) return
        timeLeft = max(0f, timeLeft - dt)
        fighters.filter { !it.human && it.alive }.forEach { think(it, dt) }
        fighters.forEach { step(it, dt) }
        updateProjectiles(dt)
        covers.removeAll { it.hp <= 0f }
        blasts.forEach { it.life -= dt }
        blasts.removeAll { it.life <= 0f }
        finishIfNeeded()
    }

    private fun step(f: Fighter, dt: Float) {
        f.meleeCd = max(0f, f.meleeCd - dt)
        f.shotCd = max(0f, f.shotCd - dt)
        f.dashCd = max(0f, f.dashCd - dt)
        f.healCd = max(0f, f.healCd - dt)
        f.specialCd = max(0f, f.specialCd - dt)
        f.swing = max(0f, f.swing - dt)
        f.hurt = max(0f, f.hurt - dt)
        if (!f.alive) return
        if (f.regen > 0f) {
            f.regen -= dt
            f.hp = min(f.kit.hp, f.hp + 5f * dt)
        }
        if (f.burning > 0f) {
            f.burning -= dt
            f.hp = max(0f, f.hp - 3f * dt)
        }
        var speed = 210f * f.kit.speed * if (f.blocking) 0.35f else 1f
        var direction = f.moving
        if (f.dashTime > 0f) {
            f.dashTime -= dt
            speed = 800f
            direction = f.facing
        }
        val nextX = (f.x + direction * speed * dt).coerceIn(30f, ARENA_WIDTH - 30f)
        val blocked = f.y < 55f && covers.any { abs(it.x - nextX) < 38f && abs(it.x - nextX) < abs(it.x - f.x) }
        if (!blocked) f.x = nextX
        f.vy -= 1500f * dt
        f.y += f.vy * dt
        if (f.y <= 0f) {
            f.y = 0f
            f.vy = 0f
        }
    }

    private fun updateProjectiles(dt: Float) {
        val iterator = projectiles.iterator()
        while (iterator.hasNext()) {
            val p = iterator.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.vy -= (if (p.bomb) 700f else 220f) * dt
            val cover = covers.firstOrNull { abs(it.x - p.x) < 28f && p.y < 60f }
            val hit = fighters.firstOrNull {
                it.alive && it.team != p.team && abs(it.x - p.x) < 28f && p.y >= it.y && p.y <= it.y + FIGHTER_HEIGHT
            }
            when {
                p.bomb && (hit != null || cover != null || p.y <= 0f) -> {
                    explode(p.x, max(0f, p.y), p.team, p.damage)
                    iterator.remove()
                }
                hit != null -> {
                    damage(hit, p.damage, p.x - p.vx * 0.1f)
                    iterator.remove()
                }
                cover != null -> {
                    cover.hp -= p.damage
                    iterator.remove()
                }
                p.y <= 0f || p.x < 0f || p.x > ARENA_WIDTH -> iterator.remove()
            }
        }
    }

    private fun think(bot: Fighter, dt: Float) {
        bot.think -= dt
        if (bot.think > 0f) return
        bot.think = 0.2f + random.nextFloat() * 0.2f
        val target = fighters.filter { it.alive && it.team != bot.team }.minByOrNull { abs(it.x - bot.x) } ?: return
        val distance = abs(target.x - bot.x)
        val toward = if (target.x >= bot.x) 1 else -1
        bot.facing = toward
        bot.blocking = false
        if (bot.hp < bot.kit.hp * 0.45f) heal(bot)
        val ranged = bot.canShoot
        bot.moving = when {
            ranged && distance < 180f && bot.x > 80f && bot.x < ARENA_WIDTH - 80f -> -toward
            ranged && distance < 420f -> 0
            distance > 75f -> toward
            else -> 0
        }
        if (ranged && distance in 120f..560f && random.nextFloat() < 0.5f) shoot(bot)
        bot.facing = toward
        if (distance < 95f) {
            if (random.nextFloat() < 0.18f) bot.blocking = true else if (random.nextFloat() < 0.65f) melee(bot)
        }
        if (random.nextFloat() < 0.08f) jump(bot)
        if (distance > 320f && random.nextFloat() < 0.1f) dash(bot)
        if (bot.kit == Kit.BOMBER && distance in 200f..400f && random.nextFloat() < 0.06f) placeCover(bot)
        if (covers.any { abs(it.x - bot.x) < 70f }) jump(bot)
    }

    private fun finishIfNeeded() {
        val teams = fighters.filter { it.alive }.map { it.team }.toSet()
        val result = when {
            0 !in teams -> 1
            1 !in teams -> 0
            timeLeft <= 0f -> {
                val mine = fighters.filter { it.team == 0 }.sumOf { (it.hp / it.kit.hp).toDouble() }
                val theirs = fighters.filter { it.team == 1 }.sumOf { (it.hp / it.kit.hp).toDouble() }
                if (mine > theirs) 0 else 1
            }
            else -> return
        }
        winner = result
        fighters.forEach {
            it.moving = 0
            it.blocking = false
        }
        sounds += if (result == player.team) Sound.WIN else Sound.LOSE
    }
}

data class DuelReward(val eloDelta: Int, val emeralds: Int, val xp: Int)

fun duelReward(playerElo: Int, opponentElo: Int, won: Boolean): DuelReward {
    val expected = 1.0 / (1.0 + Math.pow(10.0, (opponentElo - playerElo) / 400.0))
    val delta = Math.round(32 * ((if (won) 1.0 else 0.0) - expected)).toInt()
    return if (won) DuelReward(delta, 30, 60) else DuelReward(delta, 8, 20)
}
