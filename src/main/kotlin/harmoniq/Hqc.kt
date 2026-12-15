package harmoniq

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong

/** Versión del formato que escribe y entiende este puerto. */
const val HQC_VERSION = 1

/** Archivo HQC mal formado, con línea y columna de lo que falló. */
class HqcException(message: String, val line: Int = 0, val column: Int = 0) :
    HarmoniQException(message + if (line != 0) " (línea $line, columna $column)" else "") {
    val hint: String get() = "revisa esa posición del archivo contra la especificación de HQC"
}

/** Lo que trae un archivo HQC: el circuito y, si venían, sus acompañantes. */
data class HqcDocument(
    val circuit: QuantumCircuit,
    val run: RunOptions? = null,
    val noise: NoiseModel? = null,
    val meta: Map<String, String> = emptyMap(),
)

// Denominadores que se escriben en notación de pi; cubren lo que aparece en
// circuitos reales, tercios y sextos incluidos.
private val PI_DENOMINATORS = intArrayOf(1, 2, 3, 4, 6, 8, 12, 16)

private val RUN_KEYS = listOf("shots", "basis", "method", "priority", "service", "seed", "workspace")
private val NOISE_KEYS = listOf("depolarizing1", "depolarizing2", "dephasing", "damping", "readout")

// --- Ángulos ----------------------------------------------------------------

private fun piValue(numerator: Long, denominator: Int): Double =
    (numerator * PI) / denominator

private fun piText(numerator: Long, denominator: Int): String {
    val head = when (numerator) {
        1L -> "pi"
        -1L -> "-pi"
        else -> "$numerator*pi"
    }
    return if (denominator == 1) head else "$head/$denominator"
}

/**
 * Texto del ángulo que vuelve al mismo doble, exacto.
 *
 * Usa notación de pi solo cuando la reconstrucción coincide bit a bit; si no,
 * el decimal más corto que round-trippea.
 */
fun formatAngle(value: Double): String {
    if (value == 0.0) return "0"
    if (!value.isFinite()) throw HqcException("HQC no puede representar el ángulo $value")
    for (denominator in PI_DENOMINATORS) {
        val scaled = value * denominator / PI
        // El umbral se mira antes de redondear: con valores enormes el
        // producto se desborda y redondear infinito revienta.
        if (!scaled.isFinite() || abs(scaled) > 512.5) continue
        val numerator = scaled.roundToLong()
        if (numerator == 0L) continue
        if (piValue(numerator, denominator) != value) continue
        return piText(numerator, denominator)
    }
    return shortestRoundTrip(value)
}

/** El decimal más corto que vuelve al mismo doble, con la semántica de "%.*g". */
private fun shortestRoundTrip(value: Double): String {
    for (precision in 1..17) {
        val text = formatG(value, precision)
        if (text.toDouble() == value) return text
    }
    return formatG(value, 17)
}

/**
 * Equivalente exacto de "%.{precision}g" de C y Python.
 *
 * No se usa String.format: su redondeo y su recorte de ceros no coinciden.
 * BigDecimal(double) es el valor binario exacto, así que el redondeo al par
 * da el mismo dígito que printf.
 */
internal fun formatG(value: Double, precision: Int): String {
    val p = if (precision < 1) 1 else precision
    if (value == 0.0) return "0"
    val rounded = BigDecimal(value).round(MathContext(p, RoundingMode.HALF_EVEN))
    val digits = rounded.unscaledValue().abs().toString()
    val exponent = digits.length - rounded.scale() - 1
    val negative = rounded.signum() < 0
    val body = if (exponent < -4 || exponent >= p) {
        val mantissa = StringBuilder(digits)
        while (mantissa.length > 1 && mantissa.last() == '0') {
            mantissa.deleteCharAt(mantissa.length - 1)
        }
        val head = if (mantissa.length == 1) mantissa.toString()
        else "${mantissa[0]}.${mantissa.substring(1)}"
        val sign = if (exponent < 0) "-" else "+"
        "${head}e$sign${abs(exponent).toString().padStart(2, '0')}"
    } else {
        var text = rounded.abs()
            .setScale(max(p - 1 - exponent, 0), RoundingMode.HALF_EVEN)
            .toPlainString()
        if (text.contains('.')) text = text.trimEnd('0').trimEnd('.')
        text
    }
    return if (negative) "-$body" else body
}

