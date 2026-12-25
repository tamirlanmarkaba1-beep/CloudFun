package com.cloudfun.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudfun.app.data.Block
import com.cloudfun.app.modes.survival.Item

private val PIXELS = mapOf(
    'k' to Color(0xFF1A1F1E), 'w' to Color(0xFFF2F2F2), 'g' to Color(0xFF9AA3A6), 'b' to Color(0xFF8F6736),
    'd' to Color(0xFF29D3FF), 'e' to Color(0xFF00E5A3), 'r' to Color(0xFFFF4D5A), 'y' to Color(0xFFFFC83D),
    'o' to Color(0xFFFF6D00), 'p' to Color(0xFFB45CFF), 'n' to Color(0xFFE08A8A)
)

enum class PixelArt(val rows: List<String>) {
    SWORD(listOf("......dd", ".....ddd", "....ddd.", "k..ddd..", ".kddd...", "..kd....", ".bbk....", "bb..k...")),
    SHIELD(listOf("gggggggg", "gbbyybbg", "gbbyybbg", "gyyyyyyg", "gbbyybbg", ".gbyybg.", "..gbbg..", "...gg...")),
    BOW(listOf("bbbb...w", "..bbb.w.", "....bw..", "....wb..", "...w..b.", "..w...bb", ".w.....b", "w......b")),
    POTION(listOf("...bb...", "...gg...", "...gg...", "..grrg..", ".grrrrg.", ".grwrrg.", ".grrrrg.", "..gggg..")),
    APPLE(listOf("....b...", "...be...", ".yy.yy..", "yyyyyyy.", "ywyyyyy.", "yyyyyyy.", ".yyyyy..", "..y.y...")),
    DIAMOND(listOf("........", "..dddd..", ".dwwddd.", "dwddddde", ".ddddde.", "..ddde..", "...de...", "........")),
    PICKAXE(listOf("..dddd..", ".d...bd.", "d...b.d.", "...b..d.", "..b.....", ".b......", "b.......", "........")),
    LAVA_BUCKET(listOf("..gggg..", ".g....g.", "gooyoyog", "gyoooyog", "gggggggg", ".gggggg.", ".gggggg.", "..gggg..")),
    FACE(listOf("bbbbbbbb", "bbbbbbbb", "bnnnnnnb", "nnnnnnnn", "nwknnkwn", "nnnbbnnn", "nnbbbbnn", "nnbnnbnn")),
    STICK(listOf("......bb", ".....bbb", "....bbb.", "...bbb..", "..bbb...", ".bbb....", "bbb.....", "bb......")),
    INGOT(listOf("........", "........", "...wwwww", "..wwwwwg", ".wwwwwgg", "ggggggg.", "gggggg..", "........")),
    LUMP(listOf("........", "..kkk...", ".kkgkk..", ".kgkkkk.", "kkkkgkk.", ".kkkkk..", "..kkk...", "........")),
    NUGGET(listOf("........", "..yyy...", ".ywyyy..", ".yyyyyy.", "yyywyy..", ".yyyy...", "........", "........")),
    MEAT(listOf("........", "..rrr...", ".rnnrr..", ".rnrrr..", "..rrrrw.", "...rr.ww", "......w.", "........")),
    HOUSE(listOf("...bb...", "..bbbb..", ".bbbbbb.", "bbbbbbbb", ".gggggg.", ".gddgbg.", ".gddgbg.", ".ggggbg.")),
    LEFT(listOf("....w...", "...ww...", "..wwwwww", ".wwwwwww", ".wwwwwww", "..wwwwww", "...ww...", "....w...")),
    RIGHT(listOf("...w....", "...ww...", "wwwwww..", "wwwwwww.", "wwwwwww.", "wwwwww..", "...ww...", "...w....")),
    UP(listOf("...ww...", "..wwww..", ".wwwwww.", "wwwwwwww", "..wwww..", "..wwww..", "..wwww..", "........")),
    DOWN(listOf("........", "..wwww..", "..wwww..", "..wwww..", "wwwwwwww", ".wwwwww.", "..wwww..", "...ww...")),
    STAR(listOf("...yy...", "...yy...", "yyyyyyyy", ".yyyyyy.", "..yyyy..", "..yyyy..", ".yy..yy.", ".y....y.")),
    STAR_EMPTY(listOf("...gg...", "...gg...", "ggg..ggg", ".g....g.", "..g..g..", "..g..g..", ".g.gg.g.", ".gg..gg.")),
    SPEAKER(listOf("....w...", "...ww.w.", "wwwww..w", "wwwww..w", "wwwww..w", "wwwww..w", "...ww.w.", "....w...")),
    MUTE(listOf("....w...", "...ww...", "wwwwwr.r", "wwwww.r.", "wwwww.r.", "wwwwwr.r", "...ww...", "....w...")),
    CLOCK(listOf("..yyyy..", ".y....y.", "y..w...y", "y..w...y", "y..www.y", "y......y", ".y....y.", "..yyyy..")),
    PEOPLE(listOf(".ww..dd.", ".ww..dd.", "........", "wwww.ddd", "wwwwdddd", "wwwwdddd", "wwwwdddd", "........")),
    FIRE(listOf("...r....", "..rr....", "..rrr.r.", ".rrorrr.", "rrooorrr", "rooyyoor", "rroyyorr", ".rrrrrr.")),
    SKULL(listOf("..wwww..", ".wwwwww.", "wwwwwwww", "wkkwwkkw", "wkkwwkkw", "wwwkkwww", ".wwwwww.", ".w.ww.w."))
}

