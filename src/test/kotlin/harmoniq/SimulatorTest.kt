package harmoniq

import kotlin.math.abs
import kotlin.test.*

class SimulatorTest {

    private val sim = LocalSimulator()

    @Test fun etiquetaPoneElCubitCeroALaIzquierda() {
        // El cúbit 0 queda a la izquierda: x(0) da "10", no "01".
        assertEquals("00", label(0, 2))
        assertEquals("01", label(1, 2))
        assertEquals("10", label(2, 2))
        assertEquals("11", label(3, 2))
        assertEquals("001", label(1, 3))
    }

    @Test fun estadoInicialEsCeros() {
        val s = sim.statevector(QuantumCircuit(2))
        assertEquals(1.0, s.probability("00"), 1e-12)
        assertEquals(0.0, s.probability("11"), 1e-12)
    }

    @Test fun xInvierteElCubit() {
        val s = sim.statevector(QuantumCircuit(2).x(0))
        assertEquals(1.0, s.probability("10"), 1e-12)
    }

    @Test fun hadamardReparteLaProbabilidad() {
        val s = sim.statevector(QuantumCircuit(1).h(0))
        assertEquals(0.5, s.probability("0"), 1e-12)
        assertEquals(0.5, s.probability("1"), 1e-12)
    }

    @Test fun bellCorrelacionaLosDosCubits() {
        val s = sim.statevector(QuantumCircuit.bell())
        assertEquals(0.5, s.probability("00"), 1e-12)
        assertEquals(0.5, s.probability("11"), 1e-12)
        assertEquals(0.0, s.probability("01"), 1e-12)
    }

    @Test fun ghzPonePesoSoloEnLosExtremos() {
        val s = sim.statevector(QuantumCircuit.ghz(3))
        assertEquals(0.5, s.probability("000"), 1e-12)
        assertEquals(0.5, s.probability("111"), 1e-12)
    }

    @Test fun normaSeConserva() {
        assertEquals(1.0, sim.statevector(QuantumCircuit.qft(3)).norm, 1e-10)
        assertEquals(1.0, sim.statevector(QuantumCircuit(3).rx(0, 0.7).ry(1, 1.3)).norm, 1e-10)
    }

    @Test fun blochDeCeroApuntaArriba() {
        val (x, y, z) = sim.statevector(QuantumCircuit(1)).bloch(0)
        assertEquals(0.0, x, 1e-12)
        assertEquals(0.0, y, 1e-12)
        assertEquals(1.0, z, 1e-12)
    }

    @Test fun blochTrasHadamardApuntaAX() {
        val (x, _, z) = sim.statevector(QuantumCircuit(1).h(0)).bloch(0)
        assertEquals(1.0, x, 1e-10)
        assertEquals(0.0, z, 1e-10)
    }

    @Test fun probabilidadDeUnoPorCubit() {
        val s = sim.statevector(QuantumCircuit(2).x(1))
        assertEquals(0.0, s.probabilityOfOne(0), 1e-12)
        assertEquals(1.0, s.probabilityOfOne(1), 1e-12)
    }

    @Test fun amplitudesSignificativas() {
        val a = sim.statevector(QuantumCircuit.bell()).significantAmplitudes()
        assertEquals(2, a.size)
        assertTrue(a.containsKey("00"))
        assertTrue(a.containsKey("11"))
    }

    @Test fun swapIntercambia() {
        val s = sim.statevector(QuantumCircuit(2).x(0).swap(0, 1))
        assertEquals(1.0, s.probability("01"), 1e-12)
    }

    @Test fun czPonefaseSinCambiarProbabilidades() {
        val s = sim.statevector(QuantumCircuit(2).hAll().cz(0, 1))
        for (p in s.probabilities) assertEquals(0.25, p, 1e-12)
    }

    @Test fun resetDevuelveACero() {
        val s = sim.statevector(QuantumCircuit(1).x(0).reset(0))
        assertEquals(1.0, s.probability("0"), 1e-12)
    }

    @Test fun matrizDeDensidadIdealEsPura() {
        val d = sim.densityMatrix(QuantumCircuit.bell(), NoiseModel.ideal())
        assertTrue(d.isPure())
        assertEquals(1.0, d.trace, 1e-10)
    }

    @Test fun ruidoEnsuciaLaMatriz() {
        val d = sim.densityMatrix(QuantumCircuit.bell(), NoiseModel(depolarizingTwo = 0.2))
        assertFalse(d.isPure())
        assertTrue(d.purity < 1.0)
        assertEquals(1.0, d.trace, 1e-10)
    }

    @Test fun muestreoRespetaLaSemilla() {
        val c = QuantumCircuit.bell().measureAll()
        val a = LocalSimulator(seed = 42).run(c, shots = 500).counts
        val b = LocalSimulator(seed = 42).run(c, shots = 500).counts
        assertEquals(a.valuesMap, b.valuesMap)
    }

    @Test fun semillasDistintasDanSeriesDistintas() {
        val c = QuantumCircuit.uniform(4).measureAll()
        val a = LocalSimulator(seed = 1).run(c, shots = 400).counts
        val b = LocalSimulator(seed = 2).run(c, shots = 400).counts
        assertNotEquals(a.valuesMap, b.valuesMap)
    }

    @Test fun totalDeDisparosCuadra() {
        val r = LocalSimulator(seed = 7).run(QuantumCircuit.bell().measureAll(), shots = 321)
        assertEquals(321, r.counts.total)
    }

    @Test fun circuitoSinMedicionesSeMidePorCompleto() {
        val r = LocalSimulator(seed = 7).run(QuantumCircuit.bell(), shots = 100)
        assertEquals(100, r.counts.total)
        assertEquals(2, r.counts.width)
    }

    @Test fun bellSoloProduceResultadosCorrelacionados() {
        val r = LocalSimulator(seed = 99).run(QuantumCircuit.bell().measureAll(), shots = 2000)
        assertEquals(setOf("00", "11"), r.counts.outcomes.toSet())
        assertTrue(abs(r.counts.probability("00") - 0.5) < 0.05)
    }
}
