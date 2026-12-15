package harmoniq

import kotlin.math.PI
import kotlin.test.*

class HqcTest {

    private val bell = QuantumCircuit(2, name = "Bell").h(0).cx(0, 1).measureAll()

    // --- Ángulos ---------------------------------------------------------------

    @Test fun anguloCeroSeEscribeCorto() {
        assertEquals("0", formatAngle(0.0))
    }

    @Test fun anguloPiSeEscribeComoPi() {
        assertEquals("pi", formatAngle(PI))
        assertEquals("-pi", formatAngle(-PI))
    }

    @Test fun fraccionesDePi() {
        assertEquals("pi/2", formatAngle(PI / 2))
        assertEquals("pi/4", formatAngle(PI / 4))
        assertEquals("-pi/3", formatAngle(-PI / 3))
        assertEquals("pi/6", formatAngle(PI / 6))
    }

    @Test fun multiplosDePi() {
        assertEquals("3*pi/4", formatAngle(3 * PI / 4))
        assertEquals("2*pi", formatAngle(2 * PI))
    }

    @Test fun anguloArbitrarioVaEnDecimal() {
        assertEquals("0.7", formatAngle(0.7))
        assertFalse(formatAngle(0.123456789).contains("pi"))
    }

    @Test fun leerPiEnSusFormas() {
        assertEquals(PI, parseAngle("pi"), 1e-12)
        assertEquals(-PI, parseAngle("-pi"), 1e-12)
        assertEquals(PI / 2, parseAngle("pi/2"), 1e-12)
        assertEquals(3 * PI / 4, parseAngle("3*pi/4"), 1e-12)
    }

    @Test fun leerDecimales() {
        assertEquals(0.7, parseAngle("0.7"), 1e-12)
        assertEquals(-1.5, parseAngle("-1.5"), 1e-12)
        assertEquals(0.0, parseAngle("0"), 1e-12)
    }

    @Test fun anguloInvalidoFalla() {
        assertFailsWith<HqcException> { parseAngle("no-es-un-angulo") }
        assertFailsWith<HqcException> { parseAngle("pi/") }
    }

    @Test fun idaYVueltaDeAngulos() {
        for (v in listOf(0.0, PI, PI / 2, PI / 3, -PI / 6, 0.7, 2.5, -1e-7, 1234.5)) {
            assertEquals(v, parseAngle(formatAngle(v)), 1e-9, "ángulo $v")
        }
    }

    // --- Texto .hqc -------------------------------------------------------------

    @Test fun cabeceraLlevaVersionYNombre() {
        val t = toHqc(bell)
        assertTrue(t.startsWith("harmoniq 1\n"))
        assertTrue(t.contains("circuit \"Bell\" qubits 2 clbits 2"))
    }

    @Test fun circuitoSinNombreOmiteLasComillas() {
        assertTrue(toHqc(QuantumCircuit(2).h(0)).contains("circuit qubits 2 clbits 2"))
    }

    @Test fun compuertasSeEscribenUnaPorLinea() {
        val lineas = toHqc(bell).lines()
        assertTrue(lineas.any { it.startsWith("h") && it.contains("q0 @0,0") })
        assertTrue(lineas.any { it.startsWith("cx") && it.contains("q0 -> q1") })
    }

    @Test fun medicionesSeEscriben() {
        assertTrue(toHqc(bell).contains("measure"))
    }

    @Test fun metaSeOrdenaAlfabeticamente() {
        val t = toHqc(bell, meta = mapOf("zeta" to "3", "alfa" to "1"))
        val linea = t.lines().first { it.startsWith("meta") }
        assertTrue(linea.indexOf("alfa") < linea.indexOf("zeta"))
    }

    @Test fun opcionesDeEjecucionSeEscriben() {
        val t = toHqc(bell, run = RunOptions(shots = 512, seed = 7))
        assertTrue(t.contains("512"))
        assertTrue(t.contains("7"))
    }

