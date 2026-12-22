<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="assets/encabezado-oscuro.svg">
    <img src="assets/encabezado-claro.svg" alt="HarmoniQ | Kotlin" width="820">
  </picture>
</p>

[![Pruebas](https://github.com/AntonioNog/HarmoniQ-Kotlin/actions/workflows/test.yml/badge.svg)](https://github.com/AntonioNog/HarmoniQ-Kotlin/actions/workflows/test.yml)
![Requisito](https://img.shields.io/badge/Kotlin-2.2%20%C2%B7%20JVM%2017-7293CB?style=flat&labelColor=3d4450)

# HarmoniQ para Kotlin

Librería de programación cuántica: construye circuitos, los valida, los dibuja,
los simula en tu máquina, los guarda en HQC, los ejecuta en un backend y
analiza los resultados.

**Trae un simulador local**, así que puedes ejecutar un circuito y ver su vector
de estado sin red, sin credenciales y sin costo.

HarmoniQ es **independiente del proveedor**. El lenguaje de circuitos no depende
de ningún servidor. Para ejecutar en remoto se elige un `Backend`; el que viene
listo es PlanQ.

Corre en la JVM y en Android, sin dependencias fuera de la librería estándar de
Kotlin.

## Instalación

```kotlin
repositories {
    mavenCentral()
    maven("https://jitpack.io")
}

dependencies {
    implementation("com.github.AntonioNog:HarmoniQ-Kotlin:1.1.0")
}
```

Para trabajar sobre una copia local, `./gradlew publishToMavenLocal` la publica en
tu máquina como `pro.dev.planq:harmoniq:1.1.0`.

Requiere JDK 17 o posterior. En Android, `minSdk 26`.

## Empezar: tres líneas

```kotlin
import harmoniq.*

val circuito = QuantumCircuit(2).h(0).cx(0, 1).measureAll()
val resultado = LocalSimulator(seed = 42).run(circuito, shots = 1024)
println(resultado.counts.histogram())
```

```
00  ████████████████  51.2%  524
11  ███████████████   48.8%  500
```

Nada de lo anterior toca la red.

## El código del compositor

Lo que la plataforma escribe en el panel de código corre tal cual con esta
librería:

```kotlin
import harmoniq.HarmoniQ
import kotlin.math.PI

fun main() {
    HarmoniQ.configure(apiKey = "qk_live_…")

    val circuit = HarmoniQ.Circuit(qubits = 2, bits = 2)
    circuit.h(0)
    circuit.crx(0, 1, PI / 2)
    circuit.measure(0, 0)
    circuit.measure(1, 1)

    val result = HarmoniQ.execute.circuit(circuit, shots = 1024, computer = "Hopper")
    println(result.counts.histogram())
}
```

La API key también se toma de la variable de entorno `HARMONIQ_API_KEY` si no
llamas a `configure`. Las computadoras son Hopper, Hermann y Harriet. Las llamadas a la red
bloquean: en Android van fuera del hilo principal.

## Circuitos

Los métodos encadenan y cada uno devuelve el circuito, así que se lee como la
secuencia que es:

```kotlin
val c = QuantumCircuit(3, name = "ejemplo")
    .h(0)
    .cx(0, 1)
    .rx(2, Math.PI / 4)
    .ccx(0, 1, 2)
    .barrier()
    .measureAll()

println(c.diagram())
c.validate()
```

```
q0 ├──H────●─────────●──┤
q1 ├───────X─────────●──┤
q2 ├──RX/4───────────X──┤
meas: 0,1,2
```

El vocabulario son las mismas 35 compuertas de los otros puertos:
`id x y z h s t sdg tdg sx sxdg rx ry rz p u cx swap rxx ryy rzz rzx iswap
ecr cxx rccx rc3x cmult barrier reset measure control if phase_disk q`.

Las controladas tienen método propio y viajan como su compuerta base con
controles: `cy cz ch csx cp crx cry crz ccz cswap`.

Hay circuitos armados: `QuantumCircuit.bell()`, `ghz(n)`, `uniform(n)`,
`qft(n)`, `rotation(theta)`.

**El cúbit 0 queda a la izquierda.** `x(0)` sobre dos cúbits da `"10"`, no
`"01"`. Los cinco puertos y el backend comparten esta convención, y el
diagnóstico la revisa contra el servidor porque un desacuerdo ahí invertiría en
silencio todos los resultados asimétricos.

## Simulador local

```kotlin
val sim = LocalSimulator(seed = 42)

val estado = sim.statevector(QuantumCircuit.bell())
println(estado.probability("00"))        // 0.5
println(estado.bloch(0))                 // (0.0, 0.0, 0.0)
println(estado.significantAmplitudes())  // 00 y 11

val rho = sim.densityMatrix(QuantumCircuit.bell(), NoiseModel(depolarizingTwo = 0.1))
println(rho.purity)                      // < 1: el ruido la ensucia
```

Con ruido el simulador pasa a matriz de densidad por sí solo. `NoiseModel`
acepta valores directos o se arma desde parámetros físicos de trampa de iones:

```kotlin
val ruido = NoiseModel.trappedIon(
    temperature = 2.0,
    magneticFieldStability = 0.98,
    laserIntensityNoise = 0.01,
)
```

El muestreo usa mulberry32, el mismo generador que los puertos de JavaScript y
C++, así que con la misma semilla los tres dan conteo por conteo el mismo
resultado. Python y Swift usan generadores distintos y por eso difieren; el
vector de estado y las probabilidades coinciden en los cinco.

## Resultados

```kotlin
val r = sim.run(QuantumCircuit.ghz(3).measureAll(), shots = 1000)

r.counts.total          // 1000
r.counts.mostLikely     // "000" o "111"
r.counts.ranked         // de mayor a menor, con probabilidad
r.counts.marginal(listOf(0))
r.counts.expectationZ(0)
r.counts.parity
r.counts.entropy
println(r.counts.histogram())
```

## Registro

```kotlin
val log = ConsoleLogger(LogLevel.DEBUG)
val cliente = HarmoniQClient(Credential.apiKey(clave), logger = log)
```

```
HarmoniQ 00:14:22.108 · red         enviando POST /api-keys/backends
    destino         PlanQ
    autenticación   API key
    cuerpo          241 B
HarmoniQ 00:14:22.661 ✓ red         POST /api-keys/backends → 200
    duración        553 ms
    respuesta       1.2 KB
```

`MemoryLogger` guarda los sucesos para adjuntarlos a un reporte y
`SilentLogger` no imprime nada. **La credencial nunca aparece en los
registros**: se imprime redactada (`apiKey(hq_abc123def…)`), incluso en nivel
`TRACE`, y tampoco viaja en la URL.

## Diagnóstico contra tu backend

```kotlin
println(diagnose(cliente).report)
```

```
┌─ Diagnóstico de HarmoniQ 1.1.0
│  backend      PlanQ (https://api-planq.dev.com.pro)
│  credencial   apiKey(hq_abc123def…)
├─
│  ✓ Configuración        PlanQ · https://api-planq.dev.com.pro  (0 ms)
│  ✓ Credencial           API key aceptada  (312 ms)
│  ✓ Estimación de costo  ≈ 4 créditos por 128 disparos  (189 ms)
│  – Saldo                el endpoint de saldo requiere sesión
│  ✓ Ejecución real       8 disparos · resultado 10  (1203 ms)
│  ✓ Orden de bits        coincide con el simulador local (cúbit 0 a la izquierda: 10)
├─
│  Todo en orden: la librería habla bien con el backend
└─
```

`diagnose(cliente, runLiveCircuit = false)` se salta el circuito real y no
consume créditos.

## Viaje redondo con el compositor

Lo que se guarda desde el compositor web vuelve a Kotlin con su rejilla intacta:

```kotlin
val guardado = cliente.circuitsSave(circuito, "mi circuito")
val vuelta = cliente.circuitsLoad(guardado["id"].toString())
println(vuelta.diagram())
```

## HQC, el formato nativo

Dos superficies sin pérdida, texto y JSON. Ver [HQC.md](HQC.md).

```kotlin
val texto = toHqc(circuito, run = RunOptions(shots = 512), meta = mapOf("autor" to "Antonio"))
val vuelta = fromHqc(texto).circuit

val json = toHqcJson(circuito)
val otra = fromHqcJson(json).circuit
```

```
harmoniq 1
circuit "ejemplo" qubits 2 clbits 2
meta autor="Antonio"

h       q0 @0,0
cx      q0 -> q1 @1,0
measure q0 q1 -> c0 c1

run shots=512 basis=Z method=auto priority=normal
```

Los archivos que escribe este puerto son **byte a byte idénticos** a los de
Python, en las dos superficies, sobre el corpus de prueba.

## OpenQASM, como puente

```kotlin
println(toOpenQasm(circuito))
```

Es una salida de ida, para llevar un circuito a otras herramientas.

## Pruebas

```bash
./gradlew test
```

142 pruebas: circuitos, conteos, registro, ruido, simulador, formato de red y
HQC, con regresión del caso `clbits 0`.

El contraste entre puertos vive fuera de la suite y se corre a mano:
los diagramas ASCII y los 50 000 ángulos de prueba salen idénticos a los de
Python, los ocho circuitos del corpus escriben el mismo `.hqc` y `.hqcj` byte
por byte, los cuerpos de petición coinciden con los de Python carácter por
carácter, y los conteos coinciden con los de JavaScript y C++ con semilla 42.

## Novedades de la 1.1.0

- **Quince compuertas con método propio**: `cy ch csx crx cry crz ccz cswap ryy
  rzx iswap ecr rccx rc3x`, y `cp` como nombre corto de `cphase`. El simulador
  las aplica exactas, con y sin ruido.
- **Guardar en la plataforma ya funciona**: la API exige un identificador por
  compuerta y la 1.0.0 no lo enviaba.
- **Se leen los circuitos del compositor con compuertas nuevas**, que la 1.0.0
  rechazaba (`cz`, `cswap`, `iswap`…).
- **`execute.circuit` y `configure`**: el código que escribe el compositor.
- **`HarmoniQ`**: el objeto de entrada, con `connect`, `signIn` y `local`, que los
  otros lenguajes ya tenían.
- **OpenQASM** descompone lo que `qelib1.inc` no trae en vez de fallar.

Nada de lo anterior cambia: un programa escrito para la 1.0.0 corre igual. Al
revés, un archivo HQC con `ryy`, `rzx`, `iswap` o `ecr` necesita la 1.1.0.

## Límites, sin adornos

- El simulador es de vector de estado, y con ruido de matriz de densidad: la
  memoria sube como 2ⁿ y 4ⁿ. En la práctica son unos 20 cúbits sin ruido y 10
  con ruido en una máquina de escritorio.
- No hay corrección de errores, ni transpilación, ni mapeo a topología.
- `toOpenQasm` es solo de salida; no se lee QASM.
- En la superficie de texto de HQC, un nombre de circuito con salto de línea
  no sobrevive la ida y vuelta (la de JSON sí). Es un límite del formato,
  compartido por los cinco puertos.
- El cliente habla con la API de PlanQ. Otro backend necesita su propio
  `Backend` y que su API acepte el mismo cuerpo.

## Autoría

Noguerón Méndez José Antonio — Fundador de PlanQ
nogueron.antonio@planq.com.blog

Apache License 2.0.
