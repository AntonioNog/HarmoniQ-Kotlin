package harmoniq

import java.util.Locale

/** Versión de la librería, la misma que publica el paquete. */
const val LIBRARY_VERSION = "1.1.0"

data class Check(
    val name: String,
    val passed: Boolean,
    val detail: String,
    val duration: Double = 0.0,
    val critical: Boolean = false,
    val skipped: Boolean = false,
) {
    val symbol: String get() = if (skipped) "–" else if (passed) "✓" else "✗"
}

data class Diagnostics(
    val backend: String,
    val credential: String,
    val checks: List<Check> = emptyList(),
) {
    val allPassed: Boolean get() = checks.all { it.passed || it.skipped }

    val failures: List<Check> get() = checks.filter { !it.passed && !it.skipped }

    val criticalFailures: List<Check> get() = failures.filter { it.critical }

    val report: String
        get() {
            val lines = mutableListOf(
                "┌─ Diagnóstico de HarmoniQ $LIBRARY_VERSION",
                "│  backend      $backend",
                "│  credencial   $credential",
                "├─",
            )
            val width = checks.maxOfOrNull { it.name.length } ?: 0
            for (check in checks) {
                val time = if (check.skipped) ""
                else String.format(Locale.ROOT, "  (%.0f ms)", check.duration * 1000)
                lines.add("│  ${check.symbol} ${check.name.padEnd(width)}  ${check.detail}$time")
            }
            lines.add("├─")
            if (allPassed) {
                lines.add("│  Todo en orden: la librería habla bien con el backend")
            } else {
                lines.add("│  ${failures.size} revisión(es) fallaron, ${criticalFailures.size} crítica(s)")
                for (check in failures) lines.add("│  → ${check.name}: ${check.detail}")
            }
            lines.add("└─")
            return lines.joinToString("\n")
        }
}

/** Estado base más probable según el simulador local, sin muestrear. */
fun expectedOutcome(circuit: QuantumCircuit): String? {
    val state = try {
        LocalSimulator().statevector(circuit)
    } catch (error: Exception) {
        return null
    }
    val probabilities = state.probabilities
    if (probabilities.isEmpty()) return null
    var best = 0
    for (i in probabilities.indices) if (probabilities[i] > probabilities[best]) best = i
    return label(best, circuit.qubitCount)
}

/**
 * Revisa de punta a punta que la librería funcione contra el backend.
 *
 * La revisión de orden de bits es la que más importa: un desacuerdo ahí
 * invierte en silencio todos los resultados asimétricos.
 *
 * [runLiveCircuit] ejecuta un circuito de 2 cúbits y 8 disparos, que
 * consume una cantidad pequeña de créditos.
 */
fun diagnose(
    client: HarmoniQClient,
    service: String? = null,
    runLiveCircuit: Boolean = true,
): Diagnostics {
    val checks = mutableListOf<Check>()

    fun measure(name: String, critical: Boolean, work: () -> String) {
        val started = System.nanoTime()
        try {
            val detail = work()
            checks.add(Check(name, true, detail, (System.nanoTime() - started) / 1e9, critical))
        } catch (error: Exception) {
            checks.add(Check(name, false, error.message ?: error.toString(),
                (System.nanoTime() - started) / 1e9, critical))
        }
    }

    fun skip(name: String, reason: String) {
        checks.add(Check(name, true, reason, 0.0, false, skipped = true))
    }

    val isApiKey = client.credential.kind == CredentialKind.API_KEY

    measure("Configuración", true) {
        if (client.credential.kind == CredentialKind.NONE) throw MissingCredential()
        "${client.backend.name} · ${client.backend.baseUrl}"
    }
    measure("Credencial", true) {
        client.validateCredential()
        if (isApiKey) "API key aceptada" else "sesión iniciada"
    }

    if (isApiKey) {
        measure("Estimación de costo", false) {
            val quote = client.estimate(QuantumCircuit.bell(), shots = 128, service = service)
            quote.credits?.let { "≈ $it créditos por 128 disparos" }
                ?: "el servidor respondió sin un campo de créditos reconocible"
        }
        skip("Saldo", "el endpoint de saldo requiere sesión")
    } else {
        skip("Estimación de costo", "solo disponible con API key")
        measure("Saldo", false) { "${client.creditsBalance()["balance"]} créditos" }
    }

    if (runLiveCircuit) {
        val probe = QuantumCircuit(2, name = "diagnóstico").x(0).measureAll()
        val observed = mutableListOf<String>()

        measure("Ejecución real", true) {
            val result = client.run(probe, shots = 8, service = service)
            val dominant = result.counts.mostLikely
                ?: throw InvalidRequest("el servidor no devolvió conteos")
            observed.add(dominant)
            "${result.counts.total} disparos · resultado $dominant"
        }

        if (observed.isNotEmpty()) {
            val local = expectedOutcome(probe) ?: "10"
            val matches = observed[0] == local
            checks.add(Check(
                "Orden de bits", matches,
                if (matches) "coincide con el simulador local (cúbit 0 a la izquierda: $local)"
                else "DESACUERDO: local da $local y el servidor da ${observed[0]}; " +
                    "los resultados asimétricos salen invertidos",
                0.0, true,
            ))
        } else {
            skip("Orden de bits", "no se pudo ejecutar el circuito de prueba")
        }
    } else {
        skip("Ejecución real", "desactivada por el llamador")
        skip("Orden de bits", "requiere ejecutar un circuito")
    }

    val diagnostics = Diagnostics(client.backend.toString(), client.credential.redacted, checks)
    if (diagnostics.allPassed) {
        client.logger.success("diagnóstico", "todas las revisiones pasaron",
            listOf("backend" to client.backend.name))
    } else {
        client.logger.failure("diagnóstico", "${diagnostics.failures.size} revisión(es) fallaron",
            diagnostics.failures.map { it.name to it.detail })
    }
    return diagnostics
}