    @Test fun ruidoSeEscribe() {
        assertTrue(toHqc(bell, noise = NoiseModel(depolarizingSingle = 0.01)).contains("noise"))
    }

    @Test fun ruidoIdealNoSeEscribe() {
        assertFalse(toHqc(bell, noise = NoiseModel.ideal()).contains("noise"))
    }

    // --- Lectura de .hqc ---------------------------------------------------------

    @Test fun leerDevuelveElCircuito() {
        val d = fromHqc(toHqc(bell))
        assertEquals(2, d.circuit.qubitCount)
        assertEquals("Bell", d.circuit.name)
        assertEquals(2, d.circuit.placedGates.size)
    }

    @Test fun idaYVueltaEsEstable() {
        val uno = toHqc(bell)
        assertEquals(uno, toHqc(fromHqc(uno).circuit))
    }

    @Test fun idaYVueltaConservaMetaYOpciones() {
        val t = toHqc(bell, run = RunOptions(shots = 256), meta = mapOf("autor" to "Antonio"))
        val d = fromHqc(t)
        assertEquals("Antonio", d.meta["autor"])
        assertEquals(256, d.run?.shots)
    }

    @Test fun idaYVueltaConservaRuido() {
        val d = fromHqc(toHqc(bell, noise = NoiseModel(depolarizingSingle = 0.01)))
        assertEquals(0.01, d.noise?.depolarizingSingle ?: 0.0, 1e-12)
    }

    @Test fun lineasVaciasYComentariosSeIgnoran() {
        val d = fromHqc("harmoniq 1\n\n# un comentario\ncircuit qubits 1 clbits 1\n\nh       q0 @0,0\n")
        assertEquals(1, d.circuit.placedGates.size)
    }

    @Test fun versionDesconocidaFalla() {
        assertFailsWith<HqcException> { fromHqc("harmoniq 99\ncircuit qubits 1 clbits 1\n") }
    }

    @Test fun cabeceraAusenteFalla() {
        assertFailsWith<HqcException> { fromHqc("circuit qubits 1 clbits 1\n") }
    }

    @Test fun compuertaDesconocidaFalla() {
        assertFailsWith<HqcException> {
            fromHqc("harmoniq 1\ncircuit qubits 1 clbits 1\nzzz     q0 @0,0\n")
        }
    }

    @Test fun textoVacioFalla() {
        assertFailsWith<HqcException> { fromHqc("") }
    }

    @Test fun elErrorDiceLineaYColumna() {
        val e = assertFailsWith<HqcException> {
            fromHqc("harmoniq 1\ncircuit qubits 1 clbits 1\nzzz     q0 @0,0\n")
        }
        assertEquals(3, e.line)
        assertTrue(e.hint.isNotEmpty())
    }

    @Test fun nombreConComillasSeEscapa() {
        val c = QuantumCircuit(1, name = "con \"comillas\"").h(0)
        assertEquals("con \"comillas\"", fromHqc(toHqc(c)).circuit.name)
    }

    @Test fun nombreConSaltoDeLineaSoloSobreviveEnJson() {
        // Límite conocido del formato de texto, igual en los cinco puertos:
        // la superficie .hqc no escapa el salto de línea; la .hqcj sí.
        val c = QuantumCircuit(1, name = "dos\nlineas").h(0)
        assertFailsWith<HqcException> { fromHqc(toHqc(c)) }
        assertEquals("dos\nlineas", fromHqcJson(toHqcJson(c)).circuit.name)
    }

    // --- JSON .hqcj --------------------------------------------------------------

    @Test fun jsonLlevaLaVersion() {
        assertTrue(toHqcJson(bell).contains("\"harmoniq\": 1"))
    }

    @Test fun jsonLlevaElCircuito() {
        val t = toHqcJson(bell)
        assertTrue(t.contains("\"qubits\": 2"))
        assertTrue(t.contains("\"clbits\": 2"))
        assertTrue(t.contains("\"name\": \"Bell\""))
    }

