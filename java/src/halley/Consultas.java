package halley;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Preguntas de los investigadores (C2).
 * Java arma la foto de la evidencia, exporta los hechos y llama a Prolog;
 * Prolog razona y devuelve estado, resumen y evidencia citada.
 */
public class Consultas {

    private final Config configuracion;
    private final BaseDatos bd;
    private final ExportadorHechos exportador;

    public Consultas(Config configuracion, BaseDatos bd) {
        this.configuracion = configuracion;
        this.bd = bd;
        this.exportador = new ExportadorHechos(configuracion, bd);
    }

    public static class Respuesta {
        public final int snapshot;
        public final int correccionHasta;
        public final String modo;
        public final String estado;
        public final List<String> resumen;
        public final List<Integer> evidenciaIds;
        public final String textoCompleto;
        public final long consultaId;

        public Respuesta(int snapshot, int correccionHasta, String modo, String estado,
                         List<String> resumen, List<Integer> evidenciaIds,
                         String textoCompleto, long consultaId) {
            this.snapshot = snapshot;
            this.correccionHasta = correccionHasta;
            this.modo = modo;
            this.estado = estado;
            this.resumen = resumen;
            this.evidenciaIds = evidenciaIds;
            this.textoCompleto = textoCompleto;
            this.consultaId = consultaId;
        }
    }

    public static class Reconstruccion {
        public final long consultaId;
        public final boolean igual;
        public final String respuestaGuardada;
        public final String respuestaNueva;
        public final List<String> diferencias;

        public Reconstruccion(long consultaId, boolean igual, String respuestaGuardada,
                              String respuestaNueva, List<String> diferencias) {
            this.consultaId = consultaId;
            this.igual = igual;
            this.respuestaGuardada = respuestaGuardada;
            this.respuestaNueva = respuestaNueva;
            this.diferencias = diferencias;
        }
    }

    private static final Map<String, String[]> PARAMETROS = new HashMap<>();

    static {
        PARAMETROS.put("quien_pudo_estar", new String[]{"modulo", "desde", "hasta"});
        PARAMETROS.put("donde_pudo_estar", new String[]{"persona", "hora"});
        PARAMETROS.put("recorrido_posible", new String[]{"origen", "destino", "minutos"});
        PARAMETROS.put("pudo_usar_tarjeta", new String[]{"persona", "puerta", "hora"});
    }

    public static boolean tipoValido(String tipo) {
        return PARAMETROS.containsKey(tipo);
    }

    /** Responde una pregunta nueva con la foto del segundo actual. */
    public Respuesta preguntar(String investigador, String tipo, Map<String, String> params,
                               String modo) throws Exception {
        return preguntarConSnapshot(investigador, tipo, params, modo, 0);
    }

    private static long contadorHechos = 0;

    private static synchronized long siguienteNumero() {
        contadorHechos++;
        return contadorHechos;
    }

    /**
     * Responde con una foto fija. Las ocho consultas simultáneas usan la misma
     * foto, así la misma pregunta da exactamente la misma respuesta (C4).
     * Cada consulta usa su propio archivo de hechos para poder correr en paralelo.
     */
    public Respuesta preguntarConSnapshot(String investigador, String tipo,
            Map<String, String> params, String modo, int snapshotForzado) throws Exception {
        if (!tipoValido(tipo)) {
            throw new IllegalArgumentException("Tipo de consulta no reconocido: " + tipo);
        }
        int snapshot = snapshotForzado > 0 ? snapshotForzado : bd.snapshotDelSegundo();
        boolean corregida = "CORREGIDA".equalsIgnoreCase(modo);
        int correccionHasta = corregida ? bd.maxCorreccion() : 0;

        String archivoHechos = "hechos_" + siguienteNumero() + "_" + System.nanoTime() + ".pl";
        ExportadorHechos.Exportado exportado;
        String salida;
        try {
            exportado = exportador.exportar(snapshot, correccionHasta, archivoHechos);
            salida = llamarProlog(archivoHechos, tipo, params);
        } finally {
            new File(configuracion.dirBuild, archivoHechos).delete();
        }

        List<String> resumen = new ArrayList<>();
        List<Integer> ids = new ArrayList<>();
        String estado = "no_se_puede_saber";
        StringBuilder completo = new StringBuilder();
        for (String linea : salida.split("\n")) {
            if (linea.isBlank()) {
                continue;
            }
            String[] partes = linea.split("\t", -1);
            if (partes[0].equals("ESTADO")) {
                estado = partes.length > 1 ? partes[1].trim() : estado;
                completo.append(linea).append('\n');
            } else if (partes[0].equals("RESUMEN")) {
                resumen.add(partes.length > 1 ? partes[1] : "");
                completo.append(linea).append('\n');
            } else if (partes[0].equals("EVID")) {
                completo.append(linea).append('\n');
                if (partes.length > 1) {
                    try {
                        int id = Integer.parseInt(partes[1].trim());
                        if (!ids.contains(id)) {
                            ids.add(id);
                        }
                    } catch (NumberFormatException ignorado) {
                        // línea de evidencia sin id numérico
                    }
                }
            }
            // los avisos de SWI-Prolog no forman parte de la respuesta
        }
        for (String nota : exportado.correccionesAplicadas) {
            resumen.add("[modo corregido] " + nota);
            completo.append("RESUMEN\t[modo corregido] ").append(nota).append('\n');
        }
        if (resumen.isEmpty()) {
            resumen.add("La evidencia no permite responder esa pregunta.");
        }

        StringBuilder idsBuilder = new StringBuilder();
        for (Integer id : ids) {
            if (idsBuilder.length() > 0) {
                idsBuilder.append(',');
            }
            idsBuilder.append(id);
        }
        String idsTexto = idsBuilder.toString();
        long consultaId = bd.guardarConsulta(investigador, tipo, parametrosDe(params),
                corregida ? "CORREGIDA" : "ORIGINAL", snapshot, correccionHasta,
                estado, completo.toString(), idsTexto);

        return new Respuesta(snapshot, correccionHasta, corregida ? "CORREGIDA" : "ORIGINAL",
                estado, resumen, ids, completo.toString(), consultaId);
    }

