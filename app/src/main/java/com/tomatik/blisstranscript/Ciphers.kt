package com.tomatik.blisstranscript

import java.util.Base64

data class Params(
    val lang: String = "ru",
    val shift: Int = 3,
    val key: String = "bliss",
    val rails: Int = 3
)

class Cipher(
    val id: String,
    val name: String,
    val info: String,
    val encode: (String, Params) -> String,
    val decode: (String, Params) -> String
)

object Ciphers {
    private const val EN = "abcdefghijklmnopqrstuvwxyz"
    private const val RU = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"
    private const val KZ = "аәбвгғдеёжзийкқлмнңоөпрстуұүфхһцчшщъыіьэюя"
    private const val UK = "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя"

    val languages = listOf("ru" to "Русский", "en" to "English", "kz" to "Қазақша", "uk" to "Українська")

    fun alphabet(lang: String) = when (lang) { "en" -> EN; "kz" -> KZ; "uk" -> UK; else -> RU }
    private fun cyr(p: Params) = if (p.lang == "en") RU else alphabet(p.lang)

    /** Применяет преобразование к индексу буквы, сохраняя регистр; остальное не трогает. */
    private fun letters(s: String, p: Params, f: (idx: Int, size: Int, n: Int) -> Int): String {
        var n = 0
        return buildString {
            for (c in s) {
                val low = c.lowercaseChar()
                val a = if (low in EN) EN else cyr(p)
                val i = a.indexOf(low)
                if (i < 0) { append(c); continue }
                val r = a[Math.floorMod(f(i, a.length, n++), a.length)]
                append(if (c.isUpperCase()) r.uppercaseChar() else r)
            }
        }
    }

    private fun keyShifts(p: Params): IntArray {
        val k = p.key.lowercase().mapNotNull { c ->
            listOf(EN, cyr(p)).firstNotNullOfOrNull { a -> a.indexOf(c).takeIf { it >= 0 } }
                ?: c.digitToIntOrNull()
        }
        return if (k.isEmpty()) intArrayOf(1) else k.toIntArray()
    }

    // ---------- байтовые коды ----------
    private fun bytesTo(s: String, radix: Int, width: Int) =
        s.toByteArray().joinToString(" ") { (it.toInt() and 255).toString(radix).padStart(width, '0') }

    private fun bytesFrom(s: String, radix: Int): String {
        val parts = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return parts.map { val v = it.toInt(radix); require(v in 0..255); v.toByte() }.toByteArray().decodeToString()
    }

    private const val B32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private fun b32enc(s: String): String {
        val bits = s.toByteArray().joinToString("") { (it.toInt() and 255).toString(2).padStart(8, '0') }
        val out = bits.chunked(5).joinToString("") { B32[it.padEnd(5, '0').toInt(2)].toString() }
        return out + "=".repeat((8 - out.length % 8) % 8)
    }
    private fun b32dec(s: String): String {
        val bits = s.trim().trimEnd('=').uppercase().map {
            val i = B32.indexOf(it); require(i >= 0); i.toString(2).padStart(5, '0')
        }.joinToString("")
        return bits.chunked(8).filter { it.length == 8 }.map { it.toInt(2).toByte() }.toByteArray().decodeToString()
    }

    private const val B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private fun b58enc(s: String): String {
        val b = s.toByteArray()
        if (b.isEmpty()) return ""
        var n = java.math.BigInteger(1, b)
        val base = 58.toBigInteger()
        val out = StringBuilder()
        while (n.signum() > 0) { out.append(B58[n.mod(base).toInt()]); n = n.divide(base) }
        for (x in b) if (x.toInt() == 0) out.append('1') else break
        return out.reverse().toString()
    }
    private fun b58dec(s: String): String {
        val t = s.trim()
        var n = java.math.BigInteger.ZERO
        for (c in t) { val i = B58.indexOf(c); require(i >= 0); n = n * 58.toBigInteger() + i.toBigInteger() }
        var b = if (n.signum() == 0) ByteArray(0) else n.toByteArray()
        if (b.size > 1 && b[0].toInt() == 0) b = b.copyOfRange(1, b.size)
        return (ByteArray(t.takeWhile { it == '1' }.length) + b).decodeToString()
    }