/** Lee un ángulo en decimal o en notación de pi. */
fun parseAngle(text: String, line: Int = 0, column: Int = 0): Double {
    val raw = text.trim()
    if (raw.isEmpty()) throw HqcException("falta el ángulo", line, column)
    if (raw.contains("pi")) return parsePi(raw, line, column)
    return raw.toDoubleOrNull() ?: throw HqcException("ángulo inválido: '$raw'", line, column)
}

private fun parsePi(raw: String, line: Int, column: Int): Double {
    var body = raw
    var denominator = 1
    val slash = body.indexOf('/')
    if (slash >= 0) {
        val divisor = body.substring(slash + 1)
        body = body.substring(0, slash)
        denominator = divisor.trim().toIntOrNull()
            ?: throw HqcException("divisor inválido en '$raw'", line, column)
        if (denominator == 0) throw HqcException("divisor cero en '$raw'", line, column)
    }
    body = body.trim()
    val numerator: Long = when {
        body == "pi" || body == "+pi" -> 1L
        body == "-pi" -> -1L
        body.endsWith("*pi") -> body.dropLast(3).toLongOrNull()
            ?: throw HqcException("factor inválido en '$raw'", line, column)
        else -> throw HqcException(
            "ángulo inválido: '$raw'; se esperaba pi, -pi, k*pi o k*pi/n", line, column
        )
    }
    return piValue(numerator, denominator)
}

// --- Escritura de texto ------------------------------------------------------

private fun escape(text: String): String =
    text.replace("\\", "\\\\").replace("\"", "\\\"")

/** Serializa el circuito al texto .hqc. */
fun toHqc(
    circuit: QuantumCircuit,
    run: RunOptions? = null,
    noise: NoiseModel? = null,
    meta: Map<String, String>? = null,
): String {
    val lines = mutableListOf("harmoniq $HQC_VERSION")

    val head = StringBuilder("circuit")
    circuit.name?.let { head.append(" \"${escape(it)}\"") }
    head.append(" qubits ${circuit.qubitCount} clbits ${circuit.clbitCount}")
    lines.add(head.toString())

    if (!meta.isNullOrEmpty()) {
        lines.add("meta " + meta.toSortedMap().entries.joinToString(" ") {
            "${it.key}=\"${escape(it.value)}\""
        })
    }

    lines.add("")

    val width = max(circuit.placedGates.maxOfOrNull { it.gate.kind.id.length } ?: 7, 7)
    for (placed in circuit.placedGates) lines.add(gateLine(placed, width))

    for (m in circuit.measurements) {
        val qubits = m.qubits.joinToString(" ") { "q$it" }
        val clbits = m.classicalBits.joinToString(" ") { "c$it" }
        lines.add("${"measure".padEnd(width)} $qubits -> $clbits")
    }

    val runLine = runLine(run)
    val noiseLine = noiseLine(noise)
    if (runLine.isNotEmpty() || noiseLine.isNotEmpty()) {
        lines.add("")
        if (runLine.isNotEmpty()) lines.add(runLine)
        if (noiseLine.isNotEmpty()) lines.add(noiseLine)
    }

    return lines.joinToString("\n").trimEnd('\n') + "\n"
}

private fun gateLine(placed: PlacedGate, width: Int): String {
    val gate = placed.gate
    val parts = mutableListOf(gate.kind.id.padEnd(width))
    var qubits = ""
    if (gate.controls.isNotEmpty()) {
        qubits = gate.controls.joinToString(" ") { "q$it" } + " -> "
    }
    qubits += gate.targets.joinToString(" ") { "q$it" }
    if (qubits.isNotEmpty()) parts.add(qubits)
    if (gate.angles.size == 1) {
        parts.add("angle=${formatAngle(gate.angles[0])}")
    } else if (gate.angles.isNotEmpty()) {
        parts.add("angles=" + gate.angles.joinToString(",") { formatAngle(it) })
    }
    parts.add("@${placed.column},${placed.row}")
    return parts.joinToString(" ")
}

private fun runLine(run: RunOptions?): String {
    if (run == null) return ""
    val values = mutableListOf(
        "shots=${run.shots}", "basis=${run.basis}",
        "method=${run.method}", "priority=${run.priority}",
    )
    run.service?.let { values.add("service=\"${escape(it)}\"") }
    run.seed?.let { values.add("seed=$it") }
    run.workspaceId?.let { values.add("workspace=\"${escape(it)}\"") }
    return "run " + values.joinToString(" ")
}

