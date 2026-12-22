package harmoniq

import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private val INV_ROOT2 = 1.0 / sqrt(2.0)

/**
 * Generador reproducible mulberry32: mismo `seed`, mismos conteos.
 *
 * Es el mismo generador que usan los puertos de JavaScript y C++, bit a bit,
 * para que la misma semilla dé los mismos resultados en los tres.
 */
class Mulberry32(seed: Int) {
    private var state: Int = seed

    operator fun invoke(): Double {
        state += 0x6D2B79F5.toInt()
        val a = state
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL).toDouble() / 4294967296.0
    }
}

fun label(index: Int, width: Int): String {
    val out = CharArray(width) { '0' }
    for (i in 0 until width) {
        if (index and (1 shl (width - 1 - i)) != 0) out[i] = '1'
    }
    return String(out)
}

/** Matriz 2x2 compleja, en orden [re00,im00,re01,im01,re10,im10,re11,im11]. */
internal typealias M2 = DoubleArray

private fun m2(
    r00: Double, i00: Double, r01: Double, i01: Double,
    r10: Double, i10: Double, r11: Double, i11: Double,
): M2 = doubleArrayOf(r00, i00, r01, i01, r10, i10, r11, i11)

private val GATE_X = m2(0.0, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 0.0)
private val GATE_H = m2(INV_ROOT2, 0.0, INV_ROOT2, 0.0, INV_ROOT2, 0.0, -INV_ROOT2, 0.0)
private val GATE_SDG = m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, -1.0)

/** Matriz 2x2 de una compuerta de un cúbit; null si no es de un cúbit. */
internal fun gateMatrix(gate: Gate): M2? = when (gate.kind) {
    GateKind.I -> m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
    GateKind.X -> GATE_X
    GateKind.Y -> m2(0.0, 0.0, 0.0, -1.0, 0.0, 1.0, 0.0, 0.0)
    GateKind.Z -> m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, -1.0, 0.0)
    GateKind.H -> GATE_H
    GateKind.S -> m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0)
    GateKind.SDG -> GATE_SDG
    GateKind.T -> m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, cos(Math.PI / 4), sin(Math.PI / 4))
    GateKind.TDG -> m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, cos(-Math.PI / 4), sin(-Math.PI / 4))
    GateKind.SX -> m2(0.5, 0.5, 0.5, -0.5, 0.5, -0.5, 0.5, 0.5)
    GateKind.SXDG -> m2(0.5, -0.5, 0.5, 0.5, 0.5, 0.5, 0.5, -0.5)
    GateKind.RX -> {
        val t = gate.angle!!
        m2(cos(t / 2), 0.0, 0.0, -sin(t / 2), 0.0, -sin(t / 2), cos(t / 2), 0.0)
    }
    GateKind.RY -> {
        val t = gate.angle!!
        m2(cos(t / 2), 0.0, -sin(t / 2), 0.0, sin(t / 2), 0.0, cos(t / 2), 0.0)
    }
    GateKind.RZ -> {
        val t = gate.angle!!
        m2(cos(-t / 2), sin(-t / 2), 0.0, 0.0, 0.0, 0.0, cos(t / 2), sin(t / 2))
    }
    GateKind.P -> {
        val l = gate.angle!!
        m2(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, cos(l), sin(l))
    }
    GateKind.U -> {
        val (theta, phi, lam) = Triple(gate.angles[0], gate.angles[1], gate.angles[2])
        val c = cos(theta / 2)
        val s = sin(theta / 2)
        m2(c, 0.0,
            -cos(lam) * s, -sin(lam) * s,
            cos(phi) * s, sin(phi) * s,
            cos(phi + lam) * c, sin(phi + lam) * c)
    }
    else -> null
}

private fun bitMask(n: Int, qubit: Int): Int = 1 shl (n - 1 - qubit)

/** Estado puro. El cúbit 0 es el carácter de más a la izquierda. */
class Statevector(val re: DoubleArray, val im: DoubleArray, val qubitCount: Int) {

    val probabilities: DoubleArray
        get() = DoubleArray(re.size) { re[it] * re[it] + im[it] * im[it] }

