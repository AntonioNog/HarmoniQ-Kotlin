package harmoniq

/** Servicios conocidos. El campo es texto libre: uno nuevo funciona sin actualizar la librería. */
object Service {
    const val CURIOSITY = "Curiosity"
    const val DISCOVERY = "Discovery"
    const val OPPORTUNITY = "Opportunity"
}

/** Computadoras de PlanQ, para `HarmoniQ.execute.circuit(c, computer = Computer.HOPPER)`. */
object Computer {
    const val HOPPER = "Hopper"
    const val HERMANN = "Hermann"
    const val HARRIET = "Harriet"
}

/** Parámetros de una ejecución. Los valores por omisión sirven casi siempre. */
data class RunOptions(
    var shots: Int = 1024,
    var service: String? = null,
    var basis: String = "Z",
    var method: String = "auto",
    var priority: String = "normal",
    var seed: Int? = null,
    var temperature: Double? = null,
    var magneticFieldStability: Double? = null,
    var laserIntensityNoise: Double? = null,
    var workspaceId: String? = null,
    /** Modelo de ruido del simulador local. El backend remoto lo ignora. */
    var noise: NoiseModel? = null,
    /** Si el circuito no mide nada, mide todos los cúbits antes de ejecutar. */
    var autoMeasure: Boolean = true,
) {
    /** Modelo explícito, o el derivado de los parámetros físicos. */
    fun resolvedNoise(): NoiseModel {
        noise?.let { return it }
        val physical = temperature != null || magneticFieldStability != null ||
            laserIntensityNoise != null
        if (!physical) return NoiseModel.ideal()
        return NoiseModel.trappedIon(
            temperature = temperature ?: 0.0,
            magneticFieldStability = magneticFieldStability ?: 1.0,
            laserIntensityNoise = laserIntensityNoise ?: 0.0,
        )
    }
}

/** Resultado de una ejecución. */
data class RunResult(
    val counts: Counts,
    val status: String = "unknown",
    val jobId: String? = null,
    val measurementBasis: String? = null,
    val timestamp: String? = null,
    val systemInfo: Map<String, Any?> = emptyMap(),
    val hardwareStats: Map<String, Any?> = emptyMap(),
    val elapsed: Double = 0.0,
) {
    val probabilities: Map<String, Double> get() = counts.probabilities
    val mostLikely: String? get() = counts.mostLikely

    override fun toString(): String {
        val lines = mutableListOf("Estado: $status")
        jobId?.let { lines.add("Job: $it") }
        lines.add(counts.histogram())
        return lines.joinToString("\n")
    }
}

/** Costo estimado, sin cobrar. */
class CreditQuote(val raw: Map<String, Any?>, credits: Double? = null) {
    val credits: Double? = credits ?: run {
        for (key in listOf("credits", "cost", "estimated_credits", "total_credits")) {
            (raw[key] as? Number)?.let { return@run it.toDouble() }
        }
        null
    }

    override fun toString(): String =
        if (credits != null) "≈ $credits créditos" else "costo no reportado"
}