private fun noiseLine(noise: NoiseModel?): String {
    if (noise == null || noise.isIdeal) return ""
    val pairs = listOf(
        "depolarizing1" to noise.depolarizingSingle,
        "depolarizing2" to noise.depolarizingTwo,
        "dephasing" to noise.dephasing,
        "damping" to noise.amplitudeDamping,
        "readout" to noise.readoutError,
    )
    return "noise " + pairs.filter { it.second != 0.0 }
        .joinToString(" ") { "${it.first}=${formatAngle(it.second)}" }
}

// --- Lectura de texto --------------------------------------------------------

/** Lee el texto .hqc y devuelve el circuito con lo que lo acompañe. */
fun fromHqc(text: String): HqcDocument = TextReader(text).read()

private class TextReader(text: String) {
    private val lines = text.lines().let {
        if (it.isNotEmpty() && it.last().isEmpty()) it.dropLast(1) else it
    }
    private var qubits: Int? = null
    private var clbits: Int? = null          // null = ausente, distinto de 0
    private var name: String? = null
    private val placed = mutableListOf<PlacedGate>()
    private val measurements = mutableListOf<QubitMeasurement>()
    private val meta = LinkedHashMap<String, String>()
    private var run: RunOptions? = null
    private var noise: NoiseModel? = null

    fun read(): HqcDocument {
        var seenHeader = false
        for ((zero, raw) in lines.withIndex()) {
            val index = zero + 1
            val line = stripComment(raw).trim()
            if (line.isEmpty()) continue
            if (!seenHeader) {
                readHeader(line, index)
                seenHeader = true
                continue
            }
            val space = line.indexOf(' ')
            val keyword = if (space < 0) line else line.substring(0, space)
            val rest = if (space < 0) "" else line.substring(space + 1)
            when (keyword) {
                "circuit" -> readCircuit(rest, index)
                "meta" -> readMeta(rest, index)
                "run" -> readRun(rest, index)
                "noise" -> readNoise(rest, index)
                "measure" -> readMeasure(rest, index)
                else -> readGate(keyword, rest, index)
            }
        }
        if (!seenHeader) {
            throw HqcException("el archivo está vacío; falta la cabecera 'harmoniq 1'", 1, 1)
        }
        val n = qubits ?: throw HqcException("falta la línea 'circuit'", 1, 1)
        // clbits ausente vale lo mismo que qubits; clbits 0 es cero de verdad.
        val circuit = QuantumCircuit.restoring(n, clbits ?: n, placed, measurements, name)
        return HqcDocument(circuit, run, noise, meta)
    }

    private fun readHeader(line: String, index: Int) {
        val parts = line.split(Regex("\\s+"))
        if (parts.size != 2 || parts[0] != "harmoniq") {
            throw HqcException(
                "se esperaba la cabecera 'harmoniq $HQC_VERSION' y llegó '$line'", index, 1
            )
        }
        val version = parts[1].toIntOrNull()
            ?: throw HqcException("versión ilegible: '${parts[1]}'", index, 10)
        if (version != HQC_VERSION) {
            throw HqcException(
                "este lector entiende HQC $HQC_VERSION y el archivo dice $version", index, 10
            )
        }
    }

    private fun readCircuit(rest: String, index: Int) {
        if (qubits != null) throw HqcException("la línea 'circuit' aparece dos veces", index, 1)
        var body = rest.trim()
        if (body.startsWith("\"")) {
            val (text, remainder) = readQuoted(body, index, 9)
            name = text
            body = remainder
        }
        val tokens = body.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val values = LinkedHashMap<String, Int>()
        var position = 0
        while (position < tokens.size) {
            val key = tokens[position]
            if (key != "qubits" && key != "clbits") {
                throw HqcException("'circuit' no reconoce '$key'; usa qubits y clbits", index, 1)
            }
            if (position + 1 >= tokens.size) {
                throw HqcException("falta el valor de '$key'", index, 1)
            }
            values[key] = readInt(tokens[position + 1], index, 1)
            position += 2
        }
        val q = values["qubits"] ?: throw HqcException("'circuit' necesita 'qubits'", index, 1)
        if (q <= 0) throw HqcException("el circuito necesita al menos un cúbit", index, 1)
        qubits = q
        clbits = values["clbits"]
    }