    private fun a85enc(s: String): String {
        val b = s.toByteArray()
        val out = StringBuilder()
        for (chunk in b.toList().chunked(4)) {
            var v = 0L
            for (i in 0 until 4) v = v * 256 + (chunk.getOrElse(i) { 0 }.toInt() and 255)
            val d = CharArray(5)
            for (i in 4 downTo 0) { d[i] = ('!' + (v % 85).toInt()); v /= 85 }
            out.append(d, 0, chunk.size + 1)
        }
        return out.toString()
    }
    private fun a85dec(s: String): String {
        val out = java.io.ByteArrayOutputStream()
        for (chunk in s.filterNot { it.isWhitespace() }.toList().chunked(5)) {
            var v = 0L
            for (i in 0 until 5) { val c = chunk.getOrElse(i) { 'u' }; require(c in '!'..'u'); v = v * 85 + (c - '!') }
            for (i in 0 until chunk.size - 1) out.write((v shr (24 - 8 * i)).toInt() and 255)
        }
        return out.toByteArray().decodeToString()
    }

    // ---------- Морзе ----------
    private val morseEn = (EN.toList() zip (".- -... -.-. -.. . ..-. --. .... .. .--- -.- .-.. -- -. --- .--. " +
        "--.- .-. ... - ..- ...- .-- -..- -.-- --..").split(" ")).toMap()
    private val morseRu = ("абвгдежзийклмнопрстуфхцчшщъыьэюя".toList() zip
        (".- -... .-- --. -.. . ...- --.. .. .--- -.- .-.. -- -. --- .--. .-. ... - ..- ..-. .... -.-. ---. " +
        "---- --.- --.-- -.-- -..- ..-.. ..-- .-.-").split(" ")).toMap() + ('ё' to ".")
    private val morseKz = mapOf('ә' to ".-.-.", 'ғ' to "--.-.", 'қ' to "-.-..", 'ң' to "-..-.-", 'ө' to "---.-",
        'ұ' to "..---.", 'ү' to "..-.-", 'һ' to "....-.", 'і' to "..-..-", 'є' to "..--..", 'ї' to ".---.", 'ґ' to "--..-")
    private val morseSym = ("0123456789".toList() zip
        "----- .---- ..--- ...-- ....- ..... -.... --... ---.. ----.".split(" ")).toMap() +
        mapOf('.' to "......", ',' to ".-.-.-", '?' to "..--..-", '!' to "--..--", '-' to "-....-", ':' to "---...")

    private fun morseEnc(s: String) = s.lowercase().trim().split(Regex("\\s+")).joinToString(" / ") { w ->
        w.map { morseEn[it] ?: morseRu[it] ?: morseKz[it] ?: morseSym[it] ?: it.toString() }.joinToString(" ")
    }
    private fun morseDec(s: String, p: Params): String {
        val main = if (p.lang == "en") morseEn else morseRu + (if (p.lang == "ru") emptyMap() else morseKz)
        val back = HashMap<String, Char>()
        for ((c, m) in main) if (c != 'ё') back.putIfAbsent(m, c)
        for ((c, m) in morseSym) back.putIfAbsent(m, c)
        return s.trim().split("/").joinToString(" ") { w ->
            w.trim().split(Regex("\\s+")).joinToString("") { t ->
                back[t]?.toString() ?: run { require(t.none { it == '.' || it == '-' } || t.length == 1); t }
            }
        }
    }

    // ---------- Брайль ----------
    private fun dots(vararg d: String) = d.map { x -> (0x2800 + x.sumOf { 1 shl (it - '1') }).toChar() }
    private val brEn = EN.toList() zip dots("1","12","14","145","15","124","1245","125","24","245","13","123","134",
        "1345","135","1234","12345","1235","234","2345","136","1236","2456","1346","13456","1356")
    private val brRu = RU.toList() zip dots("1","12","2456","1245","145","15","16","245","1356","24","12346","13",
        "123","134","1345","135","1234","1235","234","2345","136","124","125","14","12345","156","1346","12356",
        "2346","23456","246","1256","1246")

