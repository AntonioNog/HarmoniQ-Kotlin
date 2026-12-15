package harmoniq

import kotlin.test.*

class WireTest {

    private val bell = QuantumCircuit(2).h(0).cx(0, 1).measureAll()

    @Test fun cuerpoDeSimulacionUsaCamelCase() {
        val b = simulationBody(bell, RunOptions(shots = 8))
        assertEquals(2, b["numQubits"])
        assertEquals(8, b["shots"])
        assertEquals("Z", b["basis"])
        assertEquals("auto", b["simulationMethod"])
        assertEquals("normal", b["priority"])
    }

    @Test fun cuerpoListaCompuertasConNombreCorto() {
        @Suppress("UNCHECKED_CAST")
        val gates = simulationBody(bell, RunOptions()) ["gates"] as List<Map<String, Any?>>
        assertEquals("h", gates[0]["name"])
        assertEquals(listOf(0), gates[0]["targets"])
        assertEquals("cx", gates[1]["name"])
        assertEquals(listOf(0), gates[1]["controls"])
    }

    @Test fun cuerpoLlevaLasMediciones() {
        @Suppress("UNCHECKED_CAST")
        val m = simulationBody(bell, RunOptions())["measurements"] as List<Map<String, Any?>>
        assertEquals(listOf(0, 1), m[0]["qubits"])
        assertEquals(listOf(0, 1), m[0]["classicalBits"])
    }

    @Test fun cuerpoOmiteMedicionesSiNoHay() {
        assertFalse(simulationBody(QuantumCircuit(2).h(0), RunOptions()).containsKey("measurements"))
    }

    @Test fun cuerpoOmiteOpcionesNulas() {
        val b = simulationBody(bell, RunOptions())
        assertFalse(b.containsKey("seed"))
        assertFalse(b.containsKey("temperature"))
        assertFalse(b.containsKey("servicio"))
    }

    @Test fun cuerpoIncluyeOpcionesPuestas() {
        val b = simulationBody(bell, RunOptions(seed = 42, service = "HarmoniQ", temperature = 0.5))
        assertEquals(42, b["seed"])
        assertEquals("HarmoniQ", b["servicio"])
        assertEquals(0.5, b["temperature"])
    }

    @Test fun angulosViajanComoAngleYParams() {
        @Suppress("UNCHECKED_CAST")
        val g = simulationBody(QuantumCircuit(1).rx(0, 0.7), RunOptions())["gates"]
            as List<Map<String, Any?>>
        assertEquals(0.7, g[0]["angle"])
        assertFalse(g[0].containsKey("params"))
    }

    @Test fun compuertaDeTresAngulosLlevaParams() {
        @Suppress("UNCHECKED_CAST")
        val g = simulationBody(QuantumCircuit(1).u(0, 0.1, 0.2, 0.3), RunOptions())["gates"]
            as List<Map<String, Any?>>
        assertEquals(0.1, g[0]["angle"])
        assertEquals(listOf(0.1, 0.2, 0.3), g[0]["params"])
    }

    @Test fun persistenciaUsaSnakeCase() {
        val b = circuitCreateBody(bell, "prueba")
        assertEquals("prueba", b["name"])
        assertEquals(2, b["num_qubits"])
        assertEquals(2, b["num_classical_bits"])
        assertEquals(true, b["is_private"])
    }

    @Test fun persistenciaGuardaLasMediciones() {
        @Suppress("UNCHECKED_CAST")
        val gates = circuitCreateBody(bell, "p")["gates"] as List<Map<String, Any?>>
        assertEquals(4, gates.size)
        assertEquals("measure", gates[2]["type"])
        assertEquals("measure", gates[3]["type"])
    }

    @Test fun persistenciaCuentaLasColumnas() {
        assertEquals(3, circuitCreateBody(bell, "p")["num_columns"])
        assertEquals(1, circuitCreateBody(QuantumCircuit(1).h(0), "p")["num_columns"])
    }

    @Test fun persistenciaGuardaLaRejilla() {
        @Suppress("UNCHECKED_CAST")
        val gates = circuitCreateBody(bell, "p")["gates"] as List<Map<String, Any?>>
        assertEquals(0, gates[0]["column"])
        assertEquals(1, gates[1]["column"])
    }

    @Test fun idaYVueltaDelCompositor() {
        val vuelta = circuitFromStored(circuitCreateBody(bell, "prueba"))
        assertEquals(2, vuelta.qubitCount)
        assertEquals(2, vuelta.placedGates.size)
        assertEquals(1, vuelta.measurements.size)
        assertEquals(listOf(0, 1), vuelta.measurements[0].qubits)
    }

    @Test fun idaYVueltaConservaAngulos() {
        val c = QuantumCircuit(1).u(0, 0.1, 0.2, 0.3)
        val vuelta = circuitFromStored(circuitCreateBody(c, "p"))
        assertEquals(listOf(0.1, 0.2, 0.3), vuelta.placedGates[0].gate.angles)
    }

    @Test fun reconstruirSinDatosFalla() {
        assertFailsWith<MissingCircuitData> { circuitFromStored(mapOf("gates" to emptyList<Any>())) }
        assertFailsWith<MissingCircuitData> { circuitFromStored(mapOf("num_qubits" to 2)) }
    }

    @Test fun credencialSeRedactaSiempre() {
        val k = Credential.apiKey("hq_secreto_larguisimo_0123456789")
        assertFalse(k.redacted.contains("larguisimo"))
        assertFalse(k.toString().contains("larguisimo"))
        assertEquals("bearer(…)", Credential.bearer("token").redacted)
        assertEquals("none", Credential.none().redacted)
    }

    @Test fun rutaDeEjecucionSegunCredencial() {
        val log = SilentLogger()
        assertFailsWith<MissingCredential> {
            HarmoniQClient(Credential.none(), logger = log).run(bell, shots = 1)
        }
    }

    @Test fun mapeoDeEstados() {
        assertTrue(mapErrorForTest(401, "", null) is InvalidAPIKey)
        assertTrue(mapErrorForTest(403, "", null) is Forbidden)
        assertTrue(mapErrorForTest(404, "", null) is NotFound)
        assertTrue(mapErrorForTest(422, "", null) is InvalidRequest)
        assertTrue(mapErrorForTest(500, "", null) is ServerError)
        assertTrue(mapErrorForTest(418, "", null) is UnexpectedStatus)
    }

    @Test fun creditosInsuficientesSeDetectanPorElDetalle() {
        val e = mapErrorForTest(400, "{\"detail\":\"Insufficient credits\"}", null)
        assertTrue(e is InsufficientCredits)
    }

    @Test fun limiteDeTasaLeeRetryAfter() {
        val e = mapErrorForTest(429, "", "2.5") as RateLimited
        assertEquals(2.5, e.retryAfter)
        assertTrue(e.retryable)
    }

    @Test fun soloLosRecuperablesSeReintentan() {
        assertTrue(mapErrorForTest(500, "", null).retryable)
        assertFalse(mapErrorForTest(401, "", null).retryable)
        assertFalse(mapErrorForTest(422, "", null).retryable)
    }
}
