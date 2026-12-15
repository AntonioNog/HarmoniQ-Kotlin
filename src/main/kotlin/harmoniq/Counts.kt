package harmoniq

import java.util.Locale
import kotlin.math.ln

/**
 * Conteos de medición con el análisis ya incluido.
 *
 * Las claves son las cadenas de bits tal como las devuelve el motor; el
 * índice 0 es el carácter de más a la izquierda.
 */
class Counts(values: Map<String, Int> = emptyMap()) : Map<String, Int> {

    private val data: Map<String, Int> = LinkedHashMap(values)

    // --- Map ------------------------------------------------------------

    override val entries: Set<Map.Entry<String, Int>> get() = data.entries
    override val keys: Set<String> get() = data.keys
    override val size: Int get() = data.size
    override val values: Collection<Int> get() = data.values
    override fun containsKey(key: String): Boolean = data.containsKey(key)
    override fun containsValue(value: Int): Boolean = data.containsValue(value)
    override fun isEmpty(): Boolean = data.isEmpty()

    /** Cero para un resultado que no se observó, no nulo. */
    override fun get(key: String): Int = data[key] ?: 0

    override fun equals(other: Any?): Boolean = when (other) {
        is Counts -> data == other.data
        is Map<*, *> -> data == other
        else -> false
    }

    override fun hashCode(): Int = data.hashCode()

    // --- Básicos -------------------------------------------------------------

    val valuesMap: Map<String, Int> get() = LinkedHashMap(data)

    val total: Int get() = data.values.sum()

    val outcomes: List<String> get() = data.keys.toList()

    val width: Int get() = data.keys.maxOfOrNull { it.length } ?: 0

    val probabilities: Map<String, Double>
        get() {
            val t = total
            if (t == 0) return emptyMap()
            return data.mapValues { it.value.toDouble() / t }
        }

    fun probability(outcome: String): Double {
        val t = total
        return if (t != 0) get(outcome).toDouble() / t else 0.0
    }

    val mostLikely: String?
        get() = data.keys.sorted().maxByOrNull { data.getValue(it) }

    /** Resultados ordenados de mayor a menor frecuencia. */
    val ranked: List<Triple<String, Int, Double>>
        get() {
            val t = maxOf(total, 1)
            return data.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key })
                .map { Triple(it.key, it.value, it.value.toDouble() / t) }
        }

    // --- Análisis --------------------------------------------------------------

    fun bit(index: Int, outcome: String): Int? {
        if (index !in outcome.indices) return null
        return when (outcome[index]) {
            '1' -> 1
            '0' -> 0
            else -> null
        }
    }

    /** Conteos reducidos a un subconjunto de posiciones de bit. */
    fun marginal(keeping: List<Int>): Counts {
        val reduced = LinkedHashMap<String, Int>()
        for ((outcome, count) in data) {
            if (keeping.any { it !in outcome.indices }) continue
            val key = keeping.map { outcome[it] }.joinToString("")
            reduced[key] = (reduced[key] ?: 0) + count
        }
        return Counts(reduced)
    }

    /** Valor esperado de Z: +1 para |0>, -1 para |1>. */
    fun expectationZ(bitIndex: Int): Double {
        val t = total
        if (t == 0) return 0.0
        var acc = 0.0
        for ((outcome, count) in data) {
            val value = bit(bitIndex, outcome) ?: continue
            acc += count * if (value == 0) 1 else -1
        }
        return acc / t
    }

    /** +1 si el número de unos es par, -1 si es impar. */
    val parity: Double
        get() {
            val t = total
            if (t == 0) return 0.0
            var acc = 0.0
            for ((outcome, count) in data) {
                acc += count * if (outcome.count { it == '1' } % 2 == 0) 1 else -1
            }
            return acc / t
        }

    /** Entropía de Shannon, en bits. */
    val entropy: Double
        get() = -probabilities.values.filter { it > 0 }.sumOf { it * (ln(it) / ln(2.0)) }

    // --- Presentación -----------------------------------------------------------

    fun histogram(width: Int = 32): String {
        if (data.isEmpty()) return "(sin resultados)"
        val rows = ranked
        val labelWidth = rows.maxOf { it.first.length }
        val peak = if (rows[0].third != 0.0) rows[0].third else 1.0
        return rows.joinToString("\n") { (outcome, count, probability) ->
            val filled = ((probability / peak) * width).toInt()
            val bar = "█".repeat(maxOf(filled, if (count != 0) 1 else 0))
            val pct = String.format(Locale.ROOT, "%5.1f", probability * 100)
            "${outcome.padEnd(labelWidth)} │$bar $pct% ($count)"
        }
    }

    override fun toString(): String = histogram()

    fun describe(): String = "Counts($data)"
}