    private fun readMeta(rest: String, index: Int) {
        if (meta.isNotEmpty()) throw HqcException("la línea 'meta' aparece dos veces", index, 1)
        meta.putAll(readPairs(rest, index))
    }

    private fun readRun(rest: String, index: Int) {
        if (run != null) throw HqcException("la línea 'run' aparece dos veces", index, 1)
        val pairs = readPairs(rest, index)
        for (key in pairs.keys) {
            if (key !in RUN_KEYS) {
                throw HqcException(
                    "'run' no reconoce '$key'; usa ${RUN_KEYS.joinToString(", ")}", index, 1
                )
            }
        }
        val options = RunOptions()
        pairs["shots"]?.let { options.shots = readInt(it, index, 1) }
        pairs["basis"]?.let { options.basis = it }
        pairs["method"]?.let { options.method = it }
        pairs["priority"]?.let { options.priority = it }
        pairs["service"]?.let { options.service = it }
        pairs["seed"]?.let { options.seed = readInt(it, index, 1) }
        pairs["workspace"]?.let { options.workspaceId = it }
        run = options
    }

    private fun readNoise(rest: String, index: Int) {
        if (noise != null) throw HqcException("la línea 'noise' aparece dos veces", index, 1)
        val pairs = readPairs(rest, index)
        for (key in pairs.keys) {
            if (key !in NOISE_KEYS) {
                throw HqcException(
                    "'noise' no reconoce '$key'; usa ${NOISE_KEYS.joinToString(", ")}", index, 1
                )
            }
        }
        noise = NoiseModel(
            depolarizingSingle = parseAngle(pairs["depolarizing1"] ?: "0", index, 1),
            depolarizingTwo = parseAngle(pairs["depolarizing2"] ?: "0", index, 1),
            dephasing = parseAngle(pairs["dephasing"] ?: "0", index, 1),
            amplitudeDamping = parseAngle(pairs["damping"] ?: "0", index, 1),
            readoutError = parseAngle(pairs["readout"] ?: "0", index, 1),
        )
    }

    private fun readMeasure(rest: String, index: Int) {
        val arrow = rest.indexOf("->")
        if (arrow < 0) throw HqcException("'measure' necesita '->' entre cúbits y bits", index, 1)
        val left = rest.substring(0, arrow)
        val right = rest.substring(arrow + 2)
        val qs = left.split(Regex("\\s+")).filter { it.isNotEmpty() }
            .map { readRegister(it, 'q', index) }
        val cs = right.split(Regex("\\s+")).filter { it.isNotEmpty() }
            .map { readRegister(it, 'c', index) }
        if (qs.isEmpty()) throw HqcException("'measure' no indica qué cúbits medir", index, 1)
        if (qs.size != cs.size) {
            throw HqcException(
                "'measure' tiene ${qs.size} cúbit(s) y ${cs.size} bit(s)", index, 1
            )
        }
        measurements.add(QubitMeasurement(qs, cs))
    }

    private fun readGate(keyword: String, rest: String, index: Int) {
        val kind = GateKind.fromId(keyword)
            ?: throw HqcException("compuerta desconocida: '$keyword'", index, 1)
        var body = rest
        var column: Int? = null
        var row = 0
        val at = body.indexOf('@')
        if (at >= 0) {
            val position = body.substring(at + 1)
            body = body.substring(0, at)
            val (c, r) = readPosition(position, index)
            column = c
            row = r
        }
        var angles = listOf<Double>()
        val tokens = mutableListOf<String>()
        for (token in body.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            if (token.startsWith("angle=") || token.startsWith("angles=")) {
                val values = token.substringAfter('=')
                angles = values.split(",").map { parseAngle(it, index, 1) }
            } else {
                tokens.add(token)
            }
        }
        val joined = tokens.joinToString(" ")
        val arrow = joined.indexOf("->")
        val controls: List<Int>
        val targets: List<Int>
        if (arrow >= 0) {
            controls = joined.substring(0, arrow).split(Regex("\\s+"))
                .filter { it.isNotEmpty() }.map { readRegister(it, 'q', index) }
            targets = joined.substring(arrow + 2).split(Regex("\\s+"))
                .filter { it.isNotEmpty() }.map { readRegister(it, 'q', index) }
        } else {
            controls = emptyList()
            targets = joined.split(Regex("\\s+"))
                .filter { it.isNotEmpty() }.map { readRegister(it, 'q', index) }
        }
        if (angles.size != kind.angleCount) {
            throw HqcException(
                "la compuerta $keyword necesita ${kind.angleCount} ángulo(s) " +
                    "y trae ${angles.size}", index, 1
            )
        }
        val gate = Gate(kind, targets, controls, angles)
        // Sin @ la compuerta se coloca sola, como al construir en código.
        placed.add(PlacedGate(gate, column ?: autoColumn(gate), row))
    }

