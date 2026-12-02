// Halley-7 : C3 Estación en vivo (Scala)
//
// El simulador genera lecturas nuevas (presencia, temperatura y tarjetas) y las
// agrega al final de datos/lecturas_en_vivo.csv. Java vigila ese archivo.
//
// Cola durable: antes de escribir en el CSV, la lectura se guarda en
// scala/cola_pendientes.jsonl. Solo se borra de la cola cuando la escritura en
// el CSV se confirmó. Si el CSV no está disponible, se reintenta y la lectura
// no se pierde.
//
// Uso:
//   scala-cli run scala/Simulador.scala -- datos/lecturas_en_vivo.csv scala/cola_pendientes.jsonl 2.0 80
// Argumentos: archivo CSV, archivo de cola, segundos entre lecturas, total.

import java.io.{File, FileOutputStream, OutputStreamWriter, PrintWriter}
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import scala.collection.mutable.ListBuffer
import scala.util.Random

object Simulador {

  val tarjetas = List("IV-07", "DV-02", "MR-03", "LP-04", "AK-05", "JS-01")
  val puertas = List(
    ("P2", "DOR", "LAB-A"),
    ("P3", "LAB-A", "LAB-B"),
    ("P4", "LAB-B", "GEN"),
    ("P5", "GEN", "RAD"),
    ("P7", "GEN", "ALM")
  )
  val modulos = List("COM", "DOR", "LAB-A", "LAB-B", "GEN", "RAD", "ALM")

  def main(args: Array[String]): Unit = {
    val archivoCsv = if (args.length > 0) args(0) else "datos/lecturas_en_vivo.csv"
    val archivoCola = if (args.length > 1) args(1) else "scala/cola_pendientes.jsonl"
    val intervalo = if (args.length > 2) args(2).toDouble else 2.0
    val total = if (args.length > 3) args(3).toInt else 80

    val azar = new Random()
    println("Simulador Halley-7: " + total + " lecturas cada " + intervalo + " s")
    println("CSV: " + archivoCsv)
    println("Cola durable: " + archivoCola)

    var numero = 0
    while (numero < total) {
      val lecturaId = "L-" + System.currentTimeMillis() + "-" + numero
      val hora = horaSimulada(numero)
      val linea = generarLectura(azar, lecturaId, hora, numero)

      agregarACola(archivoCola, linea)
      entregarPendientes(archivoCsv, archivoCola)
      println("generada " + lecturaId + " | " + linea)

      numero += 1
      Thread.sleep((intervalo * 1000).toLong)
    }

    entregarPendientes(archivoCsv, archivoCola)
    println("Simulador: terminadas " + total + " lecturas.")
  }

  /** Hora simulada: empieza 02:30 del 14/06/2041 y avanza 30 s por lectura. */
  def horaSimulada(numero: Int): String = {
    val baseSegundos = 2 * 3600 + 30 * 60 // 02:30:00
    val totalSegundos = baseSegundos + numero * 30
    val h = totalSegundos / 3600
    val m = (totalSegundos % 3600) / 60
    val s = totalSegundos % 60
    f"2041-06-14T$h%02d:$m%02d:$s%02d"
  }

  /** Genera una lectura variada: presencia, temperatura o tarjeta. */
  def generarLectura(azar: Random, lecturaId: String, hora: String, numero: Int): String = {
    numero % 3 match {
      case 0 =>
        // Orden fijo de módulos para que la demostración sea reproducible.
        val secuencia = List("GEN", "RAD", "ALM", "DOR", "LAB-B", "LAB-A", "COM")
        val modulo = secuencia((numero / 3) % secuencia.length)
        val personas = (numero / 3) % 4
        s"""{"lectura_id":"$lecturaId","ts":"$hora","tipo":"presencia","modulo":"$modulo","personas":$personas}"""
      case 1 =>
        val valor = if (azar.nextBoolean()) {
          BigDecimal(-7.0 + azar.nextDouble() * 6).setScale(1, BigDecimal.RoundingMode.HALF_UP).toDouble
        } else {
          BigDecimal(-38.0 + azar.nextDouble() * 2).setScale(1, BigDecimal.RoundingMode.HALF_UP).toDouble
        }
        val sensor = if (valor > -20) "T-ALM" else "T-EXT"
        s"""{"lectura_id":"$lecturaId","ts":"$hora","tipo":"temperatura","sensor":"$sensor","valor":$valor}"""
      case _ =>
        val tarjeta = tarjetas(azar.nextInt(tarjetas.length))
        val tupla = puertas(azar.nextInt(puertas.length))
        val puerta = tupla._1
        val desde = tupla._2
        val hacia = tupla._3
        val resultado = if (azar.nextInt(10) == 0) "DENEGADO" else "OK"
        s"""{"lectura_id":"$lecturaId","ts":"$hora","tipo":"tarjeta","tarjeta":"$tarjeta","puerta":"$puerta","desde":"$desde","hacia":"$hacia","resultado":"$resultado"}"""
    }
  }

  // -------------------------------------------------------------------------
  // Cola durable
  // -------------------------------------------------------------------------

  def agregarACola(archivoCola: String, linea: String): Unit = {
    val archivo = new File(archivoCola)
    crearCarpeta(archivo)
    val salida = new PrintWriter(new OutputStreamWriter(
      new FileOutputStream(archivo, true), StandardCharsets.UTF_8))
    try {
      salida.println(linea)
    } finally {
      salida.close()
    }
  }

  /** Crea la carpeta del archivo si todavía no existe. */
  def crearCarpeta(archivo: File): Unit = {
    val carpeta = archivo.getParentFile
    if (carpeta != null && !carpeta.exists()) {
      carpeta.mkdirs()
    }
  }

  /**
   * Intenta entregar todas las lecturas pendientes al CSV.
   * Solo borra de la cola las que se escribieron con éxito.
   */
  def entregarPendientes(archivoCsv: String, archivoCola: String): Unit = {
    val cola = new File(archivoCola)
    if (!cola.exists()) {
      return
    }
    val lineas = Files.readAllLines(Paths.get(archivoCola), StandardCharsets.UTF_8)
    val restantes = ListBuffer[String]()
    var pendientes = 0
    var i = 0
    while (i < lineas.size()) {
      val linea = lineas.get(i)
      if (linea.trim.nonEmpty) {
        pendientes += 1
        if (!escribirEnCsv(archivoCsv, linea)) {
          restantes += linea
        }
      }
      i += 1
    }
    if (pendientes == 0) {
      cola.delete()
      return
    }
    if (restantes.isEmpty) {
      if (!cola.delete()) {
        println("AVISO: no se pudo borrar la cola ya entregada " + archivoCola)
      }
    } else {
      Files.write(Paths.get(archivoCola), restantes.mkString("", "\n", "\n")
        .getBytes(StandardCharsets.UTF_8))
      println("AVISO: " + restantes.size + " lecturas siguen en la cola; se reintentará")
    }
  }

  /** Escribe una línea en el CSV. Devuelve true solo si la escritura se confirmó. */
  def escribirEnCsv(archivoCsv: String, linea: String): Boolean = {
    try {
      val archivo = new File(archivoCsv)
      crearCarpeta(archivo)
      val salida = new PrintWriter(new OutputStreamWriter(
        new FileOutputStream(archivo, true), StandardCharsets.UTF_8))
      try {
        salida.println(linea)
        salida.flush()
      } finally {
        salida.close()
      }
      true
    } catch {
      case _: Exception => false
    }
  }
}
