package com.cloudfun.app.data

enum class Block(
    val title: String,
    val color: Long,
    val accent: Long,
    val hardness: Float,
    val solid: Boolean = true,
    val minTier: Int = 0
) {
    AIR("Воздух", 0x00000000, 0x00000000, 0f, solid = false),
    GRASS("Трава", 0xFF8B5A2B, 0xFF4CAF50, 0.7f),
    DIRT("Земля", 0xFF8B5A2B, 0xFF6E4520, 0.6f),
    STONE("Камень", 0xFF7D8385, 0xFF686E70, 2.4f),
    COBBLE("Булыжник", 0xFF6F7577, 0xFF4E5355, 2.6f),
    PLANKS("Доски", 0xFFB8894E, 0xFF8F6736, 1.2f),
    LOG("Бревно", 0xFF6B4A2A, 0xFF4A321B, 1.4f),
    LEAVES("Листва", 0xFF2E7D32, 0xFF1B5E20, 0.3f),
    SAND("Песок", 0xFFE3D28F, 0xFFCBB873, 0.5f),
    GLASS("Стекло", 0x8CB8E6F0, 0xFFE8FBFF, 0.3f),
    BRICK("Кирпич", 0xFFA64B3C, 0xFFD9C2B0, 2.5f),
    SNOW("Снег", 0xFFEDF4F7, 0xFFC9D8DE, 0.4f),
    OBSIDIAN("Обсидиан", 0xFF231A33, 0xFF4B2E75, 6f, minTier = 2),
    PORTAL("Портал", 0xFF8A3DFF, 0xFFC79BFF, 1f),
    TNT("TNT", 0xFFD83A34, 0xFFF2F2F2, 0.2f),
    TORCH("Факел", 0xFF8F6736, 0xFFFFC83D, 0.1f, solid = false),
    WORKBENCH("Верстак", 0xFFA8743C, 0xFF5D3A1A, 1.3f),
    COAL_ORE("Уголь", 0xFF7D8385, 0xFF1E1E1E, 3f, minTier = 1),
    IRON_ORE("Железо", 0xFF7D8385, 0xFFD8A581, 3.6f, minTier = 2),
    GOLD_ORE("Золото", 0xFF7D8385, 0xFFFFC83D, 3.6f, minTier = 2),
    DIAMOND_ORE("Алмаз", 0xFF7D8385, 0xFF29D3FF, 4.2f, minTier = 2),
    WATER("Вода", 0xB02E7DD1, 0xFF6BB7FF, 0f, solid = false),
    LAVA("Лава", 0xFFFF6D00, 0xFFFFC83D, 0f, solid = false),
    BEDROCK("Бедрок", 0xFF303435, 0xFF151718, -1f)
}

val BUILD_PALETTE = listOf(
    Block.GRASS, Block.DIRT, Block.STONE, Block.COBBLE, Block.PLANKS, Block.LOG, Block.LEAVES,
    Block.SAND, Block.GLASS, Block.BRICK, Block.SNOW, Block.OBSIDIAN, Block.PORTAL, Block.TNT,
    Block.TORCH, Block.WATER, Block.LAVA
)
