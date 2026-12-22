package harmoniq

/**
 * Puerta de entrada, con los nombres que escribe el compositor de PlanQ:
 *
 * ```kotlin
 * import harmoniq.HarmoniQ
 *
 * fun main() {
 *     HarmoniQ.configure(apiKey = "qk_live_…")
 *
 *     val circuit = HarmoniQ.Circuit(qubits = 2, bits = 2)
 *     circuit.h(0)
 *     circuit.cx(0, 1)
 *
 *     val result = HarmoniQ.execute.circuit(circuit, shots = 1024, computer = "Hopper")
 *     println(result.counts.histogram())
 * }
 * ```
 *
 * Las llamadas a la red bloquean: en Android van fuera del hilo principal.
 */
object HarmoniQ {
    const val VERSION = LIBRARY_VERSION

    /** De aquí sale la API key cuando no se llamó a [configure]. */
    const val API_KEY_VARIABLE = "HARMONIQ_API_KEY"

    @Volatile
    private var current: HarmoniQClient? = null

    /** Ejecución directa con la credencial de [configure]. */
    val execute = Execute

    /** Circuito vacío. */
    @Suppress("FunctionName")
    fun Circuit(qubits: Int, bits: Int = qubits, name: String? = null) =
        QuantumCircuit(qubits, bits, name)

    /** Deja lista la credencial que usa [execute]. No llama a la red. */
    fun configure(
        apiKey: String, backend: Backend = PLANQ, logger: LogHandler = ConsoleLogger(),
    ): HarmoniQClient {
        if (apiKey.isBlank()) throw MissingCredential()
        return HarmoniQClient(Credential.apiKey(apiKey.trim()), backend, logger)
            .also { current = it }
    }

    /** Conecta con una API key y la valida. La validación no consume créditos. */
    fun connect(
        apiKey: String, backend: Backend = PLANQ, logger: LogHandler = ConsoleLogger(),
        validate: Boolean = true,
    ): HarmoniQClient {
        if (apiKey.isBlank()) throw InvalidAPIKey()
        val client = HarmoniQClient(Credential.apiKey(apiKey.trim()), backend, logger)
        if (validate) client.validateCredential()
        return client
    }

    /** Inicia sesión y devuelve el cliente listo. */
    fun signIn(
        email: String, password: String, backend: Backend = PLANQ,
        logger: LogHandler = ConsoleLogger(),
    ): HarmoniQClient {
        val token = HarmoniQClient(Credential.none(), backend, logger).request(
            "POST", "/auth/login", form = mapOf("username" to email, "password" to password),
        ) as? Map<*, *>
        val access = token?.get("access_token") as? String
            ?: throw DecodingException("la sesión no trae access_token")
        return HarmoniQClient(Credential.bearer(access), backend, logger)
    }

    /** Simulador en el dispositivo: sin red, sin credenciales y sin costo. */
    fun local(seed: Int? = null) = LocalSimulator(seed)

    internal fun defaultClient(): HarmoniQClient =
        current ?: configure(System.getenv(API_KEY_VARIABLE).orEmpty())

    object Execute {
        /** Ejecuta el circuito en una computadora de PlanQ y devuelve los conteos. */
        fun circuit(
            circuit: QuantumCircuit, shots: Int = 1024, computer: String? = null,
            options: RunOptions = RunOptions(),
        ): RunResult =
            defaultClient().run(circuit, options = options.copy(shots = shots, service = computer))
    }
}