    private fun brEnc(s: String): String {
        val m = (brEn + brRu).toMap()
        return s.map { c -> if (c == ' ') '\u2800' else m[c.lowercaseChar()] ?: c }.joinToString("")
    }
    private fun brDec(s: String, p: Params): String {
        val back = (if (p.lang == "en") brEn else brRu).associate { it.second to it.first }
        return s.map { c -> if (c == '\u2800') ' ' else back[c] ?: c }.joinToString("")
    }

    // ---------- транспозиции ----------
    private fun cps(s: String) = s.codePoints().toArray().map { String(Character.toChars(it)) }

    private fun permute(s: String, order: List<Int>, enc: Boolean): String {
        val c = cps(s)
        if (enc) return order.joinToString("") { c[it] }
        val out = Array(c.size) { "" }
        order.forEachIndexed { i, pos -> out[pos] = c[i] }
        return out.joinToString("")
    }
    private fun railOrder(n: Int, rails: Int): List<Int> {
        val r = rails.coerceAtLeast(2)
        val cycle = 2 * (r - 1)
        return (0 until n).sortedBy { val m = it % cycle; if (m < r) m else cycle - m }
    }
    private fun columnOrder(n: Int, key: String): List<Int> {
        val k = key.ifEmpty { "key" }
        val cols = k.indices.sortedBy { k[it] }
        return cols.flatMap { c -> (c until n step k.length).toList() }
    }
    private fun scytaleOrder(n: Int, cols: Int) = cols.coerceAtLeast(2).let { k -> (0 until k).flatMap { (it until n step k).toList() } }

    // ---------- замены токенами ----------
    private fun polyAlpha(p: Params) = if (p.lang == "en") EN else alphabet(p.lang)
    private fun side(a: String) = if (a.length <= 36) 6 else 7

    private fun numEnc(s: String, p: Params, f: (Int, String) -> String): String {
        val a = polyAlpha(p)
        return s.lowercase().split(" ").joinToString(" / ") { w ->
            w.map { c -> a.indexOf(c).let { if (it < 0) c.toString() else f(it, a) } }.joinToString(" ")
        }
    }
    private fun numDec(s: String, p: Params, f: (String, String) -> Int): String {
        val a = polyAlpha(p)
        return s.trim().split("/").joinToString(" ") { w ->
            w.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString("") { t ->
                if (t.length == 1 && !t[0].isLetterOrDigit()) t else a[f(t, a)].toString()
            }
        }
    }

    private val nato = ("Alfa Bravo Charlie Delta Echo Foxtrot Golf Hotel India Juliett Kilo Lima Mike November " +
        "Oscar Papa Quebec Romeo Sierra Tango Uniform Victor Whiskey Xray Yankee Zulu").split(" ")

    private val phoneRu = listOf("абвг", "дежз", "ийкл", "мноп", "рсту", "фхцч", "шщъы", "ьэюя")
    private val phoneEn = listOf("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz")
    private fun phoneEnc(s: String, p: Params): String {
        val groups = if (p.lang == "en") phoneEn else phoneRu
        return s.lowercase().replace('ё', 'е').map { c ->
            if (c == ' ') "0" else {
                val g = groups.indexOfFirst { c in it }
                if (g < 0) c.toString() else (g + 2).toString().repeat(groups[g].indexOf(c) + 1)
            }
        }.joinToString("-")
    }
    private fun phoneDec(s: String, p: Params): String {
        val groups = if (p.lang == "en") phoneEn else phoneRu
        return s.trim().split("-").joinToString("") { t ->
            when {
                t == "0" -> " "
                t.isNotEmpty() && t[0] in '2'..'9' && t.all { it == t[0] } -> groups[t[0] - '2'][t.length - 1].toString()
                else -> t
            }
        }
    }

