package harmoniq

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.*

/** Amplitudes verificadas en HarmoniQ-Python contra la definición algebraica. */
private class Reference(
    val name: String, val qubits: Int, val kind: String,
    val targets: List<Int>, val controls: List<Int>, val qasmLines: Int,
    val place: (QuantumCircuit) -> QuantumCircuit,
    val re: DoubleArray, val im: DoubleArray,
) {
    val alone get() = place(QuantumCircuit(qubits))
    val prepared: QuantumCircuit
        get() {
            val c = QuantumCircuit(qubits).hAll()
            for (q in 0 until qubits) c.ry(q, 0.4 + 0.3 * q).rz(q, 0.9 - 0.25 * q)
            return place(c)
        }
    val gate get() = alone.placedGates.single().gate
}

class MultiGatesTest {
    private val references = listOf(
        Reference(
            "cz", 2, "z", listOf(1), listOf(0), 1,
            { it.cz(0, 1) },
            doubleArrayOf(0.166490053, 0.497072504, 0.348800338, -0.539908803),
            doubleArrayOf(-0.163063181, -0.062459713, 0.043828554, -0.528795837),
        ),
        Reference(
            "cy", 2, "y", listOf(1), listOf(0), 1,
            { it.cy(0, 1) },
            doubleArrayOf(0.166490053, 0.497072504, 0.528795837, -0.043828554),
            doubleArrayOf(-0.163063181, -0.062459713, -0.539908803, 0.348800338),
        ),
        Reference(
            "ch", 2, "h", listOf(1), listOf(0), 1,
            { it.ch(0, 1) },
            doubleArrayOf(0.166490053, 0.497072504, 0.62841226, -0.135134092),
            doubleArrayOf(-0.163063181, -0.062459713, 0.40490659, -0.342923655),
        ),
        Reference(
            "csx", 2, "sx", listOf(1), listOf(0), 3,
            { it.csx(0, 1) },
            doubleArrayOf(0.166490053, 0.497072504, 0.686838212, 0.201870929),
            doubleArrayOf(-0.163063181, -0.062459713, 0.190757963, 0.381866428),
        ),
        Reference(
            "cp", 2, "p", listOf(1), listOf(0), 1,
            { it.cp(0, 1, 0.7) },
            doubleArrayOf(0.166490053, 0.497072504, 0.348800338, 0.072285399),
            doubleArrayOf(-0.163063181, -0.062459713, 0.043828554, 0.752264165),
        ),
        Reference(
            "crx", 2, "rx", listOf(1), listOf(0), 3,
            { it.crx(0, 1, 0.7) },
            doubleArrayOf(0.166490053, 0.497072504, 0.508976453, 0.522204312),
            doubleArrayOf(-0.163063181, -0.062459713, -0.143962197, 0.377133509),
        ),
        Reference(
            "cry", 2, "ry", listOf(1), listOf(0), 4,
            { it.cry(0, 1, 0.7) },
            doubleArrayOf(0.166490053, 0.497072504, 0.142519975, 0.626778468),
            doubleArrayOf(-0.163063181, -0.062459713, -0.140151585, 0.511765095),
        ),
        Reference(
            "crz", 2, "rz", listOf(1), listOf(0), 1,
            { it.crz(0, 1, 0.7) },
            doubleArrayOf(0.166490053, 0.497072504, 0.342682235, 0.325852664),
            doubleArrayOf(-0.163063181, -0.062459713, -0.078431523, 0.681869925),
        ),
        Reference(
            "ccz", 3, "z", listOf(2), listOf(0, 1), 3,
            { it.ccz(0, 1, 2) },
            doubleArrayOf(0.036818525, 0.187656232, 0.13366239, 0.479365066, 0.098695074, 0.319664521, 0.178552959, -0.406936418),
            doubleArrayOf(-0.054305946, -0.121609776, -0.045037242, 0.036019943, -0.007416041, 0.107710243, 0.11571044, -0.600215995),
        ),
        Reference(
            "cswap", 3, "swap", listOf(1, 2), listOf(0), 3,
            { it.cswap(0, 1, 2) },
            doubleArrayOf(0.036818525, 0.187656232, 0.13366239, 0.479365066, 0.098695074, 0.178552959, 0.319664521, 0.406936418),
            doubleArrayOf(-0.054305946, -0.121609776, -0.045037242, 0.036019943, -0.007416041, 0.11571044, 0.107710243, 0.600215995),
        ),
        Reference(
            "rxx", 2, "rxx", listOf(0, 1), emptyList(), 1,
            { it.rxx(0, 1, 0.7) },
            doubleArrayOf(0.337719146, 0.481965062, 0.306236221, 0.45126159),
            doubleArrayOf(-0.338310647, -0.178275822, -0.129273724, 0.439647306),
        ),
        Reference(
            "ryy", 2, "ryy", listOf(0, 1), emptyList(), 5,
            { it.ryy(0, 1, 0.7) },
            doubleArrayOf(-0.024926721, 0.481965062, 0.306236221, 0.563089604),
            doubleArrayOf(0.031956442, -0.178275822, -0.129273724, 0.553825454),
        ),
        Reference(
            "rzz", 2, "rzz", listOf(0, 1), emptyList(), 1,
            { it.rzz(0, 1, 0.7) },
            doubleArrayOf(0.100482205, 0.488353646, 0.312624804, 0.68849853),
            doubleArrayOf(-0.210266177, 0.111772121, 0.160774219, 0.311602835),
        ),
        Reference(
            "rzx", 2, "rzx", listOf(0, 1), emptyList(), 3,
            { it.rzx(0, 1, 0.7) },
            doubleArrayOf(0.134978914, 0.41102234, 0.146330586, 0.492146882),
            doubleArrayOf(-0.323622174, -0.115762024, 0.226304893, 0.616339251),
        ),
        Reference(
            "iswap", 2, "iswap", listOf(0, 1), emptyList(), 6,
            { it.iswap(0, 1) },
            doubleArrayOf(0.166490053, -0.043828554, 0.062459713, 0.539908803),
            doubleArrayOf(-0.163063181, 0.348800338, 0.497072504, 0.528795837),
        ),
        Reference(
            "ecr", 2, "ecr", listOf(0, 1), emptyList(), 7,
            { it.ecr(0, 1) },
            doubleArrayOf(-0.127276038, 0.350781708, 0.073560558, 0.236180258),
            doubleArrayOf(0.412764644, 0.620554207, -0.466786419, -0.161891932),
        ),
        Reference(
            "rccx", 3, "rccx", listOf(2), listOf(0, 1), 9,
            { it.rccx(0, 1, 2) },
            doubleArrayOf(0.036818525, 0.187656232, 0.13366239, 0.479365066, 0.098695074, -0.319664521, 0.600215995, -0.11571044),
            doubleArrayOf(-0.054305946, -0.121609776, -0.045037242, 0.036019943, -0.007416041, -0.107710243, -0.406936418, 0.178552959),
        ),
        Reference(
            "rc3x", 4, "rc3x", listOf(3), listOf(0, 1, 2), 18,
            { it.rc3x(0, 1, 2, 3) },
            doubleArrayOf(0.004406701, 0.040410879, 0.02402953, 0.194444819, 0.017536152, 0.135410498, 0.064889433, 0.470968245, 0.013209879, 0.098067469, 0.044117984, 0.307851602, -0.013769296, 0.127585586, 0.357516105, -0.060846638),
            doubleArrayOf(-0.007682269, -0.050924102, -0.018267355, -0.106225689, -0.007414166, -0.034575977, 0.0, 0.071179888, -0.001996478, 0.0, 0.011265171, 0.13015757, 0.025204527, -0.167830634, 0.6232633, -0.076676391),
        ),
    )

