package harmoniq

import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.UUID
import kotlin.math.max

const val DEFAULT_BASE_URL = "https://api-planq.dev.com.pro"

/** Servicio remoto donde se ejecutan los circuitos. */
data class Backend(val name: String, val baseUrl: String) {
    override fun toString(): String = "$name ($baseUrl)"
}

val PLANQ = Backend("PlanQ", DEFAULT_BASE_URL)

enum class CredentialKind { NONE, API_KEY, BEARER }

/** API key o token de sesión. El valor nunca se imprime. */
data class Credential(
    val kind: CredentialKind = CredentialKind.NONE,
    val value: String = "",
) {
    val redacted: String
        get() = when (kind) {
            CredentialKind.NONE -> "none"
            CredentialKind.API_KEY -> "apiKey(${value.take(11)}…)"
            CredentialKind.BEARER -> "bearer(…)"
        }

    val description: String
        get() = when (kind) {
            CredentialKind.NONE -> "ninguna"
            CredentialKind.API_KEY -> "API key"
            CredentialKind.BEARER -> "sesión"
        }

    override fun toString(): String = "Credential($redacted)"

    companion object {
        fun apiKey(value: String) = Credential(CredentialKind.API_KEY, value)
        fun bearer(value: String) = Credential(CredentialKind.BEARER, value)
        fun none() = Credential()
    }
}

private fun wireGate(gate: Gate): Map<String, Any?> {
    val payload = linkedMapOf<String, Any?>(
        "name" to gate.kind.id, "targets" to gate.targets,
    )
    if (gate.controls.isNotEmpty()) payload["controls"] = gate.controls
    if (gate.angles.isNotEmpty()) {
        payload["angle"] = gate.angles[0]
        if (gate.angles.size > 1) payload["params"] = gate.angles
    }
    return payload
}

/** Cuerpo de /backends/simulate y /api-keys/backends (camelCase). */
fun simulationBody(circuit: QuantumCircuit, options: RunOptions): Map<String, Any?> {
    val body = linkedMapOf<String, Any?>(
        "gates" to circuit.placedGates.map { wireGate(it.gate) },
        "numQubits" to circuit.qubitCount,
        "shots" to options.shots,
        "basis" to options.basis,
        "simulationMethod" to options.method,
        "priority" to options.priority,
    )
    if (circuit.measurements.isNotEmpty()) {
        body["measurements"] = circuit.measurements.map {
            linkedMapOf("qubits" to it.qubits, "classicalBits" to it.classicalBits)
        }
    }
    val extras = listOf<Pair<String, Any?>>(
        "seed" to options.seed,
        "temperature" to options.temperature,
        "magneticFieldStability" to options.magneticFieldStability,
        "laserIntensityNoise" to options.laserIntensityNoise,
        "servicio" to options.service,
        "workspaceId" to options.workspaceId,
    )
    for ((key, value) in extras) if (value != null) body[key] = value
    return body
}

/** La API exige identificar cada compuerta colocada. */
private fun placementId(): String = UUID.randomUUID().toString()

/** Formato de persistencia del compositor (snake_case). */
fun circuitCreateBody(
    circuit: QuantumCircuit, name: String,
    description: String? = null, isPrivate: Boolean = true,
): Map<String, Any?> {
    val gates = mutableListOf<Map<String, Any?>>()
    for (placed in circuit.placedGates) {
        val qubits = linkedMapOf<String, Any?>("targets" to placed.gate.targets)
        if (placed.gate.controls.isNotEmpty()) qubits["controls"] = placed.gate.controls
        val entry = linkedMapOf<String, Any?>(
            "id" to placementId(),
            "gate_id" to placementId(),
            "type" to placed.gate.platformName,
            "column" to placed.column,
            "row" to placed.row,
            "qubits" to qubits,
        )
        if (placed.gate.angles.isNotEmpty()) {
            val a = placed.gate.angles
            entry["parameters"] = linkedMapOf(
                "theta" to a[0],
                "phi" to a.getOrNull(1),
                "lam" to a.getOrNull(2),
            )
        }
        gates.add(entry)
    }
    // Las mediciones también se persisten, o el compositor las perdería.
    val column = circuit.depth
    for (m in circuit.measurements) {
        for (qubit in m.qubits) {
            gates.add(linkedMapOf(
                "id" to placementId(), "gate_id" to placementId(),
                "type" to "measure", "column" to column, "row" to qubit,
                "qubits" to linkedMapOf("targets" to listOf(qubit)),
            ))
        }
    }
    return linkedMapOf(
        "name" to name,
        "num_qubits" to circuit.qubitCount,
        "num_classical_bits" to circuit.clbitCount,
        "num_columns" to max(circuit.depth + (if (circuit.measurements.isNotEmpty()) 1 else 0), 1),
        "gates" to gates,
        "description" to description,
        "is_private" to isPrivate,
    )
}