    fun amplitude(basisState: String): Pair<Double, Double>? {
        if (basisState.length != qubitCount) return null
        val index = basisState.toInt(2)
        return re[index] to im[index]
    }

    fun probability(basisState: String): Double {
        val a = amplitude(basisState) ?: return 0.0
        return a.first * a.first + a.second * a.second
    }

    fun probabilityOfOne(qubit: Int): Double {
        val mask = bitMask(qubitCount, qubit)
        var acc = 0.0
        for (i in re.indices) if (i and mask != 0) acc += re[i] * re[i] + im[i] * im[i]
        return acc
    }

    /** Vector de Bloch; su longitud menor que 1 señala entrelazamiento. */
    fun bloch(qubit: Int): Triple<Double, Double, Double> {
        val mask = bitMask(qubitCount, qubit)
        var r01re = 0.0
        var r01im = 0.0
        var p0 = 0.0
        var p1 = 0.0
        for (i in re.indices) {
            if (i and mask != 0) continue
            val j = i or mask
            // a0 * conj(a1)
            r01re += re[i] * re[j] + im[i] * im[j]
            r01im += im[i] * re[j] - re[i] * im[j]
            p0 += re[i] * re[i] + im[i] * im[i]
            p1 += re[j] * re[j] + im[j] * im[j]
        }
        return Triple(2 * r01re, -2 * r01im, p0 - p1)
    }

    val norm: Double get() = probabilities.sum()

    fun significantAmplitudes(threshold: Double = 1e-9): Map<String, Pair<Double, Double>> {
        val out = LinkedHashMap<String, Pair<Double, Double>>()
        for (i in re.indices) {
            if (re[i] * re[i] + im[i] * im[i] > threshold) {
                out[label(i, qubitCount)] = re[i] to im[i]
            }
        }
        return out
    }

    override fun toString(): String {
        val items = significantAmplitudes(1e-10).toSortedMap()
        if (items.isEmpty()) return "(estado vacío)"
        return items.entries.joinToString("\n") { (k, v) ->
            String.format(Locale.ROOT, "|%s⟩  %.4f%+.4fi", k, v.first, v.second)
        }
    }
}

/** Estado posiblemente mezclado. */
class DensityMatrix(val re: DoubleArray, val im: DoubleArray, val qubitCount: Int) {

    val dimension: Int get() = 1 shl qubitCount

    val probabilities: DoubleArray
        get() = DoubleArray(dimension) { re[it * dimension + it] }

    fun probability(basisState: String): Double {
        if (basisState.length != qubitCount) return 0.0
        val i = basisState.toInt(2)
        return re[i * dimension + i]
    }

    val trace: Double get() = probabilities.sum()

    /** tr(rho^2): 1 en un estado puro, menos con ruido. */
    val purity: Double get() = re.indices.sumOf { re[it] * re[it] + im[it] * im[it] }

    fun isPure(tolerance: Double = 1e-9): Boolean = abs(purity - 1) < tolerance

    fun probabilityOfOne(qubit: Int): Double {
        val mask = bitMask(qubitCount, qubit)
        var acc = 0.0
        for (i in 0 until dimension) if (i and mask != 0) acc += re[i * dimension + i]
        return acc
    }

    fun bloch(qubit: Int): Triple<Double, Double, Double> {
        val mask = bitMask(qubitCount, qubit)
        var r00 = 0.0
        var r11 = 0.0
        var r01re = 0.0
        var r01im = 0.0
        for (i in 0 until dimension) {
            if (i and mask != 0) continue
            val j = i or mask
            r00 += re[i * dimension + i]
            r11 += re[j * dimension + j]
            r01re += re[i * dimension + j]
            r01im += im[i * dimension + j]
        }
        return Triple(2 * r01re, -2 * r01im, r00 - r11)
    }

    override fun toString(): String {
        val head = String.format(Locale.ROOT, "pureza %.4f · traza %.4f", purity, trace)
        val rows = probabilities.withIndex().filter { it.value > 1e-9 }.map { (i, p) ->
            String.format(Locale.ROOT, "|%s⟩  %.4f", label(i, qubitCount), p)
        }
        return (listOf(head) + rows).joinToString("\n")
    }
}

