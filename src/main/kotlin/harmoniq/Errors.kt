package harmoniq

/** Raíz de todos los errores de la librería: qué pasó y qué hacer. */
open class HarmoniQException(
    message: String,
    /** Si vale la pena reintentar la misma operación. */
    val retryable: Boolean = false,
    /** Código HTTP cuando el error viene del servidor. */
    val statusCode: Int? = null,
    cause: Throwable? = null,
) : Exception(message, cause)

// --- Circuito, sin red -------------------------------------------------------

/** El circuito no es válido; no se gastó ninguna llamada ni crédito. */
open class CircuitException(message: String) : HarmoniQException(message)

class EmptyCircuit : CircuitException("El circuito no tiene cúbits")

class WrongTargetCount(kind: GateKind, expected: Int, got: Int) :
    CircuitException("La compuerta ${kind.id} espera $expected objetivo(s) y recibió $got")

class WrongAngleCount(kind: GateKind, expected: Int, got: Int) :
    CircuitException("La compuerta ${kind.id} espera $expected ángulo(s) y recibió $got")

class RepeatedQubit(kind: GateKind) :
    CircuitException("La compuerta ${kind.id} repite un cúbit entre objetivos y controles")

class UnsupportedInQASM(kind: GateKind) : CircuitException(
    "La compuerta ${kind.id} no tiene equivalente en OpenQASM 2.0; " +
        "usa HQC, el formato nativo, que no pierde nada"
)

class UnsupportedInSimulator(kind: GateKind) :
    CircuitException("El simulador local todavía no implementa la compuerta ${kind.id}")

class TooManyQubits(val count: Int, val maximum: Int) : CircuitException(
    "El simulador local admite hasta $maximum cúbits y el circuito tiene $count"
)

class MissingCircuitData : CircuitException(
    "La respuesta no trae las compuertas del circuito; revisa que el endpoint las devuelva"
)

// --- Red y credenciales ------------------------------------------------------

class MissingCredential : HarmoniQException(
    "Falta credencial: usa HarmoniQ.configure(apiKey = ...), la variable HARMONIQ_API_KEY, " +
        "HarmoniQ.connect(apiKey = ...) o HarmoniQ.signIn(...)"
)

class InvalidAPIKey : HarmoniQException(
    "La API key fue rechazada. Revisa que esté activa y bien copiada", statusCode = 401
)

class Forbidden(detail: String? = null) : HarmoniQException(
    detail ?: "La credencial no tiene permiso para esta operación", statusCode = 403
)

class InsufficientCredits(detail: String? = null) : HarmoniQException(
    detail ?: "Saldo insuficiente para ejecutar la simulación", statusCode = 400
)

class NotFound(detail: String? = null) : HarmoniQException(
    detail ?: "El recurso no existe", statusCode = 404
)

class InvalidRequest(detail: String? = null) : HarmoniQException(
    detail ?: "El servidor rechazó la petición", statusCode = 400
)

class RateLimited(val retryAfter: Double? = null) : HarmoniQException(
    if (retryAfter != null) "Límite de peticiones alcanzado. Reintenta en ${retryAfter.toInt()} s"
    else "Límite de peticiones alcanzado",
    retryable = true, statusCode = 429
)

class ServerError(status: Int, detail: String? = null) : HarmoniQException(
    if (detail != null) "Error del servidor ($status): $detail" else "Error del servidor ($status)",
    retryable = true, statusCode = status
)

class UnexpectedStatus(status: Int, detail: String? = null) : HarmoniQException(
    if (detail != null) "HTTP $status: $detail" else "HTTP $status", statusCode = status
)

class TransportException(val underlying: Throwable) : HarmoniQException(
    "Error de red: ${underlying.message ?: underlying}", retryable = true, cause = underlying
)

class DecodingException(detail: String) :
    HarmoniQException("No se pudo leer la respuesta: $detail")

/** Qué hacer ante este error, en una línea. */
fun hintFor(error: Throwable): String = when (error) {
    is InvalidAPIKey -> "revisa que la key esté activa y completa (empieza con qk_live_ o qk_test_)"
    is InsufficientCredits -> "recarga créditos o reduce los disparos y los cúbits"
    is Forbidden -> "la credencial no cubre esta operación; revisa el espacio de trabajo"
    is NotFound -> "revisa el identificador y la URL base"
    is InvalidRequest -> "el servidor rechazó el cuerpo; revisa cúbits, disparos y servicio"
    is RateLimited -> "espera y reintenta; sube maxRetries si es frecuente"
    is ServerError -> "fallo del servidor, reintentable"
    is TransportException -> "revisa la conexión y la URL base"
    is DecodingException -> "la respuesta cambió de forma; avisa al equipo de backend"
    is MissingCredential -> "usa HarmoniQ.configure(apiKey = ...), la variable HARMONIQ_API_KEY, " +
        "HarmoniQ.connect(apiKey = ...) o HarmoniQ.signIn(...)"
    is CircuitException -> "corrige el circuito antes de enviarlo"
    else -> "revisa el detalle del error"
}
