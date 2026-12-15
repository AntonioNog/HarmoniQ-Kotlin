package harmoniq

import kotlin.math.max
import kotlin.math.min

private fun clamp(value: Double): Double = max(0.0, min(1.0, value))

/**
 * Coeficientes que traducen parámetros físicos a probabilidades de error.
 *
 * Son valores de calibración, no constantes de la naturaleza: se ajustan
 * comparando contra el hardware o el motor remoto.
 */
data class TrappedIonCalibration(
    val dephasingPerUnitInstability: Double = 0.05,
    val twoQubitErrorPerMillikelvin: Double = 0.002,
    val singleQubitErrorPerUnitLaserNoise: Double = 0.02,
    val amplitudeDampingPerGate: Double = 0.0,
    val readoutError: Double = 0.0,
)

/** Canales que se aplican por compuerta, a cada cúbit que toca. */
class NoiseModel(
    depolarizingSingle: Double = 0.0,
    depolarizingTwo: Double = 0.0,
    dephasing: Double = 0.0,
    amplitudeDamping: Double = 0.0,
    readoutError: Double = 0.0,
) {
    val depolarizingSingle: Double = clamp(depolarizingSingle)
    val depolarizingTwo: Double = clamp(depolarizingTwo)
    val dephasing: Double = clamp(dephasing)
    val amplitudeDamping: Double = clamp(amplitudeDamping)
    val readoutError: Double = clamp(readoutError)

    val isIdeal: Boolean
        get() = depolarizingSingle == 0.0 && depolarizingTwo == 0.0 && dephasing == 0.0 &&
            amplitudeDamping == 0.0 && readoutError == 0.0

    /** Si cambia el estado, hay que usar matriz de densidad. */
    val affectsEvolution: Boolean
        get() = depolarizingSingle != 0.0 || depolarizingTwo != 0.0 ||
            dephasing != 0.0 || amplitudeDamping != 0.0

    override fun equals(other: Any?): Boolean = other is NoiseModel &&
        depolarizingSingle == other.depolarizingSingle &&
        depolarizingTwo == other.depolarizingTwo &&
        dephasing == other.dephasing &&
        amplitudeDamping == other.amplitudeDamping &&
        readoutError == other.readoutError

    override fun hashCode(): Int = listOf(
        depolarizingSingle, depolarizingTwo, dephasing, amplitudeDamping, readoutError
    ).hashCode()

    override fun toString(): String {
        if (isIdeal) return "NoiseModel.ideal"
        val parts = mutableListOf<String>()
        fun fmt(v: Double) = String.format(java.util.Locale.ROOT, "%.4f", v)
        if (depolarizingSingle != 0.0) parts.add("despolarizante 1q ${fmt(depolarizingSingle)}")
        if (depolarizingTwo != 0.0) parts.add("despolarizante 2q ${fmt(depolarizingTwo)}")
        if (dephasing != 0.0) parts.add("desfase ${fmt(dephasing)}")
        if (amplitudeDamping != 0.0) parts.add("amortiguamiento ${fmt(amplitudeDamping)}")
        if (readoutError != 0.0) parts.add("lectura ${fmt(readoutError)}")
        return parts.joinToString(" · ")
    }

    companion object {
        fun ideal(): NoiseModel = NoiseModel()

        /**
         * Modelo derivado de los parámetros físicos de iones atrapados.
         *
         * La traducción es la convención de HarmoniQ, ajustable con [calibration].
         * No reproduce número por número el modelo de ningún backend remoto.
         */
        fun trappedIon(
            temperature: Double = 0.0,
            magneticFieldStability: Double = 1.0,
            laserIntensityNoise: Double = 0.0,
            calibration: TrappedIonCalibration = TrappedIonCalibration(),
        ): NoiseModel {
            val instability = max(0.0, 1.0 - magneticFieldStability)
            return NoiseModel(
                depolarizingSingle = max(0.0, laserIntensityNoise) *
                    calibration.singleQubitErrorPerUnitLaserNoise,
                depolarizingTwo = max(0.0, temperature) *
                    calibration.twoQubitErrorPerMillikelvin,
                dephasing = instability * calibration.dephasingPerUnitInstability,
                amplitudeDamping = calibration.amplitudeDampingPerGate,
                readoutError = calibration.readoutError,
            )
        }
    }
}
