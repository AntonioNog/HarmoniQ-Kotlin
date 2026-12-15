import harmoniq.*
import java.io.File
fun main() {
    val t = File("/tmp/cero.hqc").readText()
    val d = fromHqc(t)
    println("  Kotlin      clbits=${d.circuit.clbitCount}  reescribe idéntico=${toHqc(d.circuit) == t}")
}
