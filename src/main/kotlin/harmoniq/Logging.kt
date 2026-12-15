package harmoniq

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Cada nivel incluye los anteriores. */
enum class LogLevel(val value: Int) {
    SILENT(0), ERROR(1), WARNING(2), INFO(3), DEBUG(4), TRACE(5);

    operator fun compareTo(other: Int): Int = value.compareTo(other)
}

enum class Outcome(val symbol: String) {
    SUCCESS("✓"), FAILURE("✗"), WARNING("!"), NEUTRAL("·")
}

data class LogEvent(
    val level: LogLevel,
    val category: String,
    val message: String,
    val outcome: Outcome = Outcome.NEUTRAL,
    val details: List<Pair<String, String>> = emptyList(),
    val timestamp: LocalDateTime = LocalDateTime.now(),
)

/** Destino de los mensajes. Implementa el tuyo para tu sistema. */
interface LogHandler {
    fun log(event: LogEvent)
}

/** Imprime en consola, alineado y legible. */
class ConsoleLogger(
    val level: LogLevel = LogLevel.INFO,
    val prefix: String = "HarmoniQ",
    val showsTimestamp: Boolean = true,
    private val out: Appendable = System.out,
) : LogHandler {

    private val formatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")

    override fun log(event: LogEvent) {
        if (level == LogLevel.SILENT || event.level.value > level.value) return
        val head = if (showsTimestamp) "$prefix ${event.timestamp.format(formatter)}" else prefix
        out.append("$head ${event.outcome.symbol} ${event.category.padEnd(11)} ${event.message}\n")
        if (event.details.isEmpty()) return
        val width = event.details.maxOf { it.first.length }
        for ((key, value) in event.details) {
            out.append("    ${key.padEnd(width)}  $value\n")
        }
    }
}

/** No imprime nada. */
class SilentLogger : LogHandler {
    override fun log(event: LogEvent) {}
}

/** Guarda los sucesos para revisarlos o adjuntarlos a un reporte. */
class MemoryLogger(val level: LogLevel = LogLevel.TRACE) : LogHandler {
    private val stored = mutableListOf<LogEvent>()
    val events: List<LogEvent> get() = stored

    override fun log(event: LogEvent) {
        if (level == LogLevel.SILENT || event.level.value > level.value) return
        stored.add(event)
    }

    fun clear() = stored.clear()
}

// --- Atajos -------------------------------------------------------------------

fun LogHandler.success(
    category: String, message: String,
    details: List<Pair<String, String>> = emptyList(), level: LogLevel = LogLevel.INFO,
) = log(LogEvent(level, category, message, Outcome.SUCCESS, details))

fun LogHandler.failure(
    category: String, message: String, details: List<Pair<String, String>> = emptyList(),
) = log(LogEvent(LogLevel.ERROR, category, message, Outcome.FAILURE, details))

fun LogHandler.warn(
    category: String, message: String, details: List<Pair<String, String>> = emptyList(),
) = log(LogEvent(LogLevel.WARNING, category, message, Outcome.WARNING, details))

fun LogHandler.note(
    category: String, message: String,
    details: List<Pair<String, String>> = emptyList(), level: LogLevel = LogLevel.DEBUG,
) = log(LogEvent(level, category, message, Outcome.NEUTRAL, details))

fun formatBytes(count: Long): String {
    if (count < 1024) return "$count B"
    val kilobytes = count / 1024.0
    if (kilobytes < 1024) return String.format(Locale.ROOT, "%.1f KB", kilobytes)
    return String.format(Locale.ROOT, "%.1f MB", kilobytes / 1024)
}

fun formatDuration(seconds: Double): String =
    if (seconds < 1) String.format(Locale.ROOT, "%.0f ms", seconds * 1000)
    else String.format(Locale.ROOT, "%.2f s", seconds)
