package com.universal.agent.routine

/**
 * Validate before Android's lenient JSONTokener sees untrusted input. Compare decoded keys,
 * reject unpaired UTF-16 surrogates, and cap recursion even on an unfinished document.
 */
internal object StrictJson {
    private const val MAX_BYTES = 64 * 1024
    private const val MAX_DEPTH = 32

    fun check(raw: String) {
        require(raw.length in 1..MAX_BYTES && raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES)
        Reader(raw).document()
    }

    private class Reader(private val raw: String) {
        private var pos = 0

        fun document() {
            value(0)
            space()
            require(pos == raw.length)
        }

        private fun space() {
            while (pos < raw.length && raw[pos] in " \t\r\n") pos++
        }

        private fun take(char: Char): Boolean {
            if (pos >= raw.length || raw[pos] != char) return false
            pos++
            return true
        }

        private fun value(depth: Int) {
            space()
            require(pos < raw.length)
            when (raw[pos]) {
                '{', '[' -> {
                    require(depth < MAX_DEPTH)
                    val keys = if (raw[pos++] == '{') HashSet<String>() else null
                    val end = if (keys == null) ']' else '}'
                    space()
                    if (take(end)) return
                    do {
                        if (keys != null) {
                            space()
                            require(keys.add(string()))
                            space()
                            require(take(':'))
                        }
                        value(depth + 1)
                        space()
                    } while (take(','))
                    require(take(end))
                }
                '"' -> string()
                'n' -> literal("null")
                't' -> literal("true")
                'f' -> literal("false")
                else -> number()
            }
        }

        private fun literal(text: String) {
            require(raw.startsWith(text, pos))
            pos += text.length
        }

        private fun string(): String {
            require(take('"'))
            val result = StringBuilder()
            var needLow = false
            var escapedHigh = false
            while (!take('"')) {
                require(pos < raw.length && raw[pos] >= ' ')
                val escaped = take('\\')
                val c = if (escaped) escape() else raw[pos++]
                require(needLow == c.isLowSurrogate() && (!needLow || escaped == escapedHigh))
                needLow = c.isHighSurrogate()
                escapedHigh = escaped
                result.append(c)
            }
            require(!needLow)
            return result.toString()
        }

        private fun escape(): Char {
            require(pos < raw.length)
            return when (val c = raw[pos++]) {
                '"', '/', '\\' -> c
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'b' -> '\b'
                'f' -> '\u000C'
                'u' -> {
                    require(pos + 4 <= raw.length)
                    var value = 0
                    repeat(4) {
                        val digit = when (val hex = raw[pos++]) {
                            in '0'..'9' -> hex - '0'
                            in 'a'..'f' -> hex - 'a' + 10
                            in 'A'..'F' -> hex - 'A' + 10
                            else -> throw IllegalArgumentException("Invalid JSON Unicode escape")
                        }
                        value = value * 16 + digit
                    }
                    value.toChar()
                }
                else -> throw IllegalArgumentException("Invalid JSON escape")
            }
        }

        private fun number() {
            take('-')
            if (!take('0')) digits()
            if (take('.')) digits()
            if (take('e') || take('E')) {
                if (!take('+')) take('-')
                digits()
            }
        }

        private fun digits() {
            val start = pos
            while (pos < raw.length && raw[pos] in '0'..'9') pos++
            require(pos > start)
        }
    }
}