/**
 * Simulador en el dispositivo: sin red, sin credenciales y sin costo.
 *
 * Sin ruido evoluciona un vector de estado (hasta 22 cúbits). Con ruido
 * evoluciona una matriz de densidad, exacta pero limitada a 10 cúbits.
 */
class LocalSimulator(val seed: Int? = null) {

    companion object {
        const val MAX_QUBITS = 22
        const val MAX_NOISY_QUBITS = 10
    }

    // --- Estado -------------------------------------------------------------

    fun statevector(circuit: QuantumCircuit): Statevector {
        check(circuit, MAX_QUBITS)
        val (re, im) = evolveState(circuit)
        return Statevector(re, im, circuit.qubitCount)
    }

    fun densityMatrix(circuit: QuantumCircuit, noise: NoiseModel): DensityMatrix {
        check(circuit, MAX_NOISY_QUBITS)
        val (re, im) = evolveDensity(circuit, noise)
        return DensityMatrix(re, im, circuit.qubitCount)
    }

    private fun check(circuit: QuantumCircuit, limit: Int) {
        circuit.validate()
        if (circuit.qubitCount > limit) throw TooManyQubits(circuit.qubitCount, limit)
    }

    // --- Vector de estado ------------------------------------------------------

    /** Índices con el cúbit objetivo en 0 y todos los controles en 1. */
    private fun lowIndices(n: Int, target: Int, controls: List<Int>): IntArray {
        val mask = bitMask(n, target)
        var cmask = 0
        for (c in controls) cmask = cmask or bitMask(n, c)
        val out = ArrayList<Int>(1 shl (n - 1))
        for (i in 0 until (1 shl n)) {
            if (i and mask == 0 && (i and cmask) == cmask) out.add(i)
        }
        return out.toIntArray()
    }

    private fun applyState(
        re: DoubleArray, im: DoubleArray, m: M2, n: Int, target: Int,
        controls: List<Int> = emptyList(),
    ) {
        val mask = bitMask(n, target)
        for (i in lowIndices(n, target, controls)) {
            val j = i or mask
            val ar = re[i]; val ai = im[i]
            val br = re[j]; val bi = im[j]
            re[i] = m[0] * ar - m[1] * ai + m[2] * br - m[3] * bi
            im[i] = m[0] * ai + m[1] * ar + m[2] * bi + m[3] * br
            re[j] = m[4] * ar - m[5] * ai + m[6] * br - m[7] * bi
            im[j] = m[4] * ai + m[5] * ar + m[6] * bi + m[7] * br
        }
    }

    private fun swapState(re: DoubleArray, im: DoubleArray, n: Int, a: Int, b: Int) {
        val ma = bitMask(n, a)
        val mb = bitMask(n, b)
        for (i in re.indices) {
            if (i and ma != 0 && i and mb == 0) {
                val p = (i and ma.inv()) or mb
                val tr = re[i]; val ti = im[i]
                re[i] = re[p]; im[i] = im[p]
                re[p] = tr; im[p] = ti
            }
        }
    }

    private fun rzzState(re: DoubleArray, im: DoubleArray, n: Int, a: Int, b: Int, theta: Double) {
        val ma = bitMask(n, a)
        val mb = bitMask(n, b)
        for (i in re.indices) {
            val sa = if (i and ma != 0) -1.0 else 1.0
            val sb = if (i and mb != 0) -1.0 else 1.0
            val phi = -theta / 2 * sa * sb
            val c = cos(phi); val s = sin(phi)
            val r = re[i]; val m = im[i]
            re[i] = r * c - m * s
            im[i] = r * s + m * c
        }
    }

    private fun resetState(re: DoubleArray, im: DoubleArray, n: Int, qubit: Int) {
        val mask = bitMask(n, qubit)
        var p0 = 0.0
        for (i in re.indices) if (i and mask == 0) p0 += re[i] * re[i] + im[i] * im[i]
        if (p0 < 1e-12) {
            applyState(re, im, GATE_X, n, qubit)
            return
        }
        for (i in re.indices) if (i and mask != 0) { re[i] = 0.0; im[i] = 0.0 }
        val k = sqrt(p0)
        for (i in re.indices) { re[i] /= k; im[i] /= k }
    }

