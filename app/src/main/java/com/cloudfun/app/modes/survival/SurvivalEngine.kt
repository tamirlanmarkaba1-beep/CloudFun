package com.cloudfun.app.modes.survival

import com.cloudfun.app.data.Block
import com.cloudfun.app.data.Difficulty
import com.cloudfun.app.modes.duel.Sound
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.random.Random

const val DAY_LENGTH = 240f

/** x — центр тела, y — ступни; единица измерения — блок, ось y направлена вниз. */
open class Body(var x: Float, var y: Float) {
    var vy = 0f
    var grounded = false
    var facing = 1
}

enum class MobType(val title: String, val hp: Float, val damage: Float, val speed: Float, val hostile: Boolean) {
    ZOMBIE("Зомби", 24f, 3f, 1.7f, true),
    SLIME("Пещерный слизень", 16f, 2f, 1.2f, true),
    PIG("Свинья", 10f, 0f, 0.8f, false)
}

class Mob(val type: MobType, x: Float, y: Float, val id: Int) : Body(x, y) {
    var hp = type.hp
    var hurt = 0f
    var attackCd = 0f
    var wander = 0
}

/** Спутник: бот (remote = false) или другой игрок по сети. */
class Companion(val name: String, x: Float, y: Float, val remote: Boolean = false) : Body(x, y) {
    var actionCd = 3f
}

sealed interface WorldEvent {
    data class BlockChanged(val x: Int, val y: Int, val block: Block, val actor: String) : WorldEvent
    data class Message(val text: String) : WorldEvent
    data object Nightfall : WorldEvent
    data object Dawn : WorldEvent
    data object Death : WorldEvent
}

class SurvivalEngine(val world: World, private val random: Random = Random.Default) {
    val player = Body(world.gen.spawnX() + 0.5f, world.gen.surface(world.gen.spawnX()).toFloat())
    var hp = 20f
    var hunger = 20f
    var time = DAY_LENGTH * 0.1f
    var day = 1
    var selected: Item? = null
    var moving = 0
    var jumping = false
    var miningTarget: Pair<Int, Int>? = null
        private set
    var miningProgress = 0f
        private set
    val inventory = LinkedHashMap<Item, Int>()
    val mobs = mutableListOf<Mob>()
    val companions = mutableListOf<Companion>()
    val events = mutableListOf<WorldEvent>()
    val sounds = mutableListOf<Sound>()

    /** true у гостя: мобами и временем управляет хост. */
    var mirror = false

    /** Удары гостя по мобам, которые нужно отправить хосту: (id, урон). */
    val hits = mutableListOf<Pair<Int, Float>>()
    private var nextMobId = 1
    private var spawnTimer = 2f
    private var attackCd = 0f
    private var starveTimer = 0f
    private var wasNight = false

    val isNight: Boolean get() = time > DAY_LENGTH * 0.55f
    val daylight: Float
        get() {
            val t = time / DAY_LENGTH
            return when {
                t < 0.05f -> 0.25f + t / 0.05f * 0.75f
                t < 0.5f -> 1f
                t < 0.6f -> 1f - (t - 0.5f) / 0.1f * 0.75f
                else -> 0.25f
            }
        }

    val pickTier: Int get() = inventory.keys.maxOfOrNull { it.tier } ?: 0

    fun count(item: Item) = inventory[item] ?: 0

    fun give(item: Item, amount: Int) {
        inventory[item] = count(item) + amount
    }

    private fun take(item: Item, amount: Int) {
        val left = count(item) - amount
        if (left > 0) inventory[item] = left else {
            inventory.remove(item)
            if (selected == item) selected = null
        }
    }

    fun nearBench(): Boolean {
        val px = floor(player.x).toInt()
        val py = floor(player.y).toInt()
        for (x in px - 4..px + 4) for (y in py - 4..py + 2) if (world.get(x, y) == Block.WORKBENCH) return true
        return false
    }

    fun canCraft(recipe: Recipe) =
        recipe.cost.all { count(it.key) >= it.value } && (!recipe.bench || nearBench())

