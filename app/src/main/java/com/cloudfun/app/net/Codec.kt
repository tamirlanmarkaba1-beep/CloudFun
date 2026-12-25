package com.cloudfun.app.net

import com.cloudfun.app.data.*

fun worldToMsg(w: WorldSettings): Msg = mapOf(
    "name" to w.name, "seed" to w.seed.toString(), "size" to w.size.name,
    "biomes" to w.biomes.map { it.name }, "caves" to w.caves, "difficulty" to w.difficulty.name
)

private inline fun <reified T : Enum<T>> pick(name: String, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: fallback

fun worldFromMsg(m: Msg): WorldSettings {
    val d = WorldSettings()
    return WorldSettings(
        name = m.str("name").take(24).ifEmpty { d.name },
        seed = m.str("seed").toLongOrNull() ?: d.seed,
        size = pick(m.str("size"), d.size),
        biomes = m.list("biomes").mapNotNull { name -> Biome.entries.firstOrNull { it.name == name } }
            .toSet().ifEmpty { d.biomes },
        caves = m.bool("caves"),
        difficulty = pick(m.str("difficulty"), d.difficulty)
    )
}

fun roomToMsg(title: String, c: RoomConfig): Msg = mapOf(
    "title" to title, "mode" to c.mode.name, "kit" to c.kit.name, "team" to c.teamSize,
    "theme" to c.theme, "seconds" to c.buildSeconds, "limit" to c.limit, "world" to worldToMsg(c.world)
)

fun configFromMsg(m: Msg): RoomConfig = RoomConfig(
    mode = pick(m.str("mode"), GameMode.DUEL),
    kit = pick(m.str("kit"), Kit.SWORDSMAN),
    teamSize = m.int("team", 1).coerceIn(1, 2),
    theme = m.str("theme").take(24).ifEmpty { "Башня" },
    buildSeconds = m.int("seconds", 180).coerceIn(30, 900),
    world = worldFromMsg(m.map("world")),
    limit = m.int("limit", 4).coerceIn(2, 8)
)

fun profileToMsg(p: Profile, updated: Long): Msg = mapOf(
    "nick" to p.nick, "status" to p.status, "avatar" to p.avatar, "elo" to p.elo,
    "duelWins" to p.duelWins, "duelLosses" to p.duelLosses, "buildWins" to p.buildWins,
    "emeralds" to p.emeralds, "xp" to p.xp, "owned" to p.owned.toList(),
    "frame" to (p.frame ?: ""), "nickColor" to (p.nickColor ?: ""), "updated" to updated
)

/** Звук — настройка устройства, поэтому берётся из локального профиля. */
fun profileFromMsg(m: Msg, local: Profile): Profile {
    val avatar = m.list("avatar").mapNotNull { (it as? Number)?.toInt() }
    return Profile(
        nick = m.str("nick").take(16).ifEmpty { local.nick },
        status = m.str("status").take(40),
        avatar = if (avatar.size == 64) avatar else local.avatar,
        elo = m.int("elo", 1000),
        duelWins = m.int("duelWins"),
        duelLosses = m.int("duelLosses"),
        buildWins = m.int("buildWins"),
        emeralds = m.int("emeralds"),
        xp = m.int("xp"),
        owned = m.list("owned").filterIsInstance<String>().toSet(),
        frame = m.str("frame").ifEmpty { null },
        nickColor = m.str("nickColor").ifEmpty { null },
        sound = local.sound
    )
}
