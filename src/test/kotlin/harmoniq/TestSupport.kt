package harmoniq

/** Solo para las pruebas: expone lo interno del paquete. */
fun jsonWriteForTest(value: Any?): String = jsonWrite(value)

fun mapErrorForTest(status: Int, raw: String, retryAfter: String?): HarmoniQException =
    mapError(status, raw, retryAfter)