    private const val EN_KEYS = "qwertyuiop[]asdfghjkl;'zxcvbnm,.`QWERTYUIOP{}ASDFGHJKL:\"ZXCVBNM<>~"
    private const val RU_KEYS = "йцукенгшщзхъфывапролджэячсмитьбюёЙЦУКЕНГШЩЗХЪФЫВАПРОЛДЖЭЯЧСМИТЬБЮЁ"
    private fun layout(s: String): String {
        val toEn = s.count { it in RU_KEYS } > s.count { it in EN_KEYS && it.isLetter() }
        val from = if (toEn) RU_KEYS else EN_KEYS
        val to = if (toEn) EN_KEYS else RU_KEYS
        return s.map { c -> from.indexOf(c).let { if (it < 0) c else to[it] } }.joinToString("")
    }

    private val flipLatin: Map<Char, Char> = ("abcdefghijklmnopqrstuvwxyz".toList() zip
        "ɐqɔpǝɟƃɥᴉɾʞlɯuodbɹsʇnʌʍxʎz".toList()).toMap()
    private val flipCyr: Map<Char, Char> = ("абвгдежзиклмпртуфцчшщэя".toList() zip
        "ɐƍʚɹɓǝжεиʞvwudɯʎȸǹҺmmєʁ".toList()).toMap()
    private val flipSym = mapOf('.' to '˙', ',' to '\'', '?' to '¿', '!' to '¡', '(' to ')', ')' to '(')

    private fun flipEnc(s: String) = s.lowercase().reversed()
        .map { flipLatin[it] ?: flipCyr[it] ?: flipSym[it] ?: it }.joinToString("")
    private fun flipDec(s: String, p: Params): String {
        val main = if (p.lang == "en") flipLatin else flipCyr
        val back = (main + flipSym).entries.associate { it.value to it.key }
        return s.reversed().map { back[it] ?: it }.joinToString("")
    }

