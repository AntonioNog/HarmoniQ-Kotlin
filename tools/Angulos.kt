import harmoniq.formatAngle

fun main() {
    val out = StringBuilder()
    generateSequence(::readLine).forEach { line ->
        val bits = line.trim().chunked(2).reversed().joinToString("").toULong(16).toLong()
        out.append(formatAngle(Double.fromBits(bits))).append('\n')
    }
    print(out)
}