/** Reconstruye un circuito guardado, conservando su rejilla. */
fun circuitFromStored(payload: Map<*, *>): QuantumCircuit {
    val gates = payload["gates"] as? List<*>
    val qubits = (payload["num_qubits"] as? Number)?.toInt()
    if (gates.isNullOrEmpty() || qubits == null || qubits <= 0) throw MissingCircuitData()

    val placed = mutableListOf<PlacedGate>()
    val measured = mutableListOf<Int>()
    for (raw in gates) {
        val entry = raw as? Map<*, *> ?: throw MissingCircuitData()
        val kind = GateKind.fromPlatformName(entry["type"] as? String ?: "")
            ?: throw MissingCircuitData()
        val config = entry["qubits"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val targets = (config["targets"] as? List<*>)?.map { (it as Number).toInt() } ?: emptyList()
        if (kind == GateKind.MEASURE) {
            measured.addAll(targets)
            continue
        }
        val parameters = entry["parameters"] as? Map<*, *> ?: emptyMap<String, Any?>()
        fun p(key: String) = (parameters[key] as? Number)?.toDouble() ?: 0.0
        val angles = when (kind.angleCount) {
            1 -> listOf(p("theta"))
            3 -> listOf(p("theta"), p("phi"), p("lam"))
            else -> emptyList()
        }
        val controls = (config["controls"] as? List<*>)?.map { (it as Number).toInt() }
            ?: emptyList()
        placed.add(PlacedGate(
            Gate(kind, targets, controls, angles),
            (entry["column"] as? Number)?.toInt() ?: 0,
            (entry["row"] as? Number)?.toInt() ?: 0,
        ))
    }

    val measurements = mutableListOf<QubitMeasurement>()
    if (measured.isNotEmpty()) {
        val ordered = measured.sorted()
        measurements.add(QubitMeasurement(ordered, ordered))
    }
    return QuantumCircuit.restoring(
        qubits,
        (payload["num_classical_bits"] as? Number)?.toInt() ?: qubits,
        placed, measurements, payload["name"] as? String,
    )
}

/** Cliente de la API de un backend. */
class HarmoniQClient(
    val credential: Credential,
    val backend: Backend = PLANQ,
    val logger: LogHandler = ConsoleLogger(),
    val maxRetries: Int = 2,
    val retryBaseDelay: Double = 0.5,
    val timeout: Double = 120.0,
) {
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        // Sin TLS, el salto a HTTP/2 por cabecera lo rechazan servidores como uvicorn.
        .version(
            if (backend.baseUrl.startsWith("http://")) HttpClient.Version.HTTP_1_1
            else HttpClient.Version.HTTP_2
        )
        .build()

    // --- HTTP -----------------------------------------------------------------

    internal fun request(
        method: String, path: String,
        body: Map<String, Any?>? = null,
        form: Map<String, String>? = null,
        query: Map<String, String>? = null,
    ): Any? {
        var url = backend.baseUrl.trimEnd('/') + path
        if (!query.isNullOrEmpty()) {
            url += "?" + query.entries.joinToString("&") {
                enc(it.key) + "=" + enc(it.value)
            }
        }

        var data: ByteArray? = null
        var contentType: String? = null
        if (form != null) {
            data = form.entries.joinToString("&") { enc(it.key) + "=" + enc(it.value) }
                .toByteArray(StandardCharsets.UTF_8)
            contentType = "application/x-www-form-urlencoded"
        } else if (body != null) {
            data = jsonWrite(body).toByteArray(StandardCharsets.UTF_8)
            contentType = "application/json"
        }

        val route = "$method $path"
        logger.note("red", "enviando $route", listOf(
            "destino" to backend.name,
            "autenticación" to credential.description,
            "cuerpo" to (data?.let { formatBytes(it.size.toLong()) } ?: "vacío"),
        ))
        if (data != null) {
            logger.note("red", "cuerpo enviado",
                listOf("json" to truncate(String(data, StandardCharsets.UTF_8))), LogLevel.TRACE)
        }

        var attempt = 0
        while (true) {
            val started = System.nanoTime()
            val builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeout.toLong()))
                .header("Accept", "application/json")
            contentType?.let { builder.header("Content-Type", it) }
            when (credential.kind) {
                CredentialKind.API_KEY -> builder.header("X-API-Key", credential.value)
                CredentialKind.BEARER -> builder.header("Authorization", "Bearer ${credential.value}")
                CredentialKind.NONE -> {}
            }
            builder.method(
                method,
                if (data != null) HttpRequest.BodyPublishers.ofByteArray(data)
                else HttpRequest.BodyPublishers.noBody(),
            )

            try {
                val response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
                val elapsed = (System.nanoTime() - started) / 1e9
                val status = response.statusCode()
                if (status in 200..299) {
                    logger.success("red", "$route → $status", listOf(
                        "duración" to formatDuration(elapsed),
                        "respuesta" to formatBytes(response.body().length.toLong()),
                    ), LogLevel.DEBUG)
                    if (response.body().isNotEmpty()) {
                        logger.note("red", "cuerpo recibido",
                            listOf("json" to truncate(response.body())), LogLevel.TRACE)
                    }
                    return if (response.body().isNotEmpty()) Json.parse(response.body())
                    else emptyMap<String, Any?>()
                }
                val error = mapError(status, response.body(),
                    response.headers().firstValue("Retry-After").orElse(null))
                if (error.retryable && attempt < maxRetries) {
                    attempt++
                    logger.warn("red", "$route → $status, reintento $attempt de $maxRetries",
                        listOf("motivo" to (error.message ?: "")))
                    Thread.sleep((retryBaseDelay * Math.pow(2.0, (attempt - 1).toDouble()) * 1000).toLong())
                    continue
                }
                logger.failure("red", "$route → $status", listOf(
                    "duración" to formatDuration(elapsed),
                    "causa" to (error.message ?: ""),
                    "reintentable" to if (error.retryable) "sí" else "no",
                ))
                throw error
            } catch (error: HarmoniQException) {
                throw error
            } catch (other: Exception) {
                if (attempt < maxRetries) {
                    attempt++
                    logger.warn("red", "fallo de red en $route, reintento $attempt de $maxRetries",
                        listOf("motivo" to (other.message ?: other.toString())))
                    Thread.sleep((retryBaseDelay * Math.pow(2.0, (attempt - 1).toDouble()) * 1000).toLong())
                    continue
                }
                logger.failure("red", "no se pudo conectar con $route", listOf(
                    "destino" to backend.baseUrl,
                    "causa" to (other.message ?: other.toString()),
                ))
                throw TransportException(other)
            }
        }
    }

    private fun enc(text: String): String = URLEncoder.encode(text, StandardCharsets.UTF_8)

    // --- Ejecutar ---------------------------------------------------------------

    fun run(
        circuit: QuantumCircuit, shots: Int = 1024,
        service: String? = null, options: RunOptions? = null,
    ): RunResult {
        val opts = options ?: RunOptions(shots = shots, service = service)
        val prepared = prepare(circuit, opts)
        val path = executionPath()
        val (single, multi) = prepared.gateCounts

        logger.note("ejecución",
            "enviando circuito a ${opts.service ?: "el servicio por omisión"}", listOf(
                "cúbits" to prepared.qubitCount.toString(),
                "compuertas" to "${prepared.placedGates.size} ($single de 1 cúbit, $multi de varios)",
                "profundidad" to prepared.depth.toString(),
                "disparos" to opts.shots.toString(),
                "base" to opts.basis,
                "ruta" to path,
            ), LogLevel.INFO)

        val started = System.nanoTime()
        val payload = try {
            request("POST", path, body = simulationBody(prepared, opts)) as? Map<*, *>
                ?: emptyMap<String, Any?>()
        } catch (error: HarmoniQException) {
            logger.failure("ejecución", "no se pudo ejecutar el circuito",
                listOf("causa" to (error.message ?: ""), "sugerencia" to hintFor(error)))
            throw error
        }

        val counts = LinkedHashMap<String, Int>()
        (payload["counts"] as? Map<*, *>)?.forEach { (k, v) ->
            if (k is String && v is Number) counts[k] = v.toInt()
        }
        val result = RunResult(
            counts = Counts(counts),
            status = payload["status"] as? String ?: "unknown",
            jobId = payload["jobId"]?.let {
                if (it is Number) it.toLong().toString() else it.toString()
            },
            measurementBasis = payload["measurementBasis"] as? String,
            timestamp = payload["timestamp"] as? String,
            systemInfo = (payload["systemInfo"] as? Map<*, *>)
                ?.entries?.associate { it.key.toString() to it.value } ?: emptyMap(),
            hardwareStats = (payload["hardwareStats"] as? Map<*, *>)
                ?.entries?.associate { it.key.toString() to it.value } ?: emptyMap(),
            elapsed = (System.nanoTime() - started) / 1e9,
        )
        val top = result.counts.ranked.take(3)
            .joinToString(" · ") { "${it.first} ${(it.third * 100).toInt()}%" }
        logger.success("ejecución", "circuito ejecutado", listOf(
            "estado" to result.status,
            "duración" to formatDuration(result.elapsed),
            "resultados" to top.ifEmpty { "ninguno" },
            "trabajo" to (result.jobId ?: "sin id"),
        ))
        if (result.counts.total == 0) {
            logger.warn("ejecución", "el servidor no devolvió conteos", listOf(
                "posible causa" to "el circuito no trae mediciones o el servicio las descartó",
            ))
        }
        return result
    }

    /** Estima el costo sin ejecutar ni cobrar. Requiere API key. */
    fun estimate(
        circuit: QuantumCircuit, shots: Int = 1024, service: String? = null,
    ): CreditQuote {
        val payload = request("POST", "/api-keys/calculate-credits", body = linkedMapOf(
            "servicio" to service, "shots" to shots, "numQubits" to circuit.qubitCount,
        )) as? Map<*, *> ?: emptyMap<String, Any?>()
        val quote = CreditQuote(payload.entries.associate { it.key.toString() to it.value })
        logger.success("costo", "estimación obtenida", listOf(
            "cúbits" to circuit.qubitCount.toString(),
            "disparos" to shots.toString(),
            "servicio" to (service ?: "por omisión"),
            "créditos" to (quote.credits?.toString() ?: "no reportado por el servidor"),
        ))
        return quote
    }

    // --- Credencial ---------------------------------------------------------------

    /** Comprueba que la credencial sirve, sin gastar créditos. */
    fun validateCredential() {
        try {
            when (credential.kind) {
                CredentialKind.NONE -> throw MissingCredential()
                CredentialKind.API_KEY -> {
                    request("POST", "/api-keys/calculate-credits", body = linkedMapOf(
                        "servicio" to null, "shots" to 1, "numQubits" to 1,
                    ))
                    logger.success("credencial", "API key válida", listOf(
                        "backend" to backend.name,
                        "clave" to credential.redacted,
                        "costo de validar" to "ninguno",
                    ))
                }
                CredentialKind.BEARER -> {
                    val user = accountMe()
                    logger.success("credencial", "sesión válida", listOf(
                        "usuario" to ((user["first_name"] ?: user["email"] ?: "").toString()),
                        "correo" to ((user["email"] ?: "").toString()),
                    ))
                }
            }
        } catch (error: HarmoniQException) {
            logger.failure("credencial", "la credencial no sirve",
                listOf("causa" to (error.message ?: ""), "sugerencia" to hintFor(error)))
            throw error
        }
    }

    fun isCredentialValid(): Boolean = try {
        validateCredential(); true
    } catch (error: HarmoniQException) {
        false
    }

    // --- Plataforma -----------------------------------------------------------------

    private fun asMap(value: Any?): Map<String, Any?> =
        (value as? Map<*, *>)?.entries?.associate { it.key.toString() to it.value } ?: emptyMap()

    fun accountMe(): Map<String, Any?> = asMap(request("GET", "/auth/me"))

    fun creditsBalance(): Map<String, Any?> = asMap(request("GET", "/payments/credit-balance"))

    fun workspacesList(): List<Any?> {
        val payload = request("GET", "/workspaces/")
        if (payload is List<*>) return payload
        val map = payload as? Map<*, *> ?: return emptyList()
        for (key in listOf("items", "results", "data", "workspaces")) {
            (map[key] as? List<*>)?.let { return it }
        }
        return emptyList()
    }

    fun workspaceUsage(workspaceId: String): Map<String, Any?> =
        asMap(request("GET", "/workspaces/$workspaceId/usage"))

    fun apiKeysList(): List<Any?> {
        val payload = request("GET", "/api-keys")
        if (payload is List<*>) return payload
        return (payload as? Map<*, *>)?.get("items") as? List<*> ?: emptyList()
    }

    fun apiKeysCreate(
        name: String, description: String? = null, workspaceId: String? = null,
    ): Map<String, Any?> = asMap(request("POST", "/api-keys", body = linkedMapOf(
        "name" to name, "description" to description, "workspace_id" to workspaceId,
    )))

    fun circuitsSave(
        circuit: QuantumCircuit, name: String,
        description: String? = null, isPrivate: Boolean = true,
    ): Map<String, Any?> = asMap(request("POST", "/backends/circuits",
        body = circuitCreateBody(circuit, name, description, isPrivate)))

    fun circuitsGet(circuitId: String): Map<String, Any?> =
        asMap(request("GET", "/backends/circuits/$circuitId"))

    /** Cierra el viaje redondo: lo del compositor vuelve a Kotlin. */
    fun circuitsLoad(circuitId: String): QuantumCircuit = circuitFromStored(circuitsGet(circuitId))

    fun jobsSubmit(
        circuitId: String, simulator: String, options: RunOptions? = null,
    ): Map<String, Any?> {
        val opts = options ?: RunOptions()
        return asMap(request("POST", "/backends/job", body = linkedMapOf(
            "circuit_id" to circuitId, "simulator_name" to simulator,
            "shots" to opts.shots, "priority" to opts.priority,
            "basis" to opts.basis, "simulation_method" to opts.method,
            "seed" to opts.seed,
        )))
    }

    // --- Interno ---------------------------------------------------------------------

    private fun prepare(circuit: QuantumCircuit, options: RunOptions): QuantumCircuit {
        try {
            circuit.validate()
        } catch (error: CircuitException) {
            logger.failure("circuito", "el circuito no pasó la validación local", listOf(
                "causa" to (error.message ?: ""),
                "nota" to "no se gastó ninguna llamada ni crédito",
            ))
            throw error
        }
        if (options.autoMeasure && !circuit.hasMeasurements) {
            logger.note("circuito", "el circuito no medía nada; se miden todos los cúbits",
                listOf("cúbits" to circuit.qubitCount.toString()), LogLevel.INFO)
            return QuantumCircuit.restoring(
                circuit.qubitCount, circuit.clbitCount,
                circuit.placedGates, circuit.measurements, circuit.name,
            ).measureAll()
        }
        return circuit
    }

    private fun executionPath(): String = when (credential.kind) {
        CredentialKind.API_KEY -> "/api-keys/backends"
        CredentialKind.BEARER -> "/backends/simulate"
        CredentialKind.NONE -> throw MissingCredential()
    }
}

