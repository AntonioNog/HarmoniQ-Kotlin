import harmoniq.*
import kotlin.math.PI

fun corpus(): List<Triple<String, QuantumCircuit, Triple<RunOptions?, NoiseModel?, Map<String,String>?>>> {
    val vacio = Triple<RunOptions?, NoiseModel?, Map<String,String>?>(null, null, null)

    val todas = QuantumCircuit(4, name = "Todas")
    todas.i(0).x(0).y(1).z(2).h(3).s(0).sdg(1).t(2).tdg(3).sx(0).sxdg(1)
    todas.rx(0, PI/3).ry(1, -PI/6).rz(2, 0.1234567890123).phase(3, PI/16)
    todas.u(0, PI/2, -PI/4, 1e-7)
    todas.cx(0, 1).cz(1, 2).swap(2, 3).rxx(0, 1, PI/8).rzz(2, 3, -2.5)
    todas.ccx(0, 1, 2).cphase(1, 2, PI/12).barrier().reset(3)
    todas.measure(0, 0).measure(3, 1)

    val estructura = QuantumCircuit(3, 5, name = "Estructura \"rara\"\\x")
    estructura.h(0).barrier().reset(1).cx(0, 2).barrier().measureAll()

    val conTodo = QuantumCircuit(2, name = "Con todo")
    conTodo.h(0).cx(0, 1).measureAll()

    return listOf(
        Triple("bell", QuantumCircuit.bell(), vacio),
        Triple("ghz5", QuantumCircuit.ghz(5), vacio),
        Triple("uniform3", QuantumCircuit.uniform(3), vacio),
        Triple("qft5", QuantumCircuit.qft(5), vacio),
        Triple("rotation", QuantumCircuit.rotation(0.7), vacio),
        Triple("todas", todas, vacio),
        Triple("estructura", estructura, vacio),
        Triple("contodo", conTodo, Triple(
            RunOptions(shots = 4096, basis = "X", method = "statevector", priority = "high",
                service = "Curiosity", seed = 20261214, workspaceId = "3f2a1c7e-9b4d-4e8a-9f12-7c5b6d8e0a31"),
            NoiseModel(0.001, 0.02, 0.003, 0.0004, 0.05),
            mapOf("autor" to "Antonio", "nota" to "con \"comillas\" y \\barra"),
        )),
    )
}

fun main() {
    val salida = StringBuilder()
    for ((nombre, c, extra) in corpus()) {
        val (run, noise, meta) = extra
        salida.append("===== $nombre .hqc =====\n")
        salida.append(toHqc(c, run, noise, meta))
        salida.append("===== $nombre .hqcj =====\n")
        salida.append(toHqcJson(c, run, noise, meta))
    }
    print(salida)
}
