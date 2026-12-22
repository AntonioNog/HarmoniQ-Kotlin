package harmoniq

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Puente de interoperabilidad: exportación a OpenQASM 2.0.
 *
 * El formato nativo de HarmoniQ es HQC (ver Hqc.kt y HQC.md), que no pierde
 * nada: rejilla, ruido, configuración de ejecución y el vocabulario completo
 * de la plataforma. OpenQASM 2.0 no puede cargar nada de eso y rechaza varias
 * compuertas, pero lo lee todo el ecosistema, así que este puente se mantiene
 * para llevar circuitos a Qiskit, Cirq o tket. Es solo de salida.
 */
private fun formatAngleQasm(value: Double): String {
    if (value == 0.0) return "0"
    val ratio = value / PI
    for (denominator in doubleArrayOf(1.0, 2.0, 4.0, 8.0, 16.0)) {
        val scaled = ratio * denominator
        if (abs(Math.round(scaled).toDouble() - scaled) < 1e-9) {
            val numerator = scaled.roundToInt()
            if (numerator == 0) return "0"
            val head = when (numerator) {
                1 -> "pi"
                -1 -> "-pi"
                else -> "$numerator*pi"
            }
            return if (denominator == 1.0) head else "$head/${denominator.toInt()}"
        }
    }
    return formatG(value, 10)
}

private fun qasmLine(gate: Gate, qreg: String): String {
    fun ref(q: Int) = "$qreg[$q]"
    fun args(angles: List<Double>) =
        if (angles.isNotEmpty()) "(" + angles.joinToString(",") { formatAngleQasm(it) } + ")" else ""

    if (gate.kind == GateKind.BARRIER) {
        return if (gate.targets.isEmpty()) "barrier $qreg;"
        else "barrier " + gate.targets.joinToString(",") { ref(it) } + ";"
    }
    if (gate.kind == GateKind.RESET && gate.targets.isNotEmpty()) {
        return "reset ${ref(gate.targets[0])};"
    }
    if (gate.kind.isStructural) throw UnsupportedInQASM(gate.kind)

    val targets = gate.targets.joinToString(",") { ref(it) }

    if (gate.controls.isEmpty()) {
        val name = if (gate.kind == GateKind.I) "id" else gate.kind.id
        return "$name${args(gate.angles)} $targets;"
    }

    if (gate.controls.size == 1) {
        val control = ref(gate.controls[0])
        val mapping = mapOf(
            GateKind.X to "cx", GateKind.CX to "cx", GateKind.Z to "cz",
            GateKind.Y to "cy", GateKind.H to "ch",
        )
        mapping[gate.kind]?.let { return "$it $control,$targets;" }
        if (gate.kind == GateKind.P) return "cu1${args(gate.angles)} $control,$targets;"
        if (gate.kind == GateKind.RZ) return "crz${args(gate.angles)} $control,$targets;"
        throw UnsupportedInQASM(gate.kind)
    }

    if (gate.controls.size == 2 && (gate.kind == GateKind.X || gate.kind == GateKind.CCX)) {
        return "ccx " + gate.controls.joinToString(",") { ref(it) } + ",$targets;"
    }

    throw UnsupportedInQASM(gate.kind)
}

private fun qasmLines(gate: Gate, qreg: String): List<String> {
    val parts = gate.expandForQasm()
    return if (parts.size == 1) listOf(qasmLine(gate, qreg))
    else parts.flatMap { qasmLines(it, qreg) }
}

/** Exporta el circuito a OpenQASM 2.0. */
fun toOpenQasm(circuit: QuantumCircuit, qreg: String = "q", creg: String = "c"): String {
    val lines = mutableListOf(
        "OPENQASM 2.0;", "include \"qelib1.inc\";",
        "qreg $qreg[${circuit.qubitCount}];",
    )
    if (circuit.clbitCount > 0) lines.add("creg $creg[${circuit.clbitCount}];")
    for (placed in circuit.placedGates) lines.addAll(qasmLines(placed.gate, qreg))
    for (m in circuit.measurements) {
        for ((qubit, bit) in m.qubits.zip(m.classicalBits)) {
            lines.add("measure $qreg[$qubit] -> $creg[$bit];")
        }
    }
    return lines.joinToString("\n") + "\n"
}