    @Test fun elEstadoCoincideConLaReferencia() {
        for (ref in references) {
            val psi = LocalSimulator().statevector(ref.prepared)
            for (i in ref.re.indices) {
                assertEquals(ref.re[i], psi.re[i], 1e-8, "${ref.name} re[$i]")
                assertEquals(ref.im[i], psi.im[i], 1e-8, "${ref.name} im[$i]")
            }
        }
    }

    @Test fun laDensidadCoincideConElEstado() {
        for (ref in references) {
            val psi = LocalSimulator().statevector(ref.prepared)
            val rho = LocalSimulator().densityMatrix(ref.prepared, NoiseModel.ideal())
            val dim = rho.dimension
            for (r in 0 until dim) for (c in 0 until dim) {
                val re = psi.re[r] * psi.re[c] + psi.im[r] * psi.im[c]
                val im = psi.im[r] * psi.re[c] - psi.re[r] * psi.im[c]
                assertEquals(re, rho.re[r * dim + c], 1e-9, ref.name)
                assertEquals(im, rho.im[r * dim + c], 1e-9, ref.name)
            }
        }
    }

    @Test fun guardarHqcYVolver() {
        for (ref in references) {
            val gate = ref.gate
            assertEquals(ref.kind, gate.kind.id)
            assertEquals(ref.targets, gate.targets)
            assertEquals(ref.controls, gate.controls)
            assertEquals(gate, fromHqc(toHqc(ref.alone)).circuit.placedGates.single().gate)

            val stored = Json.parse(jsonWriteForTest(circuitCreateBody(ref.alone, "x"))) as Map<*, *>
            val entry = (stored["gates"] as List<*>).single() as Map<*, *>
            assertEquals(ref.name, entry["type"])
            assertEquals(36, (entry["id"] as String).length)
            assertNotEquals(entry["id"], entry["gate_id"])
            assertEquals(gate, circuitFromStored(stored).placedGates.single().gate)
        }
    }

