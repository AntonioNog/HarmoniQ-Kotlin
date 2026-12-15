package harmoniq

import kotlin.test.*

class NoiseTest {

    @Test fun idealNoAfectaNada() {
        val n = NoiseModel.ideal()
        assertTrue(n.isIdeal)
        assertFalse(n.affectsEvolution)
    }

    @Test fun recortaPorDebajoDeCero() {
        assertEquals(0.0, NoiseModel(depolarizingSingle = -1.0).depolarizingSingle, 1e-12)
    }

    @Test fun recortaPorEncimaDeUno() {
        assertEquals(1.0, NoiseModel(depolarizingSingle = 5.0).depolarizingSingle, 1e-12)
    }

    @Test fun errorDeLecturaNoAlteraLaEvolucion() {
        val n = NoiseModel(readoutError = 0.1)
        assertFalse(n.isIdeal)
        assertFalse(n.affectsEvolution)
    }

    @Test fun despolarizacionSiAlteraLaEvolucion() {
        assertTrue(NoiseModel(depolarizingSingle = 0.01).affectsEvolution)
        assertTrue(NoiseModel(depolarizingTwo = 0.01).affectsEvolution)
    }

    @Test fun desfaseAlteraLaEvolucion() {
        assertTrue(NoiseModel(dephasing = 0.01).affectsEvolution)
    }

    @Test fun amortiguamientoAlteraLaEvolucion() {
        assertTrue(NoiseModel(amplitudeDamping = 0.01).affectsEvolution)
    }

    @Test fun trampaDeIonesIdealSinParametros() {
        assertTrue(NoiseModel.trappedIon().isIdeal)
    }

    @Test fun temperaturaElevaElErrorDeDosCubits() {
        val n = NoiseModel.trappedIon(temperature = 10.0)
        assertTrue(n.depolarizingTwo > 0)
        assertEquals(0.0, n.depolarizingSingle, 1e-12)
    }

    @Test fun inestabilidadMagneticaProduceDesfase() {
        val n = NoiseModel.trappedIon(magneticFieldStability = 0.5)
        assertTrue(n.dephasing > 0)
    }

    @Test fun estabilidadPerfectaNoProduceDesfase() {
        assertEquals(0.0, NoiseModel.trappedIon(magneticFieldStability = 1.0).dephasing, 1e-12)
    }

    @Test fun ruidoDeLaserAfectaUnCubit() {
        val n = NoiseModel.trappedIon(laserIntensityNoise = 0.5)
        assertTrue(n.depolarizingSingle > 0)
    }

    @Test fun calibracionPersonalizadaEscalaElResultado() {
        val suave = NoiseModel.trappedIon(temperature = 10.0,
            calibration = TrappedIonCalibration(twoQubitErrorPerMillikelvin = 0.001))
        val fuerte = NoiseModel.trappedIon(temperature = 10.0,
            calibration = TrappedIonCalibration(twoQubitErrorPerMillikelvin = 0.004))
        assertTrue(fuerte.depolarizingTwo > suave.depolarizingTwo)
    }

    @Test fun calibracionLlevaErrorDeLecturaYAmortiguamiento() {
        val n = NoiseModel.trappedIon(temperature = 1.0,
            calibration = TrappedIonCalibration(amplitudeDampingPerGate = 0.01, readoutError = 0.02))
        assertEquals(0.01, n.amplitudeDamping, 1e-12)
        assertEquals(0.02, n.readoutError, 1e-12)
    }

    @Test fun valoresSeSaturanEnUno() {
        val n = NoiseModel.trappedIon(temperature = 1e9)
        assertTrue(n.depolarizingTwo <= 1.0)
    }

    @Test fun descripcionNombraLoQueEstaActivo() {
        val texto = NoiseModel(depolarizingSingle = 0.01, readoutError = 0.02).toString()
        assertTrue(texto.contains("0.0100"))
        assertTrue(texto.contains("0.0200"))
    }

    @Test fun descripcionDeIdealLoDice() {
        assertTrue(NoiseModel.ideal().toString().isNotEmpty())
    }

    @Test fun opcionesResuelvenRuidoFisico() {
        val sin = RunOptions(shots = 8).resolvedNoise()
        assertTrue(sin.isIdeal)
        val con = RunOptions(shots = 8, temperature = 5.0).resolvedNoise()
        assertFalse(con.isIdeal)
    }
}
