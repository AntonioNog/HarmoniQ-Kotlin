import harmoniq.*
import kotlin.math.PI

fun main() {
    val sim = LocalSimulator(seed = 42)
    val casos = listOf(
        "bell" to QuantumCircuit.bell(),
        "ghz4" to QuantumCircuit.ghz(4),
        "uniform3" to QuantumCircuit.uniform(3),
        "rot0.7" to QuantumCircuit.rotation(0.7),
        "qft3" to QuantumCircuit.qft(3).measureAll(),
    )
    for ((nombre, c) in casos) {
        val r = sim.run(c, shots = 2000)
        val s = r.counts.ranked.joinToString(" ") { "${it.first}:${it.second}" }
        println("$nombre | $s")
    }
    // Vector de estado, para contrastar amplitudes con Python
    val sv = sim.statevector(QuantumCircuit.ghz(3))
    println("ghz3 probs | " + sv.probabilities.joinToString(" ") { String.format(java.util.Locale.ROOT, "%.12f", it) })
    val b = sv.bloch(0)
    println("ghz3 bloch0 | " + String.format(java.util.Locale.ROOT, "%.12f %.12f %.12f", b.first, b.second, b.third))
}