    @Test fun openQasmSoloUsaQelib() {
        val qelib = setOf(
            "h", "x", "s", "sdg", "t", "tdg", "ry", "cx", "cy", "cz", "ch", "crz", "cu1",
            "ccx", "rxx", "rzz",
        )
        for (ref in references) {
            val body = toOpenQasm(ref.alone).trim().lines().drop(4)
            assertEquals(ref.qasmLines, body.size, ref.name)
            for (line in body) assertTrue(line.split("(", " ").first() in qelib, line)
        }
    }

    @Test fun elRuidoCuentaUnaVezPorCompuerta() {
        val noise = NoiseModel(depolarizingTwo = 0.1)
        fun purity(c: QuantumCircuit) = LocalSimulator().densityMatrix(c, noise).purity
        assertEquals(
            purity(QuantumCircuit(2).h(0).cz(0, 1)), purity(QuantumCircuit(2).h(0).iswap(0, 1)), 1e-12,
        )
    }

    @Test fun correElCodigoDelCompositor() {
        var body = ""
        var path = ""
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            path = exchange.requestURI.path
            body = exchange.requestBody.readBytes().decodeToString()
            val answer = """{"counts": {"00": 512, "11": 512}, "status": "done"}""".toByteArray()
            exchange.sendResponseHeaders(200, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
        try {
            HarmoniQ.configure(
                "qk_test_x", Backend("prueba", "http://127.0.0.1:${server.address.port}"),
                ConsoleLogger(LogLevel.SILENT),
            )
            val circuit = HarmoniQ.Circuit(qubits = 2, bits = 2)
            circuit.h(0)
            circuit.p(0, Math.PI / 2)
            circuit.id(1)
            circuit.cx(0, 1)
            circuit.measure(0, 0)
            circuit.measure(1, 1)
            val result = HarmoniQ.execute.circuit(circuit, shots = 1024, computer = "Hopper")

            assertEquals(1024, result.counts.total)
            assertEquals("/api-keys/backends", path)
            val sent = Json.parse(body) as Map<*, *>
            assertEquals("Hopper", sent["servicio"])
            assertEquals(1024, (sent["shots"] as Number).toInt())
        } finally {
            server.stop(0)
        }
    }

    @Test fun pideUnaCredencial() {
        assertFailsWith<MissingCredential> { HarmoniQ.configure("  ") }
    }
}