    private fun autoColumn(gate: Gate): Int {
        val involved = gate.qubits.ifEmpty { (0 until (qubits ?: 0)).toList() }
        var column = 0
        for (p in placed) {
            val used = p.gate.qubits.ifEmpty { (0 until (qubits ?: 0)).toList() }
            if (involved.any { it in used }) column = max(column, p.column + 1)
        }
        return column
    }
}

// --- Piezas del lector -------------------------------------------------------

private fun stripComment(line: String): String {
    var inside = false
    for ((position, char) in line.withIndex()) {
        if (char == '"' && (position == 0 || line[position - 1] != '\\')) {
            inside = !inside
        } else if (char == '#' && !inside) {
            return line.substring(0, position)
        }
    }
    return line
}

private fun readQuoted(body: String, line: Int, column: Int): Pair<String, String> {
    val out = StringBuilder()
    var position = 1
    while (position < body.length) {
        val char = body[position]
        if (char == '\\' && position + 1 < body.length) {
            out.append(body[position + 1])
            position += 2
            continue
        }
        if (char == '"') return out.toString() to body.substring(position + 1).trim()
        out.append(char)
        position++
    }
    throw HqcException("falta cerrar la comilla", line, column)
}

private fun readPairs(rest: String, line: Int): Map<String, String> {
    val pairs = LinkedHashMap<String, String>()
    var body = rest.trim()
    while (body.isNotEmpty()) {
        val equals = body.indexOf('=')
        if (equals < 0) throw HqcException("se esperaba clave=valor y llegó '$body'", line, 1)
        val key = body.substring(0, equals).trim()
        if (key.isEmpty()) throw HqcException("falta el nombre de la clave", line, 1)
        var remainder = body.substring(equals + 1).trimStart()
        val value: String
        if (remainder.startsWith("\"")) {
            val (text, tail) = readQuoted(remainder, line, 1)
            value = text
            body = tail
        } else {
            val space = remainder.indexOf(' ')
            if (space < 0) {
                value = remainder
                body = ""
            } else {
                value = remainder.substring(0, space)
                body = remainder.substring(space + 1).trim()
            }
        }
        if (pairs.containsKey(key)) {
            throw HqcException("la clave '$key' aparece dos veces", line, 1)
        }
        pairs[key] = value
    }
    return pairs
}

private fun readInt(token: String, line: Int, column: Int): Int =
    token.toIntOrNull()
        ?: throw HqcException("se esperaba un entero y llegó '$token'", line, column)

private fun readRegister(token: String, prefix: Char, line: Int): Int {
    if (!token.startsWith(prefix) || token.length == 1) {
        throw HqcException("se esperaba ${prefix}0, ${prefix}1, … y llegó '$token'", line, 1)
    }
    return readInt(token.substring(1), line, 1)
}

private fun readPosition(text: String, line: Int): Pair<Int, Int> {
    val body = text.trim()
    val comma = body.indexOf(',')
    if (comma < 0) throw HqcException("la posición se escribe @columna,fila", line, 1)
    return readInt(body.substring(0, comma).trim(), line, 1) to
        readInt(body.substring(comma + 1).trim(), line, 1)
}

// --- JSON --------------------------------------------------------------------

/** Número canónico: entero sin punto, y si no, el decimal más corto exacto. */
private fun jsonNumber(value: Double): String {
    if (value == Math.floor(value) && abs(value) < 1e16 && value.isFinite()) {
        return value.toLong().toString()
    }
    if (!value.isFinite()) throw HqcException("HQC no puede representar el número $value")
    return shortestRoundTrip(value)
}

