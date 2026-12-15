package harmoniq

/**
 * Analizador JSON mínimo, sin dependencias.
 *
 * La escritura no pasa por aquí: la define la especificación de HQC, para que
 * los cinco puertos emitan el mismo archivo byte por byte.
 */
internal object Json {
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipSpace()
        val value = p.value()
        p.skipSpace()
        if (!p.done) throw HqcException("JSON inválido: sobra texto tras el documento")
        return value
    }

    private class Parser(private val s: String) {
        private var i = 0
        val done: Boolean get() = i >= s.length

        fun skipSpace() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        private fun fail(what: String): Nothing =
            throw HqcException("JSON inválido: $what en la posición $i")

        private fun expect(c: Char) {
            if (i >= s.length || s[i] != c) fail("se esperaba '$c'")
            i++
        }

        fun value(): Any? {
            skipSpace()
            if (done) fail("documento truncado")
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> number()
            }
        }

        private fun literal(word: String, result: Any?): Any? {
            if (!s.startsWith(word, i)) fail("literal desconocido")
            i += word.length
            return result
        }

        private fun obj(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipSpace()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                skipSpace()
                val key = str()
                skipSpace()
                expect(':')
                out[key] = value()
                skipSpace()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect('}')
                return out
            }
        }

        private fun arr(): List<Any?> {
            expect('[')
            val out = mutableListOf<Any?>()
            skipSpace()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out.add(value())
                skipSpace()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect(']')
                return out
            }
        }

        private fun str(): String {
            expect('"')
            val b = StringBuilder()
            while (i < s.length) {
                when (val c = s[i]) {
                    '"' -> { i++; return b.toString() }
                    '\\' -> {
                        i++
                        if (i >= s.length) fail("escape truncado")
                        when (val e = s[i]) {
                            '"', '\\', '/' -> b.append(e)
                            'n' -> b.append('\n')
                            'r' -> b.append('\r')
                            't' -> b.append('\t')
                            'b' -> b.append('\b')
                            'f' -> b.append('\u000C')
                            'u' -> {
                                if (i + 4 >= s.length) fail("escape unicode truncado")
                                val hex = s.substring(i + 1, i + 5)
                                b.append(hex.toIntOrNull(16)?.toChar() ?: fail("hex inválido"))
                                i += 4
                            }
                            else -> fail("escape desconocido '\\$e'")
                        }
                        i++
                    }
                    else -> { b.append(c); i++ }
                }
            }
            fail("cadena sin cerrar")
        }

        private fun number(): Double {
            val start = i
            if (i < s.length && (s[i] == '-' || s[i] == '+')) i++
            while (i < s.length && (s[i].isDigit() || s[i] == '.' ||
                    s[i] == 'e' || s[i] == 'E' || s[i] == '-' || s[i] == '+')
            ) i++
            if (i == start) fail("número vacío")
            return s.substring(start, i).toDoubleOrNull() ?: fail("número inválido")
        }
    }
}

/** Escritura compacta, solo para los cuerpos que viajan a la API. */
internal fun jsonWrite(value: Any?): String = when (value) {
    null -> "null"
    is String -> jsonQuote(value)
    is Boolean -> value.toString()
    is Int, is Long -> value.toString()
    is Double -> if (value == Math.floor(value) && value.isFinite() && Math.abs(value) < 1e16)
        value.toLong().toString() else value.toString()
    is Float -> jsonWrite(value.toDouble())
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") {
        jsonQuote(it.key.toString()) + ":" + jsonWrite(it.value)
    }
    is List<*> -> value.joinToString(",", "[", "]") { jsonWrite(it) }
    is IntArray -> value.joinToString(",", "[", "]") { it.toString() }
    else -> jsonQuote(value.toString())
}

private fun jsonQuote(text: String): String {
    val out = StringBuilder("\"")
    for (c in text) when {
        c == '"' -> out.append("\\\"")
        c == '\\' -> out.append("\\\\")
        c == '\n' -> out.append("\\n")
        c == '\r' -> out.append("\\r")
        c == '\t' -> out.append("\\t")
        c.code < 0x20 -> out.append("\\u%04x".format(c.code))
        else -> out.append(c)
    }
    return out.append("\"").toString()
}
