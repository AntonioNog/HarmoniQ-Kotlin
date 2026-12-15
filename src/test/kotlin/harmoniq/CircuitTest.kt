package harmoniq

import kotlin.test.*

class CircuitTest {

    @Test fun cuentaCubitsYClasicos() {
        val c = QuantumCircuit(3)
        assertEquals(3, c.qubitCount)
        assertEquals(3, c.clbitCount)
        assertEquals(2, QuantumCircuit(2, clbits = 5).qubitCount)
        assertEquals(5, QuantumCircuit(2, clbits = 5).clbitCount)
    }

    @Test fun rechazaCubitsNoPositivos() {
        assertFailsWith<CircuitException> { QuantumCircuit(0) }
        assertFailsWith<CircuitException> { QuantumCircuit(-1) }
    }

    @Test fun rechazaCubitFueraDeRango() {
        // Equivale al IndexError de Python, con el mismo mensaje.
        val alto = assertFailsWith<IndexOutOfBoundsException> { QuantumCircuit(2).x(2) }
        assertEquals("Cúbit 2 fuera de rango (0..1)", alto.message)
        assertFailsWith<IndexOutOfBoundsException> { QuantumCircuit(2).x(-1) }
    }

    @Test fun columnasAvanzanPorCubit() {
        val c = QuantumCircuit(2).h(0).h(1)
        assertEquals(1, c.depth)
        assertEquals(listOf(0, 0), c.placedGates.map { it.column })
    }

    @Test fun compuertaDeDosCubitsSincronizaColumnas() {
        val c = QuantumCircuit(2).h(0).cx(0, 1)
        assertEquals(2, c.depth)
        assertEquals(1, c.placedGates[1].column)
    }

    @Test fun conteoDeCompuertas() {
        val (single, multi) = QuantumCircuit(3).h(0).cx(0, 1).ccx(0, 1, 2).gateCounts
        assertEquals(1, single)
        assertEquals(2, multi)
    }

    @Test fun medirTodoCubreCadaCubit() {
        val c = QuantumCircuit(3).measureAll()
        assertTrue(c.hasMeasurements)
        assertEquals(listOf(0, 1, 2), c.measurements[0].qubits)
        assertEquals(listOf(0, 1, 2), c.measurements[0].classicalBits)
    }

    @Test fun medirUnoSoloRespetaElDestino() {
        val c = QuantumCircuit(3, clbits = 1).measure(2, 0)
        assertEquals(listOf(2), c.measurements[0].qubits)
        assertEquals(listOf(0), c.measurements[0].classicalBits)
    }

    @Test fun medirCubitFueraDeRangoFalla() {
        assertFailsWith<IndexOutOfBoundsException> { QuantumCircuit(2).measure(5, 0) }
    }

    @Test fun validarDetectaAridadMala() {
        // H lleva un solo blanco: con dos, validate debe protestar.
        val malo = QuantumCircuit.restoring(
            2, 2, listOf(PlacedGate(Gate(GateKind.H, listOf(0, 1), emptyList(), emptyList()), 0, 0)),
            emptyList(), null,
        )
        assertFailsWith<CircuitException> { malo.validate() }
    }

    @Test fun validarAceptaCircuitosBuenos() {
        QuantumCircuit.bell().validate()
        QuantumCircuit.ghz(4).validate()
        QuantumCircuit.qft(3).validate()
        QuantumCircuit.uniform(2).validate()
    }

    @Test fun appendReubicaCubits() {
        val sub = QuantumCircuit(2).h(0).cx(0, 1)
        val c = QuantumCircuit(4).append(sub, on = listOf(2, 3))
        assertEquals(listOf(2), c.placedGates[0].gate.targets)
        assertEquals(listOf(3), c.placedGates[1].gate.targets)
        assertEquals(listOf(2), c.placedGates[1].gate.controls)
    }

    @Test fun appendRechazaMapeoCorto() {
        val sub = QuantumCircuit(3).h(0)
        assertFailsWith<IndexOutOfBoundsException> {
            QuantumCircuit(3).append(sub, on = listOf(0, 1))
        }
    }

    @Test fun bellYGhzTienenLaFormaEsperada() {
        val bell = QuantumCircuit.bell()
        assertEquals(2, bell.qubitCount)
        assertEquals(2, bell.placedGates.size)
        val ghz = QuantumCircuit.ghz(5)
        assertEquals(5, ghz.qubitCount)
        assertEquals(5, ghz.placedGates.size)
        assertFailsWith<IllegalArgumentException> { QuantumCircuit.ghz(1) }
    }

    @Test fun diagramaDibujaControlYBlanco() {
        val texto = QuantumCircuit.bell().measureAll().diagram()
        assertTrue(texto.contains("H"))
        assertTrue(texto.contains("●"))
        assertTrue(texto.contains("X"))
        assertTrue(texto.contains("meas: 0,1"))
        assertEquals(2, texto.lines().count { it.startsWith("q") })
    }
}
