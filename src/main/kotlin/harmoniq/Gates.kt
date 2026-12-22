package harmoniq

/**
 * Compuerta soportada por el motor.
 *
 * El identificador es el que viaja al servidor, así que este enum es la fuente
 * de verdad del contrato de compuertas.
 */
enum class GateKind(val id: String) {
    I("id"), X("x"), Y("y"), Z("z"), H("h"),
    S("s"), T("t"), SDG("sdg"), TDG("tdg"), SX("sx"), SXDG("sxdg"),
    RX("rx"), RY("ry"), RZ("rz"), P("p"), U("u"),
    CX("cx"), SWAP("swap"), RXX("rxx"), RYY("ryy"), RZZ("rzz"),
    RZX("rzx"), ISWAP("iswap"), ECR("ecr"),
    CCX("cxx"), RCCX("rccx"), RC3X("rc3x"), CMULT("cmult"),
    BARRIER("barrier"), RESET("reset"), MEASURE("measure"),
    CONTROL("control"), CONDITIONAL("if"), PHASE_DISK("phase_disk"), Q("q");

    val angleCount: Int
        get() = when (this) {
            RX, RY, RZ, P, RXX, RYY, RZZ, RZX -> 1
            U -> 3
            else -> 0
        }

    /** Cúbits objetivo que exige la compuerta; null si es variable. */
    val targetCount: Int?
        get() = when (this) {
            I, X, Y, Z, H, S, T, SDG, TDG, SX, SXDG,
            RX, RY, RZ, P, U, RESET, MEASURE, PHASE_DISK, Q,
            CX, CCX, RCCX, RC3X -> 1
            SWAP, RXX, RYY, RZZ, RZX, ISWAP, ECR -> 2
            else -> null
        }

    val isStructural: Boolean
        get() = this in setOf(BARRIER, PHASE_DISK, Q, CONTROL, CONDITIONAL)

    companion object {
        private val byId = entries.associateBy { it.id }

        /** Busca por el identificador del protocolo; null si no existe. */
        fun fromId(id: String): GateKind? = byId[id]

        /**
         * Nombres con los que el compositor guarda las compuertas controladas.
         * Aquí son la compuerta base más sus controles: `cz` es una Z con uno.
         */
        val CONTROLLED_NAMES: Map<String, Pair<GateKind, Int>> = mapOf(
            "cz" to (Z to 1), "cy" to (Y to 1), "ch" to (H to 1), "csx" to (SX to 1),
            "cp" to (P to 1), "crx" to (RX to 1), "cry" to (RY to 1), "crz" to (RZ to 1),
            "ccz" to (Z to 2), "cswap" to (SWAP to 1),
        )

        /** La compuerta que corresponde a un nombre del compositor. */
        fun fromPlatformName(name: String): GateKind? =
            CONTROLLED_NAMES[name]?.first ?: byId[name]
    }
}

/** Una compuerta aplicada a cúbits concretos. */
data class Gate(
    val kind: GateKind,
    val targets: List<Int>,
    val controls: List<Int> = emptyList(),
    val angles: List<Double> = emptyList(),
) {
    val qubits: List<Int> get() = targets + controls
    val angle: Double? get() = angles.firstOrNull()

    /** Nombre con el que el compositor dibuja la compuerta. */
    val platformName: String
        get() = when {
            kind == GateKind.X && controls.size == 1 -> GateKind.CX.id
            kind == GateKind.X && controls.size == 2 -> GateKind.CCX.id
            else -> GateKind.CONTROLLED_NAMES.entries
                .firstOrNull { it.value == (kind to controls.size) }?.key ?: kind.id
        }
}

/** Una medición de cúbits hacia bits clásicos. */
data class QubitMeasurement(
    val qubits: List<Int>,
    val classicalBits: List<Int>,
)

/** Compuerta ya ubicada en la rejilla del compositor. */
data class PlacedGate(
    val gate: Gate,
    val column: Int,
    val row: Int,
)
