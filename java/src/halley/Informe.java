package halley;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Informe del caso (C6). Se arma desde la base de datos: fuentes, custodia,
 * problemas, línea de tiempo, consultas con su evidencia, correcciones,
 * alertas y lecturas en vivo. Los límites de la evidencia se dicen por escrito.
 */
public class Informe {

    private final Config configuracion;
    private final BaseDatos bd;

    public Informe(Config configuracion, BaseDatos bd) {
        this.configuracion = configuracion;
        this.bd = bd;
    }

    public String generar() throws Exception {
        StringBuilder sb = new StringBuilder();
        String generado = LocalDateTime.now().format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));

        sb.append("==========================================================\n");
        sb.append(" INFORME DEL CASO HALLEY-7 - lo que pasó durante la tormenta\n");
        sb.append("==========================================================\n");
        sb.append("Generado: ").append(generado).append(" (hora local)\n");
        sb.append("Sistema forense académico: Java + Haskell + Prolog + Scala + MySQL\n\n");

        sb.append("1. FUENTES DE EVIDENCIA\n");
        sb.append("----------------------------------------------------------\n");
        for (Modelo.Fuente f : bd.fuentes()) {
            sb.append("- ").append(f.nombre)
              .append(" | sha256=").append(f.sha256, 0, 16).append("...")
              .append(" | líneas=").append(f.lineas)
              .append(" | importada=").append(f.importadaEn).append('\n');
        }

        sb.append("\n2. CUSTODIA (cadena de hashes SHA-256)\n");
        sb.append("----------------------------------------------------------\n");
        List<String> cadena = bd.verificarCadena();
        sb.append("- Filas de evidencia: ").append(bd.contar("evidencia")).append('\n');
        sb.append("- Resultado de la verificación: ").append(String.join("; ", cadena)).append('\n');

        sb.append("\n3. PROBLEMAS DETECTADOS EN LAS FUENTES\n");
        sb.append("----------------------------------------------------------\n");
        for (Modelo.Problema p : bd.problemas()) {
            sb.append("- [").append(p.tipo).append("] ").append(p.ref)
              .append(": ").append(p.detalle).append('\n');
        }

        sb.append("\n4. LÍNEA DE TIEMPO UNIFICADA (UTC)\n");
        sb.append("----------------------------------------------------------\n");
        for (Modelo.Evento e : bd.timeline("0000", "9999")) {
            sb.append(e.ts).append(" | ").append(e.ref).append(" | ").append(e.tipo);
            if (e.persona != null) {
                sb.append(" | tarjeta/persona=").append(e.persona);
            }
            if (e.modulo != null) {
                sb.append(" | módulo=").append(e.modulo);
            }
            if (e.puerta != null) {
                sb.append(" | puerta=").append(e.puerta);
            }
            if (e.enVivo) {
                sb.append(" | EN VIVO");
            }
            sb.append("\n    ").append(e.detalle).append('\n');
        }

        sb.append("\n5. CONSULTAS DE LOS INVESTIGADORES\n");
        sb.append("----------------------------------------------------------\n");
        List<Modelo.ConsultaGuardada> consultas = bd.consultas();
        if (consultas.isEmpty()) {
            sb.append("- Todavía no se registraron consultas.\n");
        }
        for (Modelo.ConsultaGuardada c : consultas) {
            sb.append("- Consulta #").append(c.id).append(" de ").append(c.investigador)
              .append(" | ").append(c.tipo).append(" | parámetros: ").append(c.parametros)
              .append(" | modo: ").append(c.modo).append(" | foto: ").append(c.snapshot)
              .append(" | correcciones hasta: ").append(c.correccionHasta)
              .append(" | estado: ").append(c.estado).append('\n');
            sb.append("    Evidencia citada: ").append(describirEvidencia(c.evidenciaIds)).append('\n');
            for (String linea : c.respuesta.split("\n")) {
                if (linea.startsWith("RESUMEN\t")) {
                    sb.append("    ").append(linea.substring(8)).append('\n');
                }
            }
        }

        sb.append("\n6. CORRECCIONES (guardadas aparte; los originales no se tocan)\n");
        sb.append("----------------------------------------------------------\n");
        List<Modelo.Correccion> correcciones = bd.correccionesHasta(Integer.MAX_VALUE);
        if (correcciones.isEmpty()) {
            sb.append("- No hay correcciones registradas.\n");
        }
        for (Modelo.Correccion c : correcciones) {
            sb.append("- Corrección #").append(c.id).append(" sobre ")
              .append(bd.refDeEvidencia(c.evidenciaId)).append(" | campo: ")
              .append(c.campo).append(" | original: ").append(c.valorOriginal)
              .append(" | nuevo: ").append(c.valorNuevo).append(" | motivo: ")
              .append(c.motivo).append(" | autor: ").append(c.autor).append('\n');
        }

        sb.append("\n7. ALERTAS EMITIDAS\n");
        sb.append("----------------------------------------------------------\n");
        sb.append("- Alertas totales: ").append(bd.contar("alerta")).append('\n');
        for (String alerta : bd.todasLasAlertas(30)) {
            sb.append("- ").append(alerta).append('\n');
        }

        sb.append("\n8. LECTURAS EN VIVO\n");
        sb.append("----------------------------------------------------------\n");
        sb.append("- Lecturas en vivo guardadas: ").append(bd.contar("lectura_vivo")).append('\n');
        for (Modelo.Evento e : bd.eventosVivo(10)) {
            sb.append("  ").append(e.ts).append(" | ").append(e.tipo)
              .append(" | ").append(e.detalle).append('\n');
        }

        sb.append("\n9. LÍMITES DE LA EVIDENCIA (lo que NO se puede afirmar)\n");
        sb.append("----------------------------------------------------------\n");
        sb.append("- El titular de una tarjeta no prueba quién la llevaba.\n");
        sb.append("- El sensor de presencia cuenta personas pero no las identifica.\n");
        sb.append("- Durante el corte (01:40 a 02:15 según energia.json) los lectores\n");
        sb.append("  y sensores no registraron: en ese lapso la respuesta honesta es\n");
        sb.append("  'no se puede saber'.\n");
        sb.append("- La desaparición de Irene Valcárcel no está probada por los registros;\n");
        sb.append("  la evidencia solo muestra posibilidades y testimonios.\n");
        sb.append("- Este informe describe lo que la evidencia permite afirmar y también\n");
        sb.append("  lo que no permite afirmar.\n");

        File destino = new File(configuracion.dirProyecto, "informe_halley7.txt");
        Files.writeString(destino.toPath(), sb.toString(), StandardCharsets.UTF_8);
        return destino.getPath();
    }

    private String describirEvidencia(String ids) throws Exception {
        if (ids == null || ids.isBlank()) {
            return "(ninguna)";
        }
        StringBuilder sb = new StringBuilder();
        for (String id : ids.split(",")) {
            try {
                String ref = bd.refDeEvidencia(Integer.parseInt(id.trim()));
                if (ref != null) {
                    if (sb.length() > 0) {
                        sb.append(", ");
                    }
                    sb.append(ref);
                }
            } catch (NumberFormatException ignorado) {
                // id no numérico
            }
        }
        return sb.length() == 0 ? "(ninguna)" : sb.toString();
    }
}