fun DrawScope.drawPixelArt(art: PixelArt, topLeft: Offset, side: Float) {
    val pixel = side / 8f
    art.rows.forEachIndexed { row, line ->
        line.forEachIndexed { column, code ->
            PIXELS[code]?.let {
                drawRect(it, topLeft + Offset(column * pixel, row * pixel), Size(pixel + 0.6f, pixel + 0.6f))
            }
        }
    }
}

fun DrawScope.drawBlock(block: Block, topLeft: Offset, side: Float, seed: Int = 0) {
    if (block == Block.AIR) return
    val p = side / 8f
    val main = Color(block.color)
    val accent = Color(block.accent)
    fun px(x: Int, y: Int, w: Int, h: Int, color: Color) =
        drawRect(color, topLeft + Offset(x * p, y * p), Size(w * p + 0.6f, h * p + 0.6f))

    fun speckle(color: Color, count: Int) {
        var value = block.ordinal * 31 + seed * 17 + 7
        repeat(count) {
            value = (value * 73 + 41) % 4099
            px(value % 7, (value / 7) % 7, 2, 1, color)
        }
    }
    if (block == Block.TORCH) {
        px(3, 3, 2, 5, main)
        px(3, 1, 2, 2, accent)
        px(3, 0, 2, 1, Color(0xFFFF6D00))
        return
    }
    px(0, 0, 8, 8, main)
    when (block) {
        Block.GRASS -> {
            speckle(Color(0xFF6E4520), 6)
            px(0, 0, 8, 2, accent)
            px(1, 2, 1, 1, accent)
            px(5, 2, 2, 1, accent)
        }
        Block.PLANKS -> {
            for (row in 0..3) px(0, row * 2 + 1, 8, 1, accent.copy(alpha = 0.7f))
            px(3, 0, 1, 2, accent)
            px(6, 4, 1, 2, accent)
        }
        Block.LOG -> for (column in listOf(1, 4, 6)) px(column, 0, 1, 8, accent)
        Block.COBBLE, Block.BRICK -> {
            for (row in listOf(2, 5)) px(0, row, 8, 1, accent)
            px(3, 0, 1, 2, accent)
            px(6, 3, 1, 2, accent)
            px(2, 6, 1, 2, accent)
        }
        Block.GLASS -> {
            px(0, 0, 8, 1, accent)
            px(0, 7, 8, 1, accent)
            px(0, 0, 1, 8, accent)
            px(7, 0, 1, 8, accent)
            px(2, 2, 1, 2, accent)
            px(3, 2, 1, 1, accent)
        }
        Block.TNT -> {
            px(0, 3, 8, 2, accent)
            px(1, 3, 1, 2, Color.Black)
            px(3, 3, 2, 1, Color.Black)
            px(6, 3, 1, 2, Color.Black)
        }
        Block.WORKBENCH -> {
            px(0, 0, 8, 2, accent)
            px(3, 2, 1, 6, accent)
            px(0, 4, 8, 1, accent)
        }
        Block.COAL_ORE, Block.IRON_ORE, Block.GOLD_ORE, Block.DIAMOND_ORE -> speckle(accent, 6)
        Block.WATER -> px(1, 2, 3, 1, accent.copy(alpha = 0.6f))
        else -> speckle(accent, 8)
    }
}

@Composable
fun PixelIcon(art: PixelArt, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) { drawPixelArt(art, Offset.Zero, this.size.minDimension) }
}

@Composable
fun BlockIcon(block: Block, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) { drawBlock(block, Offset.Zero, this.size.minDimension) }
}

@Composable
fun ItemIcon(item: Item, size: Dp = 24.dp) {
    val block = item.block
    if (block != null) {
        BlockIcon(block, size = size)
        return
    }
    val art = when (item) {
        Item.STICK -> PixelArt.STICK
        Item.COAL -> PixelArt.LUMP
        Item.IRON -> PixelArt.INGOT
        Item.GOLD -> PixelArt.NUGGET
        Item.DIAMOND -> PixelArt.DIAMOND
        Item.APPLE -> PixelArt.APPLE
        Item.MEAT -> PixelArt.MEAT
        Item.WOOD_PICK, Item.STONE_PICK, Item.IRON_PICK -> PixelArt.PICKAXE
        Item.SHELTER -> PixelArt.HOUSE
        else -> PixelArt.SWORD
    }
    PixelIcon(art, size = size)
}