    private String llamarProlog(String archivoHechos, String tipo, Map<String, String> params)
            throws Exception {
        String[] nombres = PARAMETROS.get(tipo);
        List<String> comando = new ArrayList<>(Arrays.asList(
                configuracion.swipl, "-q",
                "-g", "consult('prolog/halley.pl'),consult('build/" + archivoHechos + "'),halley_go",
                "-t", "halt", "--", tipo));
        for (String nombre : nombres) {
            comando.add(params.getOrDefault(nombre, ""));
        }
        Procesos.Resultado r = Procesos.ejecutar(new File(configuracion.dirProyecto),
                comando, 60);
        if (r.codigo == -1) {
            throw new IllegalStateException(r.salida);
        }
        if (r.salida.contains("Warning") && r.salida.contains("Failed to apply"))
            System.err.println(r.salida);
        return r.salida;
    }

    /** Vuelve a ejecutar una consulta guardada con su misma foto y correcciones. */
    public Reconstruccion reconstruir(long consultaId) throws Exception {
        Modelo.ConsultaGuardada guardada = bd.consulta(consultaId);
        if (guardada == null) {
            throw new IllegalArgumentException("No existe la consulta " + consultaId);
        }
        Map<String, String> params = leerParametros(guardada.parametros);
        String archivoHechos = "hechos_rec_" + System.nanoTime() + ".pl";
        String nueva;
        ExportadorHechos.Exportado exportado;
        try {
            exportado = exportador.exportar(guardada.snapshot, guardada.correccionHasta,
                    archivoHechos);
            nueva = canonizar(llamarProlog(archivoHechos, guardada.tipo, params));
        } finally {
            new File(configuracion.dirBuild, archivoHechos).delete();
        }
        StringBuilder conNotas = new StringBuilder(nueva);
        for (String nota : exportado.correccionesAplicadas) {
            conNotas.append("RESUMEN\t[modo corregido] ").append(nota).append('\n');
        }
        String guardadaTexto = normalizar(guardada.respuesta);
        String nuevaTexto = normalizar(conNotas.toString());
        List<String> diferencias = new ArrayList<>();
        if (!guardadaTexto.equals(nuevaTexto)) {
            diferencias.add("La respuesta reconstruida no coincide con la guardada.");
        }
        return new Reconstruccion(consultaId, diferencias.isEmpty(), guardada.respuesta,
                conNotas.toString(), diferencias);
    }

    private static String normalizar(String texto) {
        StringBuilder sb = new StringBuilder();
        for (String linea : texto.split("\n")) {
            sb.append(linea.trim()).append('\n');
        }
        return sb.toString().trim();
    }

    /** Deja solo las líneas de respuesta (ESTADO, RESUMEN, EVID), sin avisos de SWI-Prolog. */
    private static String canonizar(String salida) {
        StringBuilder sb = new StringBuilder();
        for (String linea : salida.split("\n")) {
            if (linea.startsWith("ESTADO\t") || linea.startsWith("RESUMEN\t")
                    || linea.startsWith("EVID\t")) {
                sb.append(linea).append('\n');
            }
        }
        return sb.toString();
    }

    /**
     * Registra una corrección sin tocar el original. Si alguna consulta usó esa
     * evidencia, se avisa a su investigador (C4 + C5).
     */
    public long registrarCorreccion(int evidenciaId, String campo, String original,
                                    String nuevo, String motivo, String autor) throws Exception {
        if (evidenciaId <= 0) {
            throw new IllegalArgumentException("La evidencia indicada no existe");
        }
        String ref = bd.refDeEvidencia(evidenciaId);
        if (ref == null) {
            throw new IllegalArgumentException("No existe la evidencia " + evidenciaId);
        }
        long idCorreccion = bd.insertarCorreccion(evidenciaId, campo, original, nuevo, motivo, autor);
        for (Modelo.ConsultaGuardada c : bd.consultasVigentes()) {
            if (usaEvidencia(c, evidenciaId)) {
                bd.insertarAlerta(c.investigador, c.id,
                        "se registró la corrección " + idCorreccion + " sobre " + ref
                                + ", que su consulta usó; puede repetirla en modo corregido", 0);
            }
        }
        return idCorreccion;
    }

    private static boolean usaEvidencia(Modelo.ConsultaGuardada c, int evidenciaId) {
        if (c.evidenciaIds == null || c.evidenciaIds.isBlank()) {
            return false;
        }
        for (String s : c.evidenciaIds.split(",")) {
            try {
                if (Integer.parseInt(s.trim()) == evidenciaId) {
                    return true;
                }
            } catch (NumberFormatException ignorado) {
                // id no numérico: se ignora
            }
        }
        return false;
    }

    public static String parametrosDe(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : params.entrySet()) {
            if (e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(e.getKey()).append('=').append(e.getValue().trim());
        }
        return sb.toString();
    }

    public static Map<String, String> leerParametros(String texto) {
        Map<String, String> mapa = new LinkedHashMap<>();
        if (texto == null) {
            return mapa;
        }
        for (String parte : texto.split(";")) {
            int igual = parte.indexOf('=');
            if (igual > 0) {
                mapa.put(parte.substring(0, igual).trim(), parte.substring(igual + 1).trim());
            }
        }
        return mapa;
    }
}
