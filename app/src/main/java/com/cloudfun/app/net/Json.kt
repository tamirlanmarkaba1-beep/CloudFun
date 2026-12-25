package com.cloudfun.app.net

/** Небольшой JSON без внешних библиотек: Map, List, String, Long, Double, Boolean, null. */
object Json {
    fun encode(value: Any?): String = StringBuilder().also { write(it, value) }.toString()

    private fun write(out: StringBuilder, value: Any?) {
        when (value) {
            null -> out.append("null")
            is Boolean -> out.append(value)
            is Float -> out.append(if (value.isFinite()) value.toString() else "0")
            is Double -> out.append(if (value.isFinite()) value.toString() else "0")
            is Number -> out.append(value)
            is Map<*, *> -> {
                out.append('{')
                value.entries.forEachIndexed { i, e ->
                    if (i > 0) out.append(',')
                    string(out, e.key.toString())
                    out.append(':')
                    write(out, e.value)
                }
                out.append('}')
            }
            is Iterable<*> -> {
                out.append('[')
                value.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    write(out, item)
                }
                out.append(']')
            }
            else -> string(out, value.toString())
        }
    }

    private fun string(out: StringBuilder, text: String) {
        out.append('"')
        for (c in text) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        out.append('"')
    }

    fun decode(text: String): Any? {
        val parser = Parser(text)
        val result = parser.value(0)
        parser.skip()
        require(parser.at == text.length) { "Лишние символы в JSON" }
        return result
    }

    private class Parser(val s: String) {
        var at = 0

        fun skip() {
            while (at < s.length && s[at].isWhitespace()) at++
        }

        fun value(depth: Int): Any? {
            require(depth < 64) { "Слишком глубокий JSON" }
            skip()
            require(at < s.length) { "Неожиданный конец JSON" }
            return when (s[at]) {
                '{' -> {
                    at++
                    val map = LinkedHashMap<String, Any?>()
                    skip()
                    if (peek('}')) return map
                    while (true) {
                        skip()
                        val key = string()
                        skip()
                        require(peek(':')) { "Ожидалось ':'" }
                        map[key] = value(depth + 1)
                        skip()
                        if (peek('}')) return map
                        require(peek(',')) { "Ожидалась ','" }
                    }
                    @Suppress("UNREACHABLE_CODE") map
                }
                '[' -> {
                    at++
                    val list = ArrayList<Any?>()
                    skip()
                    if (peek(']')) return list
                    while (true) {
                        list.add(value(depth + 1))
                        skip()
                        if (peek(']')) return list
                        require(peek(',')) { "Ожидалась ','" }
                    }
                    @Suppress("UNREACHABLE_CODE") list
                }
                '"' -> string()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun peek(c: Char): Boolean {
            if (at < s.length && s[at] == c) {
                at++
                return true
            }
            return false
        }

        private fun literal(word: String, result: Any?): Any? {
            require(s.startsWith(word, at)) { "Неверное значение JSON" }
            at += word.length
            return result
        }

        private fun number(): Any {
            val start = at
            while (at < s.length && s[at] in "+-0123456789.eE") at++
            val text = s.substring(start, at)
            return text.toLongOrNull() ?: text.toDouble()
        }

        private fun string(): String {
            require(peek('"')) { "Ожидалась строка" }
            val out = StringBuilder()
            while (true) {
                require(at < s.length) { "Незакрытая строка" }
                val c = s[at++]
                if (c == '"') return out.toString()
                if (c != '\\') {
                    out.append(c)
                    continue
                }
                when (val e = s[at++]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000c')
                    'u' -> {
                        out.append(s.substring(at, at + 4).toInt(16).toChar())
                        at += 4
                    }
                    else -> out.append(e)
                }
            }
        }
    }
}

typealias Msg = Map<String, Any?>

fun Msg.str(key: String): String = this[key] as? String ?: ""
fun Msg.int(key: String, default: Int = 0): Int = (this[key] as? Number)?.toInt() ?: default
fun Msg.long(key: String, default: Long = 0L): Long = (this[key] as? Number)?.toLong() ?: default
fun Msg.float(key: String, default: Float = 0f): Float = (this[key] as? Number)?.toFloat() ?: default
fun Msg.bool(key: String): Boolean = this[key] as? Boolean ?: false

@Suppress("UNCHECKED_CAST")
fun Msg.map(key: String): Msg = this[key] as? Map<String, Any?> ?: emptyMap()

fun Msg.list(key: String): List<Any?> = this[key] as? List<*> ?: emptyList<Any?>()

@Suppress("UNCHECKED_CAST")
fun asMsg(value: Any?): Msg? = value as? Map<String, Any?>