/** Cadena canónica: escapa lo imprescindible y deja el resto en UTF-8. */
private fun jsonString(text: String): String {
    val out = StringBuilder("\"")
    for (char in text) {
        when {
            char == '"' -> out.append("\\\"")
            char == '\\' -> out.append("\\\\")
            char == '\n' -> out.append("\\n")
            char == '\r' -> out.append("\\r")
            char == '\t' -> out.append("\\t")
            char == '\b' -> out.append("\\b")
            char == '\u000C' -> out.append("\\f")
            char.code < 0x20 -> out.append("\\u%04x".format(char.code))
            else -> out.append(char)
        }
    }
    return out.append("\"").toString()
}

/** Los arreglos de escalares van en una línea: se leen mucho mejor. */
private fun jsonInts(values: List<Int>): String =
    "[" + values.joinToString(", ") { it.toString() } + "]"

private fun jsonDoubles(values: List<Double>): String =
    "[" + values.joinToString(", ") { jsonNumber(it) } + "]"

/**
 * Serializa el circuito al JSON .hqcj.
 *
 * La serialización está definida en la especificación, no delegada a una
 * librería JSON: así los cinco puertos escriben el mismo archivo byte por byte.
 */
fun toHqcJson(
    circuit: QuantumCircuit,
    run: RunOptions? = null,
    noise: NoiseModel? = null,
    meta: Map<String, String>? = null,
): String {
    val lines = mutableListOf("{", "  \"harmoniq\": $HQC_VERSION,", "  \"circuit\": {")

    val body = mutableListOf<String>()
    circuit.name?.let { body.add("    \"name\": ${jsonString(it)}") }
    body.add("    \"qubits\": ${circuit.qubitCount}")
    body.add("    \"clbits\": ${circuit.clbitCount}")

    if (circuit.placedGates.isNotEmpty()) {
        val entries = circuit.placedGates.map { placed ->
            val gate = placed.gate
            val fields = mutableListOf(
                "        \"kind\": ${jsonString(gate.kind.id)}",
                "        \"targets\": ${jsonInts(gate.targets)}",
            )
            if (gate.controls.isNotEmpty()) {
                fields.add("        \"controls\": ${jsonInts(gate.controls)}")
            }
            if (gate.angles.isNotEmpty()) {
                fields.add("        \"angles\": ${jsonDoubles(gate.angles)}")
            }
            fields.add("        \"column\": ${placed.column}")
            fields.add("        \"row\": ${placed.row}")
            "      {\n" + fields.joinToString(",\n") + "\n      }"
        }
        body.add("    \"gates\": [\n" + entries.joinToString(",\n") + "\n    ]")
    } else {
        body.add("    \"gates\": []")
    }

    if (circuit.measurements.isNotEmpty()) {
        val entries = circuit.measurements.map { m ->
            "      {\n" +
                "        \"qubits\": ${jsonInts(m.qubits)},\n" +
                "        \"clbits\": ${jsonInts(m.classicalBits)}\n" +
                "      }"
        }
        body.add("    \"measurements\": [\n" + entries.joinToString(",\n") + "\n    ]")
    }

    lines.add(body.joinToString(",\n"))
    lines.add("  }")

    val tail = mutableListOf<String>()
    if (!meta.isNullOrEmpty()) {
        val pairs = meta.toSortedMap().entries.map {
            "    ${jsonString(it.key)}: ${jsonString(it.value)}"
        }
        tail.add("  \"meta\": {\n" + pairs.joinToString(",\n") + "\n  }")
    }
    if (run != null) {
        val pairs = mutableListOf(
            "    \"shots\": ${run.shots}",
            "    \"basis\": ${jsonString(run.basis)}",
            "    \"method\": ${jsonString(run.method)}",
            "    \"priority\": ${jsonString(run.priority)}",
        )
        run.service?.let { pairs.add("    \"service\": ${jsonString(it)}") }
        run.seed?.let { pairs.add("    \"seed\": $it") }
        run.workspaceId?.let { pairs.add("    \"workspace\": ${jsonString(it)}") }
        tail.add("  \"run\": {\n" + pairs.joinToString(",\n") + "\n  }")
    }
    if (noise != null && !noise.isIdeal) {
        val channels = listOf(
            "depolarizing1" to noise.depolarizingSingle,
            "depolarizing2" to noise.depolarizingTwo,
            "dephasing" to noise.dephasing,
            "damping" to noise.amplitudeDamping,
            "readout" to noise.readoutError,
        )
        val pairs = channels.filter { it.second != 0.0 }
            .map { "    ${jsonString(it.first)}: ${jsonNumber(it.second)}" }
        tail.add("  \"noise\": {\n" + pairs.joinToString(",\n") + "\n  }")
    }

    var document = lines.joinToString("\n")
    if (tail.isNotEmpty()) document += ",\n" + tail.joinToString(",\n")
    return document + "\n}\n"
}