    private fun skip(kind: GateKind): Boolean = kind in setOf(
        GateKind.BARRIER, GateKind.PHASE_DISK, GateKind.Q,
        GateKind.MEASURE, GateKind.CONTROL, GateKind.CONDITIONAL,
    )

    private fun evolveState(circuit: QuantumCircuit): Pair<DoubleArray, DoubleArray> {
        val n = circuit.qubitCount
        val size = 1 shl n
        val re = DoubleArray(size)
        val im = DoubleArray(size)
        re[0] = 1.0

        for (gate in circuit.placedGates.flatMap { it.gate.expand() }) {
            when {
                skip(gate.kind) -> {}
                gate.kind == GateKind.RESET -> resetState(re, im, n, gate.targets[0])
                gate.kind == GateKind.SWAP -> swapState(re, im, n, gate.targets[0], gate.targets[1])
                gate.kind == GateKind.RZZ ->
                    rzzState(re, im, n, gate.targets[0], gate.targets[1], gate.angle!!)
                gate.kind == GateKind.RXX -> {
                    val a = gate.targets[0]
                    val b = gate.targets[1]
                    applyState(re, im, GATE_H, n, a)
                    applyState(re, im, GATE_H, n, b)
                    rzzState(re, im, n, a, b, gate.angle!!)
                    applyState(re, im, GATE_H, n, a)
                    applyState(re, im, GATE_H, n, b)
                }
                gate.kind == GateKind.CX || gate.kind == GateKind.CCX ->
                    applyState(re, im, GATE_X, n, gate.targets[0], gate.controls)
                else -> {
                    val m = gateMatrix(gate) ?: throw UnsupportedInSimulator(gate.kind)
                    applyState(re, im, m, n, gate.targets[0], gate.controls)
                }
            }
        }
        return re to im
    }

    // --- Matriz de densidad ------------------------------------------------------

    private fun applyDensity(
        re: DoubleArray, im: DoubleArray, m: M2, n: Int, target: Int,
        controls: List<Int> = emptyList(),
    ) {
        val dim = 1 shl n
        val mask = bitMask(n, target)
        val lows = lowIndices(n, target, controls)
        // Filas
        for (i in lows) {
            val j = i or mask
            for (col in 0 until dim) {
                val lr = re[i * dim + col]; val li = im[i * dim + col]
                val hr = re[j * dim + col]; val hi = im[j * dim + col]
                re[i * dim + col] = m[0] * lr - m[1] * li + m[2] * hr - m[3] * hi
                im[i * dim + col] = m[0] * li + m[1] * lr + m[2] * hi + m[3] * hr
                re[j * dim + col] = m[4] * lr - m[5] * li + m[6] * hr - m[7] * hi
                im[j * dim + col] = m[4] * li + m[5] * lr + m[6] * hi + m[7] * hr
            }
        }
        // Columnas, con la matriz conjugada
        for (i in lows) {
            val j = i or mask
            for (row in 0 until dim) {
                val lr = re[row * dim + i]; val li = im[row * dim + i]
                val hr = re[row * dim + j]; val hi = im[row * dim + j]
                re[row * dim + i] = lr * m[0] + li * m[1] + hr * m[2] + hi * m[3]
                im[row * dim + i] = li * m[0] - lr * m[1] + hi * m[2] - hr * m[3]
                re[row * dim + j] = lr * m[4] + li * m[5] + hr * m[6] + hi * m[7]
                im[row * dim + j] = li * m[4] - lr * m[5] + hi * m[6] - hr * m[7]
            }
        }
    }

