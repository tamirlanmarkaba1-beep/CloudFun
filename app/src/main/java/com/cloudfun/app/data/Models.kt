package com.cloudfun.app.data

enum class GameMode(val title: String, val description: String) {
    DUEL("Дуэль", "1v1 или 2v2 со стартовым китом"),
    BUILD("Битва построек", "Креатив, полёт и голосование"),
    SURVIVAL("Выживание", "Генерируемый мир, крафт и мобы")
}

enum class Kit(
    val title: String,
    val contents: String,
    val hp: Float,
    val speed: Float,
    val melee: Float,
    val meleeCooldown: Float,
    val armor: Float
) {
    SWORDSMAN("Мечник", "Алмазный меч, щит, 2 золотых яблока", 100f, 1.0f, 15f, 0.55f, 0.10f),
    ARCHER("Лучник", "Лук, колчан, быстрые ботинки", 90f, 1.3f, 7f, 0.5f, 0f),
    TANK("Танк", "Топор, броня, зелье регенерации", 120f, 0.8f, 19f, 0.9f, 0.30f),
    BOMBER("Подрывник", "TNT, зажигалка, блок укрытия", 95f, 1.05f, 9f, 0.6f, 0.05f)
}

enum class Difficulty(val title: String, val damage: Float, val spawn: Float) {
    PEACEFUL("Мирная", 0f, 0f),
    NORMAL("Нормальная", 1f, 1f),
    HARD("Сложная", 1.6f, 1.8f)
}

enum class WorldSize(val title: String, val width: Int) {
    SMALL("Малый", 128),
    MEDIUM("Средний", 256),
    LARGE("Большой", 512)
}

enum class Biome(val title: String) {
    FOREST("Лес"), PLAINS("Равнины"), MOUNTAINS("Горы")
}

data class WorldSettings(
    val name: String = "Мой мир",
    val seed: Long = 1L,
    val size: WorldSize = WorldSize.MEDIUM,
    val biomes: Set<Biome> = Biome.entries.toSet(),
    val caves: Boolean = true,
    val difficulty: Difficulty = Difficulty.NORMAL
)

data class RoomConfig(
    val mode: GameMode = GameMode.DUEL,
    val kit: Kit = Kit.SWORDSMAN,
    val teamSize: Int = 1,
    val theme: String = "Башня",
    val buildSeconds: Int = 180,
    val world: WorldSettings = WorldSettings(),
    val worldId: String? = null,
    val limit: Int = 4
)

enum class NetType(val title: String, val hint: String) {
    OFFLINE("С ботами", "Без интернета, соперники — боты"),
    LAN("По Wi-Fi", "Твой телефон — сервер; друзья в той же сети"),
    ONLINE("Онлайн", "Через Firebase из любой точки")
}

data class Room(
    val code: String,
    val title: String,
    val config: RoomConfig,
    val members: List<String>,
    val net: NetType = NetType.OFFLINE,
    val host: Boolean = true
)

data class ChatMessage(val id: Long, val author: String, val text: String, val system: Boolean = false)

enum class ShopKind { FRAME, NICK_COLOR }

data class Cosmetic(val id: String, val title: String, val kind: ShopKind, val price: Int, val color: Long)

val SHOP = listOf(
    Cosmetic("frame_gold", "Золотая рамка", ShopKind.FRAME, 120, 0xFFFFC83D),
    Cosmetic("frame_diamond", "Алмазная рамка", ShopKind.FRAME, 250, 0xFF29D3FF),
    Cosmetic("frame_redstone", "Редстоуновая рамка", ShopKind.FRAME, 180, 0xFFFF4D5A),
    Cosmetic("nick_emerald", "Изумрудный ник", ShopKind.NICK_COLOR, 80, 0xFF00E5A3),
    Cosmetic("nick_diamond", "Алмазный ник", ShopKind.NICK_COLOR, 120, 0xFF29D3FF),
    Cosmetic("nick_gold", "Золотой ник", ShopKind.NICK_COLOR, 200, 0xFFFFC83D)
)

val AVATAR_COLORS = listOf(
    0xFF17201E, 0xFFE0AC7E, 0xFF5B3A1E, 0xFF00E5A3, 0xFF29D3FF,
    0xFFFF4D5A, 0xFFFFC83D, 0xFFFFFFFF, 0xFF4E5355, 0xFF8A3DFF
)

val DEFAULT_AVATAR: List<Int> =
    ("22222222" + "22222222" + "21111112" + "11111111" + "17411471" + "11122111" + "11222211" + "11211211")
        .map { it.digitToInt() }

data class Profile(
    val nick: String = "Steve",
    val status: String = "Копаю изумруды",
    val avatar: List<Int> = DEFAULT_AVATAR,
    val elo: Int = 1000,
    val duelWins: Int = 0,
    val duelLosses: Int = 0,
    val buildWins: Int = 0,
    val emeralds: Int = 100,
    val xp: Int = 0,
    val owned: Set<String> = emptySet(),
    val frame: String? = null,
    val nickColor: String? = null,
    val sound: Boolean = true
) {
    val level: Int get() = 1 + xp / 200

    fun buy(item: Cosmetic): Profile =
        if (item.id in owned || emeralds < item.price) this
        else copy(emeralds = emeralds - item.price, owned = owned + item.id)

    fun toggleEquip(item: Cosmetic): Profile {
        if (item.id !in owned) return this
        return when (item.kind) {
            ShopKind.FRAME -> copy(frame = if (frame == item.id) null else item.id)
            ShopKind.NICK_COLOR -> copy(nickColor = if (nickColor == item.id) null else item.id)
        }
    }
}