    fun craft(recipe: Recipe): Boolean {
        if (!canCraft(recipe)) return false
        recipe.cost.forEach { take(it.key, it.value) }
        give(recipe.result, recipe.count)
        sounds += Sound.BLOCK
        return true
    }

    private fun inReach(x: Int, y: Int) =
        abs(x + 0.5f - player.x) <= 4.5f && abs(y + 0.5f - (player.y - 1f)) <= 4.5f

    fun startMining(x: Int, y: Int) {
        if (!inReach(x, y)) return
        val block = world.get(x, y)
        if (block == Block.AIR || block == Block.WATER || block == Block.LAVA || block.hardness < 0f) return
        if (miningTarget != x to y) {
            miningTarget = x to y
            miningProgress = 0f
        }
    }

    fun stopMining() {
        miningTarget = null
        miningProgress = 0f
    }

    /** Короткое касание: атаковать моба, съесть еду или поставить выбранный блок. */
    fun interact(x: Int, y: Int) {
        val mob = mobs.firstOrNull { floor(it.x).toInt() == x && y in floor(it.y - 1.8f).toInt()..floor(it.y - 0.1f).toInt() }
        if (mob != null) {
            hit(mob)
            return
        }
        val item = selected ?: return
        if (item.food > 0f) {
            eat(item)
            return
        }
        if (!inReach(x, y)) return
        if (item == Item.SHELTER) {
            buildShelter()
            return
        }
        val block = item.block ?: return
        val current = world.get(x, y)
        if (current != Block.AIR && current != Block.WATER && current != Block.LAVA) return
        if (block.solid && occupies(player, x, y)) return
        val supported = listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1).any { world.get(it.first, it.second).solid }
        if (!supported) return
        change(x, y, block, "player")
        take(item, 1)
        sounds += Sound.BLOCK
    }

    fun eat(item: Item) {
        if (item.food <= 0f || count(item) == 0 || (hunger >= 20f && hp >= 20f)) return
        hunger = min(20f, hunger + item.food)
        hp = min(20f, hp + 1f)
        take(item, 1)
        sounds += Sound.HEAL
    }

    fun attack() {
        val target = mobs.filter {
            val dx = (it.x - player.x) * player.facing
            dx in -0.6f..2.4f && abs(it.y - player.y) < 2f
        }.minByOrNull { abs(it.x - player.x) } ?: return
        hit(target)
    }

    private fun hit(mob: Mob) {
        if (attackCd > 0f || abs(mob.x - player.x) > 4f || abs(mob.y - player.y) > 3f) return
        attackCd = 0.4f
        val damage = max(3f, inventory.keys.maxOfOrNull { it.damage } ?: 0f)
        if (mirror) hits += mob.id to damage
        mob.hp -= damage
        mob.hurt = 0.2f
        mob.x += sign(mob.x - player.x) * 0.3f
        mob.vy = -6f
        sounds += Sound.HIT
        if (mob.hp <= 0f) {
            if (!mirror) mobs.remove(mob)
            if (mob.type == MobType.PIG) give(Item.MEAT, 2)
            if (mob.type == MobType.SLIME) give(Item.COAL, 1)
        }
    }

    fun remoteHit(id: Int, damage: Float) {
        val mob = mobs.firstOrNull { it.id == id } ?: return
        mob.hp -= damage.coerceIn(0f, 30f)
        mob.hurt = 0.2f
        if (mob.hp <= 0f) mobs.remove(mob)
    }

    /** Изменение блока, присланное другим игроком (без повторной рассылки). */
    fun remoteChange(x: Int, y: Int, block: Block) = world.set(x, y, block)

    fun remotePlayer(name: String, x: Float, y: Float, facing: Int) {
        val friend = companions.firstOrNull { it.remote && it.name == name }
            ?: Companion(name, x, y, remote = true).also { companions += it }
        friend.x = x
        friend.y = y
        friend.facing = facing
    }

    fun removePlayer(name: String) {
        companions.removeAll { it.name == name }
    }

    fun mobSnapshot(): List<List<Any>> =
        mobs.map { listOf(it.id, it.type.ordinal, it.x, it.y, it.facing, it.hp) }

    fun applyMobs(rows: List<Any?>) {
        val previous = mobs.associateBy { it.id }
        mobs.clear()
        rows.forEach { row ->
            val v = (row as? List<*>)?.map { (it as? Number)?.toFloat() ?: 0f } ?: return@forEach
            if (v.size < 6) return@forEach
            val id = v[0].toInt()
            val type = MobType.entries.getOrNull(v[1].toInt()) ?: return@forEach
            val old = previous[id]
            val mob = old ?: Mob(type, v[2], v[3], id)
            if (old != null && v[5] < old.hp) mob.hurt = 0.2f
            mob.x = v[2]
            mob.y = v[3]
            mob.facing = v[4].toInt()
            mob.hp = v[5]
            mobs += mob
        }
    }

    fun buildShelter() {
        if (count(Item.SHELTER) == 0 || !player.grounded) return
        val px = floor(player.x).toInt()
        val floorY = floor(player.y).toInt()
        for (dx in -3..3) for (dy in 1..5) {
            val x = px + dx
            val y = floorY - dy
            val wall = abs(dx) == 3 || dy == 5
            val door = abs(dx) == 3 && dy <= 2 && dx > 0
            val current = world.get(x, y)
            if (current.hardness < 0f) continue
            when {
                wall && !door -> change(x, y, Block.PLANKS, "player")
                !occupies(player, x, y) -> change(x, y, Block.AIR, "player")
            }
        }
        for (dx in -3..3) if (!world.get(px + dx, floorY).solid) change(px + dx, floorY, Block.PLANKS, "player")
        change(px - 2, floorY - 1, Block.TORCH, "player")
        take(Item.SHELTER, 1)
        sounds += Sound.BLOCK
    }

    fun change(x: Int, y: Int, block: Block, actor: String) {
        world.set(x, y, block)
        events += WorldEvent.BlockChanged(x, y, block, actor)
    }

    fun openToRoom(names: List<String>) {
        names.filter { name -> companions.none { it.name == name } }.take(3).forEachIndexed { index, name ->
            val x = (player.x + index * 1.5f - 2f).coerceIn(1f, world.width - 2f)
            companions += Companion(name, x, world.gen.surface(floor(x).toInt()).toFloat())
            events += WorldEvent.Message("$name присоединился к миру")
        }
    }

    private fun occupies(body: Body, x: Int, y: Int): Boolean =
        x + 1 > body.x - 0.3f && x < body.x + 0.3f && y + 1 > body.y - 1.8f && y < body.y

    private fun collides(x: Float, y: Float): Boolean {
        for (bx in floor(x - 0.3f).toInt()..floor(x + 0.3f).toInt()) {
            for (by in floor(y - 1.8f).toInt()..floor(y - 0.001f).toInt()) if (world.get(bx, by).solid) return true
        }
        return false
    }

    private fun physics(body: Body, direction: Int, speed: Float, wantJump: Boolean, dt: Float) {
        val swimming = world.get(floor(body.x).toInt(), floor(body.y - 0.6f).toInt()).let { it == Block.WATER || it == Block.LAVA }
        if (direction != 0) body.facing = direction
        val nextX = body.x + direction * speed * (if (swimming) 0.6f else 1f) * dt
        if (!collides(nextX, body.y)) body.x = nextX
        if (wantJump && (body.grounded || swimming)) body.vy = if (swimming) -4f else -9.2f
        body.vy = min(if (swimming) 3f else 18f, body.vy + (if (swimming) 9f else 26f) * dt)
        val nextY = body.y + body.vy * dt
        body.grounded = false
        if (!collides(body.x, nextY)) {
            body.y = nextY
        } else {
            if (body.vy > 0f) {
                body.y = floor(nextY)
                body.grounded = true
            }
            body.vy = 0f
        }
    }

    private fun hurtPlayer(amount: Float) {
        if (amount <= 0f) return
        hp -= amount
        sounds += Sound.HIT
    }

    fun update(dt: Float) {
        time += dt
        if (mirror && time >= DAY_LENGTH) time = DAY_LENGTH - 0.01f
        if (time >= DAY_LENGTH) {
            time -= DAY_LENGTH
            day++
        }
        if (isNight != wasNight) {
            wasNight = isNight
            events += if (isNight) WorldEvent.Nightfall else WorldEvent.Dawn
        }
        attackCd = max(0f, attackCd - dt)
        physics(player, moving, 4.3f, jumping, dt)
        mine(dt)
        survive(dt)
        if (mirror) {
            contactDamage(dt)
        } else {
            spawn(dt)
            updateMobs(dt)
        }
        updateCompanions(dt)
        if (hp <= 0f) respawn()
    }

    private fun mine(dt: Float) {
        val (x, y) = miningTarget ?: return
        val block = world.get(x, y)
        if (block == Block.AIR || !inReach(x, y)) {
            stopMining()
            return
        }
        val speed = 1f + pickTier * 1.1f
        miningProgress += dt * speed / max(0.1f, block.hardness)
        if (miningProgress >= 1f) {
            if (pickTier >= block.minTier) {
                dropOf(block, random.nextFloat())?.let { give(it, 1) }
            } else {
                events += WorldEvent.Message("Нужна кирка получше: ${block.title} не выпал")
            }
            change(x, y, Block.AIR, "player")
            sounds += Sound.BLOCK
            stopMining()
        }
    }

    private fun survive(dt: Float) {
        val peaceful = world.settings.difficulty == Difficulty.PEACEFUL
        hunger = max(0f, hunger - dt * if (peaceful) 0f else if (moving != 0) 0.06f else 0.03f)
        if (hunger > 14f || peaceful) hp = min(20f, hp + dt * if (peaceful) 1f else 0.25f)
        if (hunger <= 0f) {
            starveTimer += dt
            if (starveTimer >= 3f) {
                starveTimer = 0f
                hurtPlayer(1f)
            }
        }
        val body = world.get(floor(player.x).toInt(), floor(player.y - 0.5f).toInt())
        if (body == Block.LAVA) hp -= dt * 6f
    }

    private fun players(): List<Body> = listOf(player) + companions.filter { it.remote }

    private fun contactDamage(dt: Float) {
        mobs.forEach { mob ->
            mob.hurt = max(0f, mob.hurt - dt)
            mob.attackCd = max(0f, mob.attackCd - dt)
            if (mob.type.hostile && mob.attackCd <= 0f && abs(player.x - mob.x) < 1f && abs(player.y - mob.y) < 1.6f) {
                mob.attackCd = 1.2f
                hurtPlayer(mob.type.damage * world.settings.difficulty.damage)
            }
        }
    }

    private fun spawn(dt: Float) {
        spawnTimer -= dt
        if (spawnTimer > 0f) return
        spawnTimer = 4f
        val players = players()
        mobs.removeAll { mob -> players.all { abs(it.x - mob.x) > 40f } }
        val center = players.random(random)
        val x = floor(center.x + (if (random.nextBoolean()) 1 else -1) * random.nextInt(9, 18)).toInt()
        if (x !in 1 until world.width - 1) return
        val top = world.gen.surface(x)
        if (!isNight && mobs.count { it.type == MobType.PIG } < 3 && world.get(x, top - 1) == Block.AIR) {
            mobs += Mob(MobType.PIG, x + 0.5f, top.toFloat(), nextMobId++)
        }
        val spawnFactor = world.settings.difficulty.spawn
        if (spawnFactor <= 0f || mobs.count { it.type.hostile } >= (4 * spawnFactor).toInt()) return
        if (isNight && world.get(x, top - 1) == Block.AIR && world.get(x, top - 2) == Block.AIR && !lit(x, top - 1)) {
            mobs += Mob(MobType.ZOMBIE, x + 0.5f, top.toFloat(), nextMobId++)
        }
        for (y in (top + 6) until WORLD_HEIGHT - 2) {
            val free = world.get(x, y) == Block.AIR && world.get(x, y - 1) == Block.AIR && world.get(x, y + 1).solid
            if (free && !lit(x, y) && abs(y - center.y) < 14f) {
                mobs += Mob(MobType.SLIME, x + 0.5f, y + 1f, nextMobId++)
                break
            }
        }
    }

    private fun lit(x: Int, y: Int): Boolean {
        for (dx in -6..6) for (dy in -4..4) if (world.get(x + dx, y + dy) == Block.TORCH) return true
        return false
    }

    private fun updateMobs(dt: Float) {
        val iterator = mobs.iterator()
        while (iterator.hasNext()) {
            val mob = iterator.next()
            mob.hurt = max(0f, mob.hurt - dt)
            mob.attackCd = max(0f, mob.attackCd - dt)
            val target = players().minByOrNull { abs(it.x - mob.x) } ?: player
            val distance = target.x - mob.x
            val direction = if (mob.type.hostile && abs(distance) < 14f) {
                if (abs(distance) < 0.6f) 0 else sign(distance).toInt()
            } else {
                if (random.nextFloat() < dt * 0.5f) mob.wander = random.nextInt(-1, 2)
                mob.wander
            }
            val blocked = direction != 0 && collides(mob.x + direction * 0.4f, mob.y)
            physics(mob, direction, mob.type.speed, blocked, dt)
            // гости получают урон на своей стороне
            if (mob.type.hostile && mob.attackCd <= 0f && abs(player.x - mob.x) < 1f && abs(player.y - mob.y) < 1.6f) {
                mob.attackCd = 1.2f
                hurtPlayer(mob.type.damage * world.settings.difficulty.damage)
            }
            if (mob.type == MobType.ZOMBIE && !isNight) mob.hp -= dt * 8f
            if (mob.hp <= 0f || mob.y > WORLD_HEIGHT) iterator.remove()
        }
    }

    private fun updateCompanions(dt: Float) {
        companions.filter { !it.remote }.forEach { friend ->
            val distance = player.x - friend.x
            val direction = if (abs(distance) > 3f) sign(distance).toInt() else 0
            val blocked = direction != 0 && collides(friend.x + direction * 0.4f, friend.y)
            physics(friend, direction, 3.6f, blocked, dt)
            if (abs(distance) > 25f) {
                friend.x = player.x
                friend.y = player.y
            }
            friend.actionCd -= dt
            if (friend.actionCd > 0f) return@forEach
            friend.actionCd = 3f + random.nextFloat() * 3f
            val enemy = mobs.firstOrNull { it.type.hostile && abs(it.x - friend.x) < 3f && abs(it.y - friend.y) < 2f }
            if (enemy != null) {
                enemy.hp -= 6f
                enemy.hurt = 0.2f
                return@forEach
            }
            val x = floor(friend.x).toInt() + friend.facing
            for (y in floor(friend.y).toInt() - 2..floor(friend.y).toInt() - 1) {
                val block = world.get(x, y)
                if (block == Block.LOG || block == Block.LEAVES || block == Block.COAL_ORE || block == Block.STONE) {
                    dropOf(block, random.nextFloat())?.let {
                        give(it, 1)
                        events += WorldEvent.Message("${friend.name} добыл для команды: ${it.title}")
                    }
                    change(x, y, Block.AIR, friend.name)
                    break
                }
            }
        }
    }

    private fun respawn() {
        events += WorldEvent.Death
        val x = world.gen.spawnX()
        var y = 1
        while (y < WORLD_HEIGHT - 1 && !world.get(x, y).solid) y++
        player.x = x + 0.5f
        player.y = y.toFloat()
        player.vy = 0f
        hp = 20f
        hunger = 20f
        if (!mirror) mobs.clear()
        stopMining()
    }
}