/** Lee el JSON .hqcj y devuelve el circuito con lo que lo acompañe. */
fun fromHqcJson(text: String): HqcDocument {
    val document = Json.parse(text) as? Map<*, *>
        ?: throw HqcException("el documento debe ser un objeto JSON")

    val version = (document["harmoniq"] as? Double)?.toInt()
    if (version != HQC_VERSION) {
        throw HqcException("este lector entiende HQC $HQC_VERSION y el archivo dice $version")
    }

    val body = document["circuit"] as? Map<*, *>
        ?: throw HqcException("falta el objeto 'circuit'")
    val qubitsRaw = body["qubits"] as? Double
    val qubits = qubitsRaw?.toInt() ?: -1
    if (qubitsRaw == null || qubits <= 0 || qubitsRaw != Math.floor(qubitsRaw)) {
        throw HqcException("'circuit.qubits' debe ser un entero positivo")
    }

    fun ints(value: Any?): List<Int> =
        (value as? List<*>)?.map { (it as Number).toInt() } ?: emptyList()

    fun doubles(value: Any?): List<Double> =
        (value as? List<*>)?.map { (it as Number).toDouble() } ?: emptyList()

    val placed = mutableListOf<PlacedGate>()
    for (raw in (body["gates"] as? List<*> ?: emptyList<Any?>())) {
        val entry = raw as? Map<*, *> ?: throw HqcException("cada compuerta debe ser un objeto")
        val id = entry["kind"] as? String
        val kind = id?.let { GateKind.fromId(it) }
            ?: throw HqcException("compuerta desconocida: '$id'")
        val gate = Gate(kind, ints(entry["targets"]), ints(entry["controls"]),
            doubles(entry["angles"]))
        if (gate.angles.size != kind.angleCount) {
            throw HqcException("la compuerta ${kind.id} necesita ${kind.angleCount} ángulo(s)")
        }
        placed.add(PlacedGate(gate,
            (entry["column"] as? Double)?.toInt() ?: 0,
            (entry["row"] as? Double)?.toInt() ?: 0))
    }

    val measurements = mutableListOf<QubitMeasurement>()
    for (raw in (body["measurements"] as? List<*> ?: emptyList<Any?>())) {
        val entry = raw as? Map<*, *> ?: throw HqcException("cada medición debe ser un objeto")
        val qs = ints(entry["qubits"])
        val cs = if (entry.containsKey("clbits")) ints(entry["clbits"]) else qs
        if (qs.size != cs.size) {
            throw HqcException("una medición tiene distinto número de cúbits y de bits")
        }
        measurements.add(QubitMeasurement(qs, cs))
    }

    // clbits ausente vale lo mismo que qubits; clbits 0 es cero de verdad.
    val clbits = (body["clbits"] as? Double)?.toInt() ?: qubits
    val circuit = QuantumCircuit.restoring(
        qubits, clbits, placed, measurements, body["name"] as? String
    )

    var run: RunOptions? = null
    (document["run"] as? Map<*, *>)?.let { raw ->
        run = RunOptions(
            shots = (raw["shots"] as? Double)?.toInt() ?: 1024,
            basis = raw["basis"] as? String ?: "Z",
            method = raw["method"] as? String ?: "auto",
            priority = raw["priority"] as? String ?: "normal",
            service = raw["service"] as? String,
            seed = (raw["seed"] as? Double)?.toInt(),
            workspaceId = raw["workspace"] as? String,
        )
    }

    var noise: NoiseModel? = null
    (document["noise"] as? Map<*, *>)?.let { raw ->
        fun ch(key: String) = (raw[key] as? Double) ?: 0.0
        noise = NoiseModel(ch("depolarizing1"), ch("depolarizing2"), ch("dephasing"),
            ch("damping"), ch("readout"))
    }

    val meta = LinkedHashMap<String, String>()
    (document["meta"] as? Map<*, *>)?.forEach { (k, v) ->
        if (k is String && v is String) meta[k] = v
    }

    return HqcDocument(circuit, run, noise, meta)
}