    private const val VOWELS = "аеёиоуыэюяәөұүіaeiouy"
    private fun saltEnc(s: String) = buildString {
        for (c in s) { append(c); if (c.lowercaseChar() in VOWELS) { append('с'); append(c.lowercaseChar()) } }
    }
    private fun saltDec(s: String) = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i]; append(c)
            i += if (c.lowercaseChar() in VOWELS && i + 2 < s.length && s[i + 1] == 'с' &&
                s[i + 2] == c.lowercaseChar()) 3 else 1
        }
    }

    private const val TAR1 = "бвгджзклмн"
    private const val TAR2 = "щшчцхфтсрп"
    private fun tarabar(s: String) = s.map { c ->
        val l = c.lowercaseChar()
        val r = TAR1.indexOf(l).let { if (it >= 0) TAR2[it] else TAR2.indexOf(l).let { j -> if (j >= 0) TAR1[j] else l } }
        if (c.isUpperCase()) r.uppercaseChar() else r
    }.joinToString("")

    // байт -> эмодзи из блока U+1F400..U+1F4FF
    private fun emojiEnc(s: String) = s.toByteArray().joinToString("") { String(Character.toChars(0x1F400 + (it.toInt() and 255))) }
    private fun emojiDec(s: String): String = s.trim().codePoints().toArray()
        .map { require(it in 0x1F400..0x1F4FF); (it - 0x1F400).toByte() }.toByteArray().decodeToString()

    // биты -> невидимые символы
    private fun hideEnc(s: String) = bytesTo(s, 2, 8).replace(" ", "").map { if (it == '0') '\u200B' else '\u200C' }.joinToString("")
    private fun hideDec(s: String): String {
        val bits = s.filter { it == '\u200B' || it == '\u200C' }.map { if (it == '\u200B') '0' else '1' }.joinToString("")
        require(bits.isNotEmpty())
        return bytesFrom(bits.chunked(8).joinToString(" "), 2)
    }

    private fun simple(id: String, name: String, info: String, e: (String) -> String, d: (String) -> String) =
        Cipher(id, name, info, { s, _ -> e(s) }, { s, _ -> d(s) })

    val all: List<Cipher> = listOf(
        simple("binary", "Двоичный код", "01001000", { bytesTo(it, 2, 8) }, { bytesFrom(it, 2) }),
        Cipher("caesar", "Цезарь", "сдвиг букв", { s, p -> letters(s, p) { i, _, _ -> i + p.shift } },
            { s, p -> letters(s, p) { i, _, _ -> i - p.shift } }),
        Cipher("morse", "Азбука Морзе", "·– –···", { s, _ -> morseEnc(s) }, ::morseDec),
        simple("base64", "Base64", "0J/RgA==", { Base64.getEncoder().encodeToString(it.toByteArray()) },
            { Base64.getDecoder().decode(it.trim()).decodeToString() }),
        simple("hex", "Шестнадцатеричный", "48 65 78", { bytesTo(it, 16, 2) }, { bytesFrom(it, 16) }),
        Cipher("vigenere", "Виженер", "по ключу",
            { s, p -> val k = keyShifts(p); letters(s, p) { i, _, n -> i + k[n % k.size] } },
            { s, p -> val k = keyShifts(p); letters(s, p) { i, _, n -> i - k[n % k.size] } }),
        Cipher("atbash", "Атбаш", "А ↔ Я", { s, p -> letters(s, p) { i, z, _ -> z - 1 - i } },
            { s, p -> letters(s, p) { i, z, _ -> z - 1 - i } }),
        Cipher("rot13", "ROT13", "пол-алфавита", { s, p -> letters(s, p) { i, z, _ -> i + z / 2 } },
            { s, p -> letters(s, p) { i, z, _ -> i - z / 2 } }),
        simple("emoji", "Эмодзи-шифр", "🐘🐥🐬", ::emojiEnc, ::emojiDec),
        simple("hidden", "Невидимые чернила", "пустой на вид текст", ::hideEnc, ::hideDec),
        Cipher("braille", "Брайль", "⠃⠗⠁", { s, _ -> brEnc(s) }, ::brDec),
        simple("octal", "Восьмеричный", "110 151", { bytesTo(it, 8, 3) }, { bytesFrom(it, 8) }),
        simple("decimal", "Десятичные байты", "72 105", { bytesTo(it, 10, 1) }, { bytesFrom(it, 10) }),
        simple("ternary", "Троичный код", "002200", { bytesTo(it, 3, 6) }, { bytesFrom(it, 3) }),
        simple("base32", "Base32", "JBSWY3DP", ::b32enc, ::b32dec),
        simple("base58", "Base58", "9Ajdvzr", ::b58enc, ::b58dec),
        simple("base85", "Base85", "87cURD]", ::a85enc, ::a85dec),
        simple("url", "URL-код", "%D0%BF", { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") },
            { java.net.URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }),
        simple("unicode", "Unicode", "\\u043F", { s -> s.map { "\\u%04X".format(it.code) }.joinToString("") },
            { s -> require("\\u" in s); Regex("\\\\u([0-9a-fA-F]{4})").replace(s) { Regex.escapeReplacement(it.groupValues[1].toInt(16).toChar().toString()) } }),
        simple("html", "HTML-коды", "&#1087;", { s -> s.codePoints().toArray().joinToString("") { "&#$it;" } },
            { s -> require("&#" in s); Regex("&#(\\d+);").replace(s) { Regex.escapeReplacement(String(Character.toChars(it.groupValues[1].toInt()))) } }),
        Cipher("a1z26", "A1Z26", "буква → номер",
            { s, p -> numEnc(s, p) { i, _ -> (i + 1).toString() } },
            { s, p -> numDec(s, p) { t, _ -> t.toInt() - 1 } }),
        Cipher("polybius", "Квадрат Полибия", "11 12 13",
            { s, p -> numEnc(s, p) { i, a -> "${i / side(a) + 1}${i % side(a) + 1}" } },
            { s, p -> numDec(s, p) { t, a -> require(t.length == 2); (t[0].digitToInt() - 1) * side(a) + t[1].digitToInt() - 1 } }),
        Cipher("bacon", "Шифр Бэкона", "AABBA",
            { s, p -> numEnc(s, p) { i, _ -> i.toString(2).padStart(6, '0').replace('0', 'A').replace('1', 'B') } },
            { s, p -> numDec(s, p) { t, _ -> require(t.length == 6); t.replace('A', '0').replace('B', '1').toInt(2) } }),
        Cipher("beaufort", "Бофорт", "ключ минус буква",
            { s, p -> val k = keyShifts(p); letters(s, p) { i, _, n -> k[n % k.size] - i } },
            { s, p -> val k = keyShifts(p); letters(s, p) { i, _, n -> k[n % k.size] - i } }),
        Cipher("gronsfeld", "Гронсфельд", "сдвиги по цифрам",
            { s, p -> val k = digits(p); letters(s, p) { i, _, n -> i + k[n % k.size] } },
            { s, p -> val k = digits(p); letters(s, p) { i, _, n -> i - k[n % k.size] } }),
        Cipher("trithemius", "Тритемий", "растущий сдвиг",
            { s, p -> letters(s, p) { i, _, n -> i + n } }, { s, p -> letters(s, p) { i, _, n -> i - n } }),
        Cipher("affine", "Аффинный", "x → −x + сдвиг",
            { s, p -> letters(s, p) { i, _, _ -> 2 * i + p.shift } .let { r -> if (oddAlphabets(s, p)) r else letters(s, p) { i, z, _ -> (z - 1) * i + p.shift } } },
            { s, p -> if (oddAlphabets(s, p)) letters(s, p) { i, z, _ -> (i - p.shift) * ((z + 1) / 2) } else letters(s, p) { i, z, _ -> (z - 1) * (i - p.shift) } }),
        simple("rot47", "ROT47", "латиница и знаки", { rot47(it) }, { rot47(it) }),
        simple("rot5", "ROT5", "только цифры", { rot5(it) }, { rot5(it) }),
        Cipher("xor", "XOR", "по ключу, в hex",
            { s, p -> xor(s.toByteArray(), p.key).joinToString(" ") { "%02x".format(it.toInt() and 255) } },
            { s, p -> xor(s.trim().split(Regex("\\s+")).map { it.toInt(16).toByte() }.toByteArray(), p.key).decodeToString() }),
        Cipher("rail", "Изгородь", "зигзаг",
            { s, p -> permute(s, railOrder(cps(s).size, p.rails), true) },
            { s, p -> permute(s, railOrder(cps(s).size, p.rails), false) }),
        Cipher("columns", "Перестановка", "столбцы по ключу",
            { s, p -> permute(s, columnOrder(cps(s).size, p.key), true) },
            { s, p -> permute(s, columnOrder(cps(s).size, p.key), false) }),
        Cipher("scytale", "Скитала", "палочка спартанцев",
            { s, p -> permute(s, scytaleOrder(cps(s).size, p.rails), true) },
            { s, p -> permute(s, scytaleOrder(cps(s).size, p.rails), false) }),
        simple("reverse", "Задом наперёд", "тевирП", { cps(it).asReversed().joinToString("") }, { cps(it).asReversed().joinToString("") }),
        simple("revwords", "Слова наоборот", "порядок слов", { it.split(" ").asReversed().joinToString(" ") }, { it.split(" ").asReversed().joinToString(" ") }),
        Cipher("flip", "Вверх ногами", "ɟlᴉp", { s, _ -> flipEnc(s) }, ::flipDec),
        Cipher("phone", "Кнопочный телефон", "222-33", ::phoneEnc, ::phoneDec),
        simple("layout", "Раскладка", "ghbdtn ↔ привет", ::layout, ::layout),
        simple("nato", "Алфавит NATO", "Alfa Bravo",
            { s -> s.map { c -> val i = EN.indexOf(c.lowercaseChar()); if (i >= 0) nato[i] else if (c == ' ') "/" else c.toString() }.joinToString(" ") },
            { s -> s.trim().split(" ").joinToString("") { t -> val i = nato.indexOfFirst { it.equals(t, true) }; if (i >= 0) EN[i].toString() else if (t == "/") " " else t } }),
        simple("salt", "Солёный язык", "мама → масамаса", ::saltEnc, ::saltDec),
        simple("tarabar", "Тарабарская грамота", "древнерусский шифр", ::tarabar, ::tarabar),
        simple("dna", "ДНК-код", "ACGT",
            { s -> bytesTo(s, 4, 4).replace(" ", "").map { "ACGT"[it - '0'] }.joinToString("") },
            { s -> val t = s.trim().uppercase(); require(t.length % 4 == 0)
                bytesFrom(t.chunked(4).joinToString(" ") { c -> c.map { val i = "ACGT".indexOf(it); require(i >= 0); i }.joinToString("") }, 4) })
    )

    private fun digits(p: Params): IntArray {
        val d = p.key.mapNotNull { it.digitToIntOrNull() }
        return if (d.isEmpty()) intArrayOf(3, 1, 4, 1, 5) else d.toIntArray()
    }
    /** Множитель 2 обратим только для алфавитов нечётной длины. */
    private fun oddAlphabets(s: String, p: Params): Boolean =
        s.lowercase().none { it in EN } && cyr(p).length % 2 == 1

    private fun rot47(s: String) = s.map { if (it.code in 33..126) (33 + (it.code - 33 + 47) % 94).toChar() else it }.joinToString("")
    private fun rot5(s: String) = s.map { if (it in '0'..'9') '0' + (it - '0' + 5) % 10 else it }.joinToString("")
    private fun xor(b: ByteArray, key: String): ByteArray {
        val k = key.ifEmpty { "bliss" }.toByteArray()
        return ByteArray(b.size) { (b[it].toInt() xor k[it % k.size].toInt()).toByte() }
    }

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()

    fun safe(c: Cipher, text: String, p: Params, decrypt: Boolean): String? =
        if (text.isEmpty()) "" else runCatching { if (decrypt) c.decode(text, p) else c.encode(text, p) }.getOrNull()

    // ---------- авторасшифровка ----------
    private val common = setOf("привет", "как", "дела", "что", "это", "не", "на", "да", "нет", "ты", "меня", "тебя", "все",
        "пока", "где", "когда", "сегодня", "hello", "hi", "the", "and", "you", "is", "are", "how", "what", "сәлем", "мен", "сен", "жоқ")

    private fun score(t: String): Double {
        if (t.isBlank() || '\uFFFD' in t) return -100.0
        val n = t.length.toDouble()
        val letters = t.count { it.isLetter() && (it.lowercaseChar() in EN || it in '\u0400'..'\u04FF') }
        val bad = t.count { it.isISOControl() && it != '\n' }
        val freq = t.count { it.lowercaseChar() in "оеаинтeatoin " }
        val words = t.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        val hits = words.count { it in common }
        val vowelWords = words.count { w -> w.any { it in VOWELS } && w.length < 15 }
        return (letters + t.count { it == ' ' }) / n * 3 + freq / n * 3 - bad / n * 20 +
            hits * 2.0 + (if (words.isEmpty()) 0.0 else vowelWords.toDouble() / words.size)
    }

    /** Пробует все шифры (и все сдвиги Цезаря) и возвращает самые похожие на текст варианты. */
    fun auto(text: String, p: Params): List<Pair<String, String>> {
        if (text.isBlank()) return emptyList()
        val found = mutableListOf<Triple<String, String, Double>>()
        fun add(name: String, out: String?, bonus: Double = 0.0) {
            if (out != null && out != text && out.isNotBlank()) found += Triple(name, out, score(out) + bonus)
        }
        val encoded = setOf("binary", "morse", "base64", "hex", "emoji", "hidden", "braille", "octal", "decimal", "ternary",
            "base32", "url", "unicode", "html", "a1z26", "polybius", "bacon", "phone", "nato", "dna", "xor")
        for (c in all) if (c.id != "caesar") add(c.name, safe(c, text, p, true), if (c.id in encoded) 1.0 else 0.0)
        val caesar = byId("caesar")
        for (s in 1 until alphabet(p.lang).length) add("Цезарь, сдвиг $s", safe(caesar, text, p.copy(shift = s), true))
        return found.sortedByDescending { it.third }.distinctBy { it.second }.take(8).map { it.first to it.second }
    }
}