    @Test fun jsonIdaYVuelta() {
        val d = fromHqcJson(toHqcJson(bell))
        assertEquals(2, d.circuit.qubitCount)
        assertEquals("Bell", d.circuit.name)
        assertEquals(2, d.circuit.placedGates.size)
        assertEquals(1, d.circuit.measurements.size)
    }

    @Test fun jsonIdaYVueltaEsEstable() {
        val uno = toHqcJson(bell)
        assertEquals(uno, toHqcJson(fromHqcJson(uno).circuit))
    }

    @Test fun jsonConservaMeta() {
        val d = fromHqcJson(toHqcJson(bell, meta = mapOf("autor" to "Antonio")))
        assertEquals("Antonio", d.meta["autor"])
    }

    @Test fun jsonConservaOpciones() {
        val d = fromHqcJson(toHqcJson(bell, run = RunOptions(shots = 64, seed = 3)))
        assertEquals(64, d.run?.shots)
        assertEquals(3, d.run?.seed)
    }

    @Test fun jsonConservaRuido() {
        val d = fromHqcJson(toHqcJson(bell, noise = NoiseModel(dephasing = 0.02)))
        assertEquals(0.02, d.noise?.dephasing ?: 0.0, 1e-12)
    }

    @Test fun jsonMalFormadoFalla() {
        assertFailsWith<HqcException> { fromHqcJson("{ esto no es json") }
    }

    @Test fun jsonSinVersionFalla() {
        assertFailsWith<HqcException> { fromHqcJson("{\"circuit\": {\"qubits\": 1}}") }
    }

    @Test fun lasDosSuperficiesCoinciden() {
        val a = fromHqc(toHqc(bell)).circuit
        val b = fromHqcJson(toHqcJson(bell)).circuit
        assertEquals(a.qubitCount, b.qubitCount)
        assertEquals(a.clbitCount, b.clbitCount)
        assertEquals(a.name, b.name)
        assertEquals(a.diagram(), b.diagram())
    }

    @Test fun corpusCompletoSobreviveLasDosSuperficies() {
        val corpus = listOf(
            QuantumCircuit.bell(), QuantumCircuit.ghz(4), QuantumCircuit.uniform(3),
            QuantumCircuit.qft(3), QuantumCircuit.rotation(0.7),
            QuantumCircuit(2).u(0, 0.1, 0.2, 0.3).rxx(0, 1, PI / 3),
            QuantumCircuit(3).ccx(0, 1, 2).barrier().reset(0),
            QuantumCircuit(2, clbits = 1).h(0).measure(0, 0),
        )
        for (c in corpus) {
            assertEquals(toHqc(c), toHqc(fromHqc(toHqc(c)).circuit))
            assertEquals(toHqcJson(c), toHqcJson(fromHqcJson(toHqcJson(c)).circuit))
        }
    }

    // --- Regresión: clbits en cero -------------------------------------------------

    @Test fun clbitsCeroSeConservaEnTexto() {
        val t = "harmoniq 1\ncircuit qubits 2 clbits 0\nh       q0 @0,0\n"
        val d = fromHqc(t)
        assertEquals(0, d.circuit.clbitCount)
        assertTrue(toHqc(d.circuit).contains("clbits 0"))
    }

    @Test fun clbitsCeroSeConservaEnJson() {
        val t = "{\"harmoniq\": 1, \"circuit\": {\"qubits\": 2, \"clbits\": 0, " +
            "\"gates\": [{\"kind\": \"h\", \"targets\": [0], \"column\": 0, \"row\": 0}]}}"
        val d = fromHqcJson(t)
        assertEquals(0, d.circuit.clbitCount)
        assertTrue(toHqcJson(d.circuit).contains("\"clbits\": 0"))
    }
}