private fun truncate(text: String, limit: Int = 600): String =
    if (text.length <= limit) text else text.take(limit) + "… (${text.length} caracteres)"

private fun detailFrom(raw: String): String? {
    val payload = try {
        Json.parse(raw)
    } catch (error: Exception) {
        return raw.trim().ifEmpty { null }
    }
    val map = payload as? Map<*, *> ?: return if (raw.isNotEmpty()) raw.trim() else null
    return when (val detail = map["detail"]) {
        is String -> detail
        is List<*> -> detail.joinToString("; ") {
            ((it as? Map<*, *>)?.get("msg") ?: it).toString()
        }
        else -> if (map.isNotEmpty()) jsonWrite(map) else null
    }
}

internal fun mapError(status: Int, raw: String, retryAfter: String?): HarmoniQException {
    val detail = detailFrom(raw)
    return when {
        status == 400 && detail?.lowercase()?.contains("insufficient") == true ->
            InsufficientCredits(detail)
        status == 400 -> InvalidRequest(detail)
        status == 401 -> InvalidAPIKey()
        status == 403 -> Forbidden(detail)
        status == 404 -> NotFound(detail)
        status == 422 -> InvalidRequest(detail)
        status == 429 -> RateLimited(retryAfter?.toDoubleOrNull())
        status in 500..599 -> ServerError(status, detail)
        else -> UnexpectedStatus(status, detail)
    }
}
