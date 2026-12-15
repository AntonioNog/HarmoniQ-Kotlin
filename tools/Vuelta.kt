import harmoniq.*

fun main() {
    var fallos = 0
    for ((nombre, c, extra) in corpus()) {
        val (run, noise, meta) = extra
        val texto = toHqc(c, run, noise, meta)
        val json = toHqcJson(c, run, noise, meta)
        val d1 = fromHqc(texto)
        val d2 = fromHqcJson(json)
        val t2 = toHqc(d1.circuit, d1.run, d1.noise, d1.meta)
        val j2 = toHqcJson(d2.circuit, d2.run, d2.noise, d2.meta)
        val okT = t2 == texto
        val okJ = j2 == json
        if (!okT || !okJ) fallos++
        println("  ${nombre.padEnd(12)} texto=${if (okT) "ok" else "DIFIERE"}  json=${if (okJ) "ok" else "DIFIERE"}")
    }
    println("fallos de ida y vuelta: $fallos")

    println()
    println("=== clbits 0: ausente vale qubits, cero es cero ===")
    val cero = QuantumCircuit(3, 0, name = "SinClasicos").h(0).cx(0, 1)
    val t = toHqc(cero)
    println("  escribe: " + t.lines()[1])
    println("  relee clbits = ${fromHqc(t).circuit.clbitCount}  (esperado 0)")
    println("  ida y vuelta: ${toHqc(fromHqc(t).circuit) == t}")
    val sinLinea = "harmoniq 1\ncircuit qubits 3\n\nh       q0 @0,0\n"
    println("  'circuit qubits 3' sin clbits -> clbits = ${fromHqc(sinLinea).circuit.clbitCount}  (esperado 3)")
    val j = toHqcJson(cero)
    println("  JSON relee clbits = ${fromHqcJson(j).circuit.clbitCount}  (esperado 0)")
}