    /** Aplica un canal de un cúbit en una sola pasada sobre sus bloques. */
    private inline fun transformBlocks(
        re: DoubleArray, im: DoubleArray, n: Int, qubit: Int,
        fn: (DoubleArray) -> Unit,
    ) {
        val dim = 1 shl n
        val mask = bitMask(n, qubit)
        val buf = DoubleArray(8)
        for (i in 0 until dim) {
            if (i and mask != 0) continue
            val ii = i or mask
            for (j in 0 until dim) {
                if (j and mask != 0) continue
                val jj = j or mask
                buf[0] = re[i * dim + j];   buf[1] = im[i * dim + j]
                buf[2] = re[i * dim + jj];  buf[3] = im[i * dim + jj]
                buf[4] = re[ii * dim + j];  buf[5] = im[ii * dim + j]
                buf[6] = re[ii * dim + jj]; buf[7] = im[ii * dim + jj]
                fn(buf)
                re[i * dim + j] = buf[0];   im[i * dim + j] = buf[1]
                re[i * dim + jj] = buf[2];  im[i * dim + jj] = buf[3]
                re[ii * dim + j] = buf[4];  im[ii * dim + j] = buf[5]
                re[ii * dim + jj] = buf[6]; im[ii * dim + jj] = buf[7]
            }
        }
    }

    private fun depolarizing(re: DoubleArray, im: DoubleArray, n: Int, qubit: Int, p: Double) {
        if (p <= 0) return
        val keep = 1 - 2 * p / 3
        val exchange = 2 * p / 3
        val coherence = 1 - 4 * p / 3
        transformBlocks(re, im, n, qubit) { b ->
            val a00r = b[0]; val a00i = b[1]; val a11r = b[6]; val a11i = b[7]
            b[0] = a00r * keep + a11r * exchange
            b[1] = a00i * keep + a11i * exchange
            b[2] *= coherence; b[3] *= coherence
            b[4] *= coherence; b[5] *= coherence
            b[6] = a11r * keep + a00r * exchange
            b[7] = a11i * keep + a00i * exchange
        }
    }

    private fun dephasing(re: DoubleArray, im: DoubleArray, n: Int, qubit: Int, p: Double) {
        if (p <= 0) return
        val factor = 1 - 2 * p
        transformBlocks(re, im, n, qubit) { b ->
            b[2] *= factor; b[3] *= factor
            b[4] *= factor; b[5] *= factor
        }
    }

    private fun amplitudeDamping(
        re: DoubleArray, im: DoubleArray, n: Int, qubit: Int, gamma: Double,
    ) {
        if (gamma <= 0) return
        val keep = sqrt(1 - gamma)
        transformBlocks(re, im, n, qubit) { b ->
            b[0] += b[6] * gamma; b[1] += b[7] * gamma
            b[2] *= keep; b[3] *= keep
            b[4] *= keep; b[5] *= keep
            b[6] *= (1 - gamma); b[7] *= (1 - gamma)
        }
    }

    private fun resetDensity(re: DoubleArray, im: DoubleArray, n: Int, qubit: Int) {
        transformBlocks(re, im, n, qubit) { b ->
            b[0] += b[6]; b[1] += b[7]
            b[2] = 0.0; b[3] = 0.0
            b[4] = 0.0; b[5] = 0.0
            b[6] = 0.0; b[7] = 0.0
        }
    }

    private fun applyNoise(
        re: DoubleArray, im: DoubleArray, n: Int, noise: NoiseModel,
        qubits: List<Int>, multi: Boolean,
    ) {
        val depol = if (multi) noise.depolarizingTwo else noise.depolarizingSingle
        for (q in qubits) {
            depolarizing(re, im, n, q, depol)
            dephasing(re, im, n, q, noise.dephasing)
            amplitudeDamping(re, im, n, q, noise.amplitudeDamping)
        }
    }

    private fun swapDensity(re: DoubleArray, im: DoubleArray, n: Int, a: Int, b: Int) {
        val dim = 1 shl n
        val ma = bitMask(n, a)
        val mb = bitMask(n, b)
        val perm = IntArray(dim) { i ->
            val hasA = i and ma != 0
            val hasB = i and mb != 0
            when {
                hasA && !hasB -> (i and ma.inv()) or mb
                hasB && !hasA -> (i and mb.inv()) or ma
                else -> i
            }
        }
        val nr = DoubleArray(dim * dim)
        val ni = DoubleArray(dim * dim)
        for (i in 0 until dim) for (j in 0 until dim) {
            nr[i * dim + j] = re[perm[i] * dim + perm[j]]
            ni[i * dim + j] = im[perm[i] * dim + perm[j]]
        }
        nr.copyInto(re); ni.copyInto(im)
    }

