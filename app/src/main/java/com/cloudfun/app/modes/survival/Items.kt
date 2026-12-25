package com.cloudfun.app.modes.survival

import com.cloudfun.app.data.Block

enum class Item(val title: String, val block: Block? = null, val food: Float = 0f, val tier: Int = 0, val damage: Float = 0f) {
    DIRT("Земля", Block.DIRT),
    COBBLE("Булыжник", Block.COBBLE),
    SAND("Песок", Block.SAND),
    SNOW("Снег", Block.SNOW),
    LOG("Бревно", Block.LOG),
    PLANKS("Доски", Block.PLANKS),
    TORCH("Факел", Block.TORCH),
    WORKBENCH("Верстак", Block.WORKBENCH),
    OBSIDIAN("Обсидиан", Block.OBSIDIAN),
    STICK("Палка"),
    COAL("Уголь"),
    IRON("Железо"),
    GOLD("Золото"),
    DIAMOND("Алмаз"),
    APPLE("Яблоко", food = 4f),
    MEAT("Мясо", food = 7f),
    WOOD_PICK("Дерев. кирка", tier = 1),
    STONE_PICK("Камен. кирка", tier = 2),
    IRON_PICK("Желез. кирка", tier = 3),
    WOOD_SWORD("Дерев. меч", damage = 7f),
    STONE_SWORD("Камен. меч", damage = 10f),
    DIAMOND_SWORD("Алмазный меч", damage = 18f),
    SHELTER("Укрытие")
}

data class Recipe(val result: Item, val count: Int, val cost: Map<Item, Int>, val bench: Boolean = false)

val RECIPES = listOf(
    Recipe(Item.PLANKS, 4, mapOf(Item.LOG to 1)),
    Recipe(Item.STICK, 4, mapOf(Item.PLANKS to 2)),
    Recipe(Item.WORKBENCH, 1, mapOf(Item.PLANKS to 4)),
    Recipe(Item.TORCH, 4, mapOf(Item.STICK to 1, Item.COAL to 1)),
    Recipe(Item.WOOD_PICK, 1, mapOf(Item.PLANKS to 3, Item.STICK to 2), bench = true),
    Recipe(Item.WOOD_SWORD, 1, mapOf(Item.PLANKS to 2, Item.STICK to 1), bench = true),
    Recipe(Item.STONE_PICK, 1, mapOf(Item.COBBLE to 3, Item.STICK to 2), bench = true),
    Recipe(Item.STONE_SWORD, 1, mapOf(Item.COBBLE to 2, Item.STICK to 1), bench = true),
    Recipe(Item.IRON_PICK, 1, mapOf(Item.IRON to 3, Item.STICK to 2), bench = true),
    Recipe(Item.DIAMOND_SWORD, 1, mapOf(Item.DIAMOND to 2, Item.STICK to 1), bench = true),
    Recipe(Item.SHELTER, 1, mapOf(Item.PLANKS to 16), bench = true)
)

fun dropOf(block: Block, roll: Float): Item? = when (block) {
    Block.GRASS, Block.DIRT -> Item.DIRT
    Block.STONE, Block.COBBLE, Block.BRICK -> Item.COBBLE
    Block.SAND -> Item.SAND
    Block.SNOW -> Item.SNOW
    Block.LOG -> Item.LOG
    Block.PLANKS -> Item.PLANKS
    Block.TORCH -> Item.TORCH
    Block.WORKBENCH -> Item.WORKBENCH
    Block.OBSIDIAN -> Item.OBSIDIAN
    Block.COAL_ORE -> Item.COAL
    Block.IRON_ORE -> Item.IRON
    Block.GOLD_ORE -> Item.GOLD
    Block.DIAMOND_ORE -> Item.DIAMOND
    Block.LEAVES -> if (roll < 0.18f) Item.APPLE else null
    else -> null
}
