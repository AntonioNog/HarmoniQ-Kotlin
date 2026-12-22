package harmoniq

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * Un circuito cuántico. El centro del lenguaje.
 *
 * La forma más corta de escribir uno:
 * ```
 * val c = QuantumCircuit(2).h(0).cx(0, 1).measureAll()
 * ```
 */
class QuantumCircuit(
    qubits: Int,
    clbits: Int? = null,
    val name: String? = null,
) {
    val qubitCount: Int = qubits
    var clbitCount: Int = clbits ?: qubits
        private set

    private val placed = mutableListOf<PlacedGate>()
    private val measured = mutableListOf<QubitMeasurement>()
    private val nextColumn: IntArray

    init {
        if (qubits <= 0) throw EmptyCircuit()
        nextColumn = IntArray(qubits)
    }

    val placedGates: List<PlacedGate> get() = placed
    val measurements: List<QubitMeasurement> get() = measured

    // --- Propiedades derivadas ---------------------------------------------

    val gates: List<Gate> get() = placed.map { it.gate }

    val depth: Int get() = nextColumn.maxOrNull() ?: 0

    val hasMeasurements: Boolean get() = measured.isNotEmpty()

    /** (compuertas de un cúbit, compuertas de varios). */
    val gateCounts: Pair<Int, Int>
        get() {
            var single = 0
            var multi = 0
            for (p in placed) {
                if (p.gate.kind.isStructural) continue
                if (p.gate.qubits.size <= 1) single++ else multi++
            }
            return single to multi
        }

    // --- Aplicación ---------------------------------------------------------

    /** Aplica una compuerta ya construida. Toda la API pasa por aquí. */
    fun apply(gate: Gate): QuantumCircuit {
        for (q in gate.qubits) {
            if (q !in 0 until qubitCount) {
                throw IndexOutOfBoundsException("Cúbit $q fuera de rango (0..${qubitCount - 1})")
            }
        }
        val involved = gate.qubits.ifEmpty { (0 until qubitCount).toList() }
        val column = involved.maxOf { nextColumn[it] }
        for (q in involved) nextColumn[q] = column + 1
        placed.add(PlacedGate(gate, column, involved.min()))
        return this
    }

    private fun apply(
        kind: GateKind,
        targets: List<Int>,
        controls: List<Int> = emptyList(),
        angles: List<Double> = emptyList(),
    ): QuantumCircuit = apply(Gate(kind, targets, controls, angles))

    // --- Un cúbit ------------------------------------------------------------

    fun i(q: Int) = apply(GateKind.I, listOf(q))
    /** Identidad, con el nombre que usa el compositor. */
    fun id(q: Int) = i(q)
    fun x(q: Int) = apply(GateKind.X, listOf(q))
    fun y(q: Int) = apply(GateKind.Y, listOf(q))
    fun z(q: Int) = apply(GateKind.Z, listOf(q))
    fun h(q: Int) = apply(GateKind.H, listOf(q))
    fun s(q: Int) = apply(GateKind.S, listOf(q))
    fun sdg(q: Int) = apply(GateKind.SDG, listOf(q))
    fun t(q: Int) = apply(GateKind.T, listOf(q))
    fun tdg(q: Int) = apply(GateKind.TDG, listOf(q))
    fun sx(q: Int) = apply(GateKind.SX, listOf(q))
    fun sxdg(q: Int) = apply(GateKind.SXDG, listOf(q))

    fun rx(q: Int, theta: Double) = apply(GateKind.RX, listOf(q), angles = listOf(theta))
    fun ry(q: Int, theta: Double) = apply(GateKind.RY, listOf(q), angles = listOf(theta))
    fun rz(q: Int, theta: Double) = apply(GateKind.RZ, listOf(q), angles = listOf(theta))
    fun phase(q: Int, lam: Double) = apply(GateKind.P, listOf(q), angles = listOf(lam))

    /** Nombre corto de `phase`. */
    fun p(q: Int, lam: Double) = phase(q, lam)

    fun u(q: Int, theta: Double, phi: Double, lam: Double) =
        apply(GateKind.U, listOf(q), angles = listOf(theta, phi, lam))

    /** Superposición uniforme en una línea. */
    fun hAll(): QuantumCircuit {
        for (q in 0 until qubitCount) h(q)
        return this
    }

    // --- Varios cúbits --------------------------------------------------------

    fun cx(control: Int, target: Int) =
        apply(GateKind.CX, listOf(target), controls = listOf(control))

    fun cz(control: Int, target: Int) =
        apply(GateKind.Z, listOf(target), controls = listOf(control))

    fun swap(a: Int, b: Int) = apply(GateKind.SWAP, listOf(a, b))

    fun rxx(a: Int, b: Int, theta: Double) =
        apply(GateKind.RXX, listOf(a, b), angles = listOf(theta))

    fun rzz(a: Int, b: Int, theta: Double) =
        apply(GateKind.RZZ, listOf(a, b), angles = listOf(theta))

    fun ccx(c1: Int, c2: Int, target: Int) =
        apply(GateKind.CCX, listOf(target), controls = listOf(c1, c2))

    fun cphase(control: Int, target: Int, lam: Double) =
        apply(GateKind.P, listOf(target), controls = listOf(control), angles = listOf(lam))

    /** Nombre corto de `cphase`. */
    fun cp(control: Int, target: Int, lam: Double) = cphase(control, target, lam)

    /** Aplica `y` a `target` solo si `control` vale 1. */
    fun cy(control: Int, target: Int) =
        apply(GateKind.Y, listOf(target), controls = listOf(control))

    /** Pone `target` en superposición solo si `control` vale 1. */
    fun ch(control: Int, target: Int) =
        apply(GateKind.H, listOf(target), controls = listOf(control))

    /** Media inversión controlada: dos seguidas equivalen a una `cx`. */
    fun csx(control: Int, target: Int) =
        apply(GateKind.SX, listOf(target), controls = listOf(control))

    /** Gira `target` alrededor de X solo si `control` vale 1. */
    fun crx(control: Int, target: Int, theta: Double) =
        apply(GateKind.RX, listOf(target), controls = listOf(control), angles = listOf(theta))

    /** Gira `target` alrededor de Y solo si `control` vale 1. */
    fun cry(control: Int, target: Int, theta: Double) =
        apply(GateKind.RY, listOf(target), controls = listOf(control), angles = listOf(theta))

    /** Gira `target` alrededor de Z solo si `control` vale 1. */
    fun crz(control: Int, target: Int, theta: Double) =
        apply(GateKind.RZ, listOf(target), controls = listOf(control), angles = listOf(theta))

    /** Cambia el signo solo cuando los tres cúbits valen 1. */
    fun ccz(c1: Int, c2: Int, target: Int) =
        apply(GateKind.Z, listOf(target), controls = listOf(c1, c2))

    /** Fredkin: intercambia `a` y `b` solo si `control` vale 1. */
    fun cswap(control: Int, a: Int, b: Int) =
        apply(GateKind.SWAP, listOf(a, b), controls = listOf(control))

    /** Rotación conjunta YY: con `rxx` y `rzz` arma la interacción de Heisenberg. */
    fun ryy(a: Int, b: Int, theta: Double) =
        apply(GateKind.RYY, listOf(a, b), angles = listOf(theta))

    /** Gira `b` alrededor de X en un sentido u otro según el valor de `a`. */
    fun rzx(a: Int, b: Int, theta: Double) =
        apply(GateKind.RZX, listOf(a, b), angles = listOf(theta))

    /** Intercambia dos cúbits y suma una fase i cuando son distintos. */
    fun iswap(a: Int, b: Int) = apply(GateKind.ISWAP, listOf(a, b))

    /** Resonancia cruzada con eco: una `cx` salvo giros de un cúbit. */
    fun ecr(a: Int, b: Int) = apply(GateKind.ECR, listOf(a, b))

    /** Toffoli con fases relativas: usa menos compuertas de dos cúbits. */
    fun rccx(c1: Int, c2: Int, target: Int) =
        apply(GateKind.RCCX, listOf(target), controls = listOf(c1, c2))

    /** La versión de `rccx` con tres controles. */
    fun rc3x(c1: Int, c2: Int, c3: Int, target: Int) =
        apply(GateKind.RC3X, listOf(target), controls = listOf(c1, c2, c3))

    fun controlled(
        kind: GateKind,
        controls: List<Int>,
        target: Int,
        angles: List<Double> = emptyList(),
    ) = apply(kind, listOf(target), controls, angles)

    // --- Estructura y medición ------------------------------------------------

    fun barrier() = apply(GateKind.BARRIER, emptyList())

    fun reset(q: Int) = apply(GateKind.RESET, listOf(q))

    fun measure(qubit: Int, into: Int): QuantumCircuit {
        if (qubit !in 0 until qubitCount) {
            throw IndexOutOfBoundsException("Cúbit $qubit fuera de rango")
        }
        if (into < 0) throw IndexOutOfBoundsException("El bit clásico no puede ser negativo")
        measured.add(QubitMeasurement(listOf(qubit), listOf(into)))
        clbitCount = max(clbitCount, into + 1)
        return this
    }

    /** Mide todos los cúbits en el bit clásico del mismo índice. */
    fun measureAll(): QuantumCircuit {
        val indices = (0 until qubitCount).toList()
        measured.add(QubitMeasurement(indices, indices))
        clbitCount = max(clbitCount, qubitCount)
        return this
    }

    // --- Composición ----------------------------------------------------------

    /** Añade otro circuito al final, opcionalmente remapeando sus cúbits. */
    fun append(other: QuantumCircuit, on: List<Int>? = null): QuantumCircuit {
        val mapping = on ?: (0 until other.qubitCount).toList()
        if (mapping.size < other.qubitCount) {
            throw IndexOutOfBoundsException("El mapeo necesita ${other.qubitCount} cúbits")
        }
        for (p in other.placed) {
            val g = p.gate
            apply(Gate(g.kind, g.targets.map { mapping[it] }, g.controls.map { mapping[it] }, g.angles))
        }
        for (m in other.measured) {
            measured.add(QubitMeasurement(m.qubits.map { mapping[it] }, m.classicalBits))
            clbitCount = max(clbitCount, m.classicalBits.max() + 1)
        }
        return this
    }

    /** Revisa el circuito antes de enviarlo a ejecutar. */
    fun validate() {
        if (qubitCount <= 0) throw EmptyCircuit()
        for (p in placed) {
            val g = p.gate
            val expected = g.kind.targetCount
            if (expected != null && g.targets.size != expected) {
                throw WrongTargetCount(g.kind, expected, g.targets.size)
            }
            if (g.kind.angleCount != g.angles.size) {
                throw WrongAngleCount(g.kind, g.kind.angleCount, g.angles.size)
            }
            if (g.qubits.toSet().size != g.qubits.size) throw RepeatedQubit(g.kind)
        }
    }

    // --- Presentación ---------------------------------------------------------

    /** Dibujo ASCII del circuito. */
    fun diagram(): String {
        val columns = max(depth, 1)
        val cell = 5
        val rows = List(qubitCount) { MutableList(columns * cell) { '─' } }

        fun write(text: String, row: MutableList<Char>, start: Int) {
            val chars = text.take(cell - 1)
            val offset = max((cell - chars.length) / 2, 0)
            for ((i, ch) in chars.withIndex()) {
                if (start + offset + i < row.size) row[start + offset + i] = ch
            }
        }

        for (p in placed) {
            val gate = p.gate
            if (gate.kind.isStructural && gate.kind != GateKind.BARRIER) continue
            val start = p.column * cell
            val involved = gate.qubits.ifEmpty { (0 until qubitCount).toList() }
            if (gate.kind == GateKind.BARRIER) {
                for (r in involved) rows[r][start + 2] = '┊'
                continue
            }
            for (control in gate.controls) write("●", rows[control], start)
            val symbol = when (gate.kind) {
                GateKind.CX, GateKind.CCX -> "X"
                GateKind.SWAP -> "x"
                GateKind.I -> "I"
                else -> gate.kind.id.uppercase()
            }
            for (target in gate.targets) write(symbol, rows[target], start)
            val low = involved.min()
            val high = involved.max()
            for (r in low + 1 until high) {
                if (r !in involved) rows[r][start + 2] = '│'
            }
        }

        val width = (qubitCount - 1).toString().length
        val lines = rows.mapIndexed { i, chars ->
            "q${i.toString().padEnd(width)} ├" + chars.joinToString("") + "┤"
        }.toMutableList()
        if (hasMeasurements) {
            val all = measured.flatMap { it.qubits }.toSortedSet()
            lines.add("meas: " + all.joinToString(","))
        }
        return lines.joinToString("\n")
    }

    override fun toString(): String = diagram()

    fun describe(): String =
        "<QuantumCircuit ${name ?: "sin nombre"} $qubitCount cúbits, ${placed.size} compuertas>"

    companion object {
        /** Reconstruye conservando la posición de cada compuerta en la rejilla. */
        fun restoring(
            qubits: Int,
            clbits: Int,
            placedGates: List<PlacedGate>,
            measurements: List<QubitMeasurement> = emptyList(),
            name: String? = null,
        ): QuantumCircuit {
            val circuit = QuantumCircuit(qubits, clbits, name)
            circuit.placed.addAll(placedGates)
            circuit.measured.addAll(measurements)
            for (p in circuit.placed) {
                val involved = p.gate.qubits.ifEmpty { (0 until qubits).toList() }
                for (q in involved) {
                    if (q in 0 until qubits) {
                        circuit.nextColumn[q] = max(circuit.nextColumn[q], p.column + 1)
                    }
                }
            }
            for (m in circuit.measured) {
                circuit.clbitCount = max(circuit.clbitCount, m.classicalBits.max() + 1)
            }
            return circuit
        }

        /** Par de Bell: 50% 00, 50% 11. */
        fun bell(): QuantumCircuit =
            QuantumCircuit(2, name = "Bell").h(0).cx(0, 1).measureAll()

        fun ghz(qubits: Int): QuantumCircuit {
            require(qubits >= 2) { "GHZ necesita al menos 2 cúbits" }
            val c = QuantumCircuit(qubits, name = "GHZ-$qubits").h(0)
            for (q in 1 until qubits) c.cx(q - 1, q)
            return c.measureAll()
        }

        fun uniform(qubits: Int): QuantumCircuit =
            QuantumCircuit(qubits, name = "Uniforme-$qubits").hAll().measureAll()

        fun qft(qubits: Int, swaps: Boolean = true): QuantumCircuit {
            val c = QuantumCircuit(qubits, name = "QFT-$qubits")
            for (j in 0 until qubits) {
                c.h(j)
                for (k in j + 1 until qubits) {
                    c.cphase(k, j, PI / Math.pow(2.0, (k - j).toDouble()))
                }
            }
            if (swaps) {
                for (j in 0 until qubits / 2) c.swap(j, qubits - 1 - j)
            }
            return c
        }

        fun rotation(theta: Double): QuantumCircuit =
            QuantumCircuit(1, name = "RY").ry(0, theta).measureAll()
    }
}
