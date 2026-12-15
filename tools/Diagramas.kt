import harmoniq.QuantumCircuit

fun main() {
    val cs = listOf(
        "bell" to QuantumCircuit.bell(),
        "ghz4" to QuantumCircuit.ghz(4),
        "uniform3" to QuantumCircuit.uniform(3),
        "qft4" to QuantumCircuit.qft(4),
        "rotation" to QuantumCircuit.rotation(0.7),
    )
    for ((nombre, c) in cs) {
        println("### $nombre")
        println(c.diagram())
        println("depth=${c.depth} counts=${c.gateCounts} clbits=${c.clbitCount}")
    }
}
