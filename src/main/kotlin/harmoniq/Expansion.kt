package harmoniq

import harmoniq.GateKind.*
import kotlin.math.PI

private fun one(kind: GateKind, q: Int) = Gate(kind, listOf(q))
private fun cx(control: Int, target: Int) = Gate(CX, listOf(target), listOf(control))

private fun relativeToffoliTail(a: Int, b: Int, t: Int) =
    listOf(cx(a, t), one(T, t), cx(b, t), one(TDG, t))

/**
 * Equivalente exacto, fase global incluida, con compuertas de un cúbit,
 * controladas, `swap`, `rxx` y `rzz`. Lo que ya es directo sale igual.
 */
fun Gate.expand(): List<Gate> {
    if (targets.isEmpty()) return listOf(this)
    val a = targets[0]
    val b = targets.getOrElse(1) { a }
    fun pair(kind: GateKind, theta: Double) = Gate(kind, listOf(a, b), angles = listOf(theta))

    return when {
        kind == SWAP && controls.isNotEmpty() ->
            listOf(cx(b, a), Gate(X, listOf(b), controls + a), cx(b, a))

        kind == RYY -> listOf(
            one(SDG, a), one(SDG, b), Gate(RXX, targets, angles = angles), one(S, a), one(S, b),
        )

        kind == RZX -> listOf(one(H, b), Gate(RZZ, targets, angles = angles), one(H, b))

        kind == ISWAP -> listOf(pair(RXX, -PI / 2)) + pair(RYY, -PI / 2).expand()

        kind == ECR -> pair(RZX, PI / 4).expand() + one(X, a) + pair(RZX, -PI / 4).expand()

        kind == RCCX && controls.size == 2 ->
            listOf(one(H, a), one(T, a), cx(controls[1], a), one(TDG, a)) +
                relativeToffoliTail(controls[0], controls[1], a) + one(H, a)

        kind == RC3X && controls.size == 3 -> {
            val side = listOf(one(H, a), one(T, a), cx(controls[2], a), one(TDG, a), one(H, a))
            val middle = relativeToffoliTail(controls[0], controls[1], a)
            side + middle + middle + side
        }

        else -> listOf(this)
    }
}

/** Como [expand], y además lo que qelib1.inc no trae como controlada. */
internal fun Gate.expandForQasm(): List<Gate> {
    val t = targets.firstOrNull() ?: return listOf(this)
    if (controls.size == 1) when (kind) {
        SX -> return listOf(one(H, t), Gate(P, targets, controls, listOf(PI / 2)), one(H, t))
        RX -> return listOf(one(H, t), Gate(RZ, targets, controls, angles), one(H, t))
        RY -> {
            val half = angles[0] / 2
            return listOf(
                Gate(RY, targets, angles = listOf(half)), cx(controls[0], t),
                Gate(RY, targets, angles = listOf(-half)), cx(controls[0], t),
            )
        }
        else -> {}
    }
    if (controls.size == 2 && kind == Z) {
        return listOf(one(H, t), Gate(CCX, targets, controls), one(H, t))
    }
    return expand()
}