    private fun rzzDensity(
        re: DoubleArray, im: DoubleArray, n: Int, a: Int, b: Int, theta: Double,
    ) {
        val dim = 1 shl n
        val ma = bitMask(n, a)
        val mb = bitMask(n, b)
        val pr = DoubleArray(dim)
        val pi = DoubleArray(dim)
        for (i in 0 until dim) {
            val sa = if (i and ma != 0) -1.0 else 1.0
            val sb = if (i and mb != 0) -1.0 else 1.0
            val phi = -theta / 2 * sa * sb
            pr[i] = cos(phi); pi[i] = sin(phi)
        }
        for (i in 0 until dim) for (j in 0 until dim) {
            // phases[i] * conj(phases[j])
            val fr = pr[i] * pr[j] + pi[i] * pi[j]
            val fi = pi[i] * pr[j] - pr[i] * pi[j]
            val r = re[i * dim + j]; val m = im[i * dim + j]
            re[i * dim + j] = r * fr - m * fi
            im[i * dim + j] = r * fi + m * fr
        }
    }

    private fun evolveDensity(
        circuit: QuantumCircuit, noise: NoiseModel,
    ): Pair<DoubleArray, DoubleArray> {
        val n = circuit.qubitCount
        val dim = 1 shl n
        val re = DoubleArray(dim * dim)
        val im = DoubleArray(dim * dim)
        re[0] = 1.0

        for (placed in circuit.placedGates) {
            val gate = placed.gate
            if (skip(gate.kind)) continue
            if (gate.kind == GateKind.RESET) {
                resetDensity(re, im, n, gate.targets[0])
                continue
            }
            for (part in gate.expand()) gateDensity(re, im, n, part)
            val touched = gate.qubits
            if (touched.isNotEmpty()) applyNoise(re, im, n, noise, touched, touched.size >= 2)
        }
        return re to im
    }

    private fun gateDensity(re: DoubleArray, im: DoubleArray, n: Int, gate: Gate) {
        when {
            gate.kind == GateKind.SWAP ->
                swapDensity(re, im, n, gate.targets[0], gate.targets[1])
            gate.kind == GateKind.RZZ ->
                rzzDensity(re, im, n, gate.targets[0], gate.targets[1], gate.angle!!)
            gate.kind == GateKind.RXX -> {
                val a = gate.targets[0]
                val b = gate.targets[1]
                applyDensity(re, im, GATE_H, n, a)
                applyDensity(re, im, GATE_H, n, b)
                rzzDensity(re, im, n, a, b, gate.angle!!)
                applyDensity(re, im, GATE_H, n, a)
                applyDensity(re, im, GATE_H, n, b)
            }
            gate.kind == GateKind.CX || gate.kind == GateKind.CCX ->
                applyDensity(re, im, GATE_X, n, gate.targets[0], gate.controls)
            else -> {
                val m = gateMatrix(gate) ?: throw UnsupportedInSimulator(gate.kind)
                applyDensity(re, im, m, n, gate.targets[0], gate.controls)
            }
        }
    }

    // --- Muestreo ------------------------------------------------------------------

    fun sample(
        probabilities: DoubleArray, circuit: QuantumCircuit, shots: Int,
        readoutError: Double = 0.0,
    ): Counts {
        val qubitForBit = sortedMapOf<Int, Int>()
        for (m in circuit.measurements) {
            for ((qubit, bit) in m.qubits.zip(m.classicalBits)) qubitForBit[bit] = qubit
        }
        if (qubitForBit.isEmpty() || shots <= 0) return Counts()

        var running = 0.0
        val cumulative = DoubleArray(probabilities.size)
        for (i in probabilities.indices) {
            running += maxOf(0.0, probabilities[i])
            cumulative[i] = running
        }
        if (running <= 0) return Counts()

        val random = Mulberry32(seed ?: (Math.random() * 4294967296.0).toLong().toInt())
        val n = circuit.qubitCount
        val counts = sortedMapOf<String, Int>()

        repeat(shots) {
            val pick = random() * running
            var low = 0
            var high = cumulative.size - 1
            while (low < high) {
                val mid = (low + high) / 2
                if (cumulative[mid] < pick) low = mid + 1 else high = mid
            }
            val outcome = StringBuilder(qubitForBit.size)
            for ((_, qubit) in qubitForBit) {
                val mask = bitMask(n, qubit)
                var value = low and mask != 0
                if (readoutError > 0 && random() < readoutError) value = !value
                outcome.append(if (value) '1' else '0')
            }
            val key = outcome.toString()
            counts[key] = (counts[key] ?: 0) + 1
        }
        return Counts(counts)
    }

