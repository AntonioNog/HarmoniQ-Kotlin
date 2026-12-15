package harmoniq

import kotlin.test.*

class LoggingTest {

    @Test fun memoriaGuardaSucesos() {
        val log = MemoryLogger()
        log.success("prueba", "listo")
        assertEquals(1, log.events.size)
        assertEquals(Outcome.SUCCESS, log.events[0].outcome)
    }

    @Test fun memoriaRespetaElNivel() {
        val log = MemoryLogger(LogLevel.ERROR)
        log.note("prueba", "detalle")
        log.failure("prueba", "roto")
        assertEquals(1, log.events.size)
    }

    @Test fun nivelSilencioNoGuardaNada() {
        val log = MemoryLogger(LogLevel.SILENT)
        log.failure("prueba", "roto")
        assertTrue(log.events.isEmpty())
    }

    @Test fun limpiarVaciaLaMemoria() {
        val log = MemoryLogger()
        log.success("prueba", "listo")
        log.clear()
        assertTrue(log.events.isEmpty())
    }

    @Test fun silenciosoNoGuardaNiImprime() {
        SilentLogger().failure("prueba", "roto")
    }

    @Test fun consolaAlineaYMuestraDetalles() {
        val out = StringBuilder()
        ConsoleLogger(LogLevel.INFO, showsTimestamp = false, out = out)
            .success("red", "enviado", listOf("destino" to "PlanQ", "bytes" to "12"))
        val texto = out.toString()
        assertTrue(texto.startsWith("HarmoniQ ✓ red"))
        assertTrue(texto.contains("destino  PlanQ"))
        assertTrue(texto.contains("bytes    12"))
    }

    @Test fun consolaFiltraPorNivel() {
        val out = StringBuilder()
        ConsoleLogger(LogLevel.ERROR, showsTimestamp = false, out = out).note("red", "detalle")
        assertEquals("", out.toString())
    }

    @Test fun formatoDeBytes() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.0 KB", formatBytes(1024))
        assertEquals("1.0 MB", formatBytes(1024L * 1024))
    }

    @Test fun formatoDeDuracion() {
        assertEquals("500 ms", formatDuration(0.5))
        assertEquals("1.50 s", formatDuration(1.5))
    }
}