    // --- Ejecución -----------------------------------------------------------------

    private fun measuredQubits(circuit: QuantumCircuit): List<Int> =
        circuit.measurements.flatMap { it.qubits }.distinct().sorted()

    /** Medir en otra base equivale a rotar antes de muestrear. */
    private fun rotateState(
        re: DoubleArray, im: DoubleArray, circuit: QuantumCircuit, basis: String,
    ) {
        if (basis == "Z") return
        val n = circuit.qubitCount
        for (q in measuredQubits(circuit)) {
            if (basis == "Y") applyState(re, im, GATE_SDG, n, q)
            applyState(re, im, GATE_H, n, q)
        }
    }

    private fun rotateDensity(
        re: DoubleArray, im: DoubleArray, circuit: QuantumCircuit, basis: String,
    ) {
        if (basis == "Z") return
        val n = circuit.qubitCount
        for (q in measuredQubits(circuit)) {
            if (basis == "Y") applyDensity(re, im, GATE_SDG, n, q)
            applyDensity(re, im, GATE_H, n, q)
        }
    }

    /**
     * Ejecuta el circuito en el dispositivo y devuelve conteos.
     *
     * Misma firma que el cliente remoto, así que el mismo código sirve para
     * probar en local y para correr en la plataforma.
     */
    fun run(
        circuit: QuantumCircuit,
        shots: Int = 1024,
        service: String? = null,
        options: RunOptions? = null,
    ): RunResult {
        val opts = options ?: RunOptions(shots = shots, service = service)
        val noise = opts.resolvedNoise()
        val started = System.nanoTime()

        var prepared = circuit
        if (opts.autoMeasure && !circuit.hasMeasurements) {
            prepared = QuantumCircuit.restoring(
                circuit.qubitCount, circuit.clbitCount,
                circuit.placedGates, circuit.measurements, circuit.name,
            ).measureAll()
        }

        val probabilities: DoubleArray
        var purity: Double? = null
        val method: String

        if (noise.affectsEvolution) {
            check(prepared, MAX_NOISY_QUBITS)
            val (re, im) = evolveDensity(prepared, noise)
            rotateDensity(re, im, prepared, opts.basis)
            val dim = 1 shl prepared.qubitCount
            probabilities = DoubleArray(dim) { re[it * dim + it] }
            purity = re.indices.sumOf { re[it] * re[it] + im[it] * im[it] }
            method = "density-matrix"
        } else {
            check(prepared, MAX_QUBITS)
            val (re, im) = evolveState(prepared)
            rotateState(re, im, prepared, opts.basis)
            probabilities = DoubleArray(re.size) { re[it] * re[it] + im[it] * im[it] }
            method = "statevector"
        }

        val counts = sample(probabilities, prepared, opts.shots, noise.readoutError)
        val (single, multi) = prepared.gateCounts
        val stats = LinkedHashMap<String, Any?>()
        stats["simulator"] = "local"
        stats["method"] = method
        stats["exact"] = true
        if (!noise.isIdeal) stats["noise"] = noise.toString()
        purity?.let { stats["purity"] = it }

        return RunResult(
            counts = counts, status = "completed", jobId = null,
            measurementBasis = opts.basis,
            systemInfo = linkedMapOf(
                "numQubits" to prepared.qubitCount,
                "numClassicalBits" to prepared.clbitCount,
                "gatesApplied" to prepared.placedGates.size,
                "singleQubitGates" to single,
                "twoQubitGates" to multi,
            ),
            hardwareStats = stats,
            elapsed = (System.nanoTime() - started) / 1e9,
        )
    }
}
