package halley;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Servidor web local. Sirve una sola página y una API JSON para que los
 * cuatro investigadores usen el sistema desde el navegador (C4).
 */
public class Servidor {

    private final Config configuracion;
    private final BaseDatos bd;
    private final Consultas consultas;
    private final EnVivo enVivo;
    private final Informe informe;

    private Process procesoSimulador;
    private String avisoSimulador = "detenido";

    public Servidor(Config configuracion, BaseDatos bd, Consultas consultas,
                    EnVivo enVivo, Informe informe) {
        this.configuracion = configuracion;
        this.bd = bd;
        this.consultas = consultas;
        this.enVivo = enVivo;
        this.informe = informe;
    }

    public void iniciar() throws Exception {
        HttpServer servidor = HttpServer.create(
                new InetSocketAddress("127.0.0.1", configuracion.puertoHttp), 0);
        /* Una sola "puerta": miramos la dirección y llamamos al método correcto.
           Si algo falla, el error se responde como JSON 500. */
        servidor.createContext("/", new HttpHandler() {
            public void handle(HttpExchange ex) {
                try {
                    atender(ex);
                } catch (Exception e) {
                    responderError(ex, e);
                }
            }
        });
        servidor.setExecutor(Executors.newFixedThreadPool(12));
        servidor.start();
        System.out.println("Abre en el navegador: http://127.0.0.1:" + configuracion.puertoHttp);
    }

    private void atender(HttpExchange ex) throws Exception {
        String ruta = ex.getRequestURI().getPath();
        if (ruta.equals("/api/estado")) {
            estado(ex);
        } else if (ruta.equals("/api/fuentes")) {
            fuentes(ex);
        } else if (ruta.equals("/api/problemas")) {
            problemas(ex);
        } else if (ruta.equals("/api/timeline")) {
            timeline(ex);
        } else if (ruta.equals("/api/personas")) {
            personas(ex);
        } else if (ruta.equals("/api/puertas")) {
            puertas(ex);
        } else if (ruta.equals("/api/preguntar")) {
            preguntar(ex);
        } else if (ruta.equals("/api/consultas")) {
            consultas(ex);
        } else if (ruta.equals("/api/alertas")) {
            alertas(ex);
        } else if (ruta.equals("/api/corregir")) {
            corregir(ex);
        } else if (ruta.equals("/api/correcciones")) {
            correcciones(ex);
        } else if (ruta.equals("/api/reconstruir")) {
            reconstruir(ex);
        } else if (ruta.equals("/api/concurrencia")) {
            concurrencia(ex);
        } else if (ruta.equals("/api/informe")) {
            generarInforme(ex);
        } else if (ruta.equals("/api/vivo")) {
            vivo(ex);
        } else if (ruta.equals("/api/simulador")) {
            simulador(ex);
        } else {
            raiz(ex);
        }
    }

    private void responderError(HttpExchange ex, Exception e) {
        try {
            String mensaje = error("error interno: " + e.getMessage());
            byte[] bytes = mensaje.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(500, bytes.length);
            try (OutputStream salida = ex.getResponseBody()) {
                salida.write(bytes);
            }
        } catch (Exception ignorado) {
            // la conexión ya se cerró
        }
        e.printStackTrace();
    }

    // -----------------------------------------------------------------------
    // Página principal
    // -----------------------------------------------------------------------

    private void raiz(HttpExchange ex) {
        try {
            File pagina = new File(configuracion.dirProyecto, "web/index.html");
            if (!pagina.exists()) {
                responderTexto(ex, 500, "Falta el archivo web/index.html");
                return;
            }
            byte[] bytes = Files.readAllBytes(pagina.toPath());
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream salida = ex.getResponseBody()) {
                salida.write(bytes);
            }
        } catch (Exception e) {
            responderTexto(ex, 500, "Error al leer la página: " + e.getMessage());
        }
    }

    // -----------------------------------------------------------------------
    // API de lectura
    // -----------------------------------------------------------------------

    private void estado(HttpExchange ex) throws Exception {
        JsonObject o = new JsonObject();
        o.addProperty("fuentes", bd.contar("fuente"));
        o.addProperty("evidencia", bd.contar("evidencia"));
        o.addProperty("eventos", bd.contar("evento"));
        o.addProperty("problemas", bd.contar("problema"));
        o.addProperty("consultas", bd.contar("consulta"));
        o.addProperty("alertas", bd.contar("alerta"));
        o.addProperty("lecturasVivo", bd.contar("lectura_vivo"));
        o.addProperty("lecturasGuardadas", enVivo.lecturasGuardadas());
        o.addProperty("lecturasRechazadas", enVivo.lecturasRechazadas());
        List<String> cadena = bd.verificarCadena();
        o.addProperty("cadena", cadena.get(0));
        o.addProperty("cadenaErrores", cadena.size() - 1);
        o.addProperty("simulador", estadoSimulador());
        JsonArray avisos = new JsonArray();
        for (String aviso : enVivo.ultimosAvisos()) {
            avisos.add(aviso);
        }
        o.add("avisos", avisos);
        responderJson(ex, 200, o.toString());
    }

    private void fuentes(HttpExchange ex) throws Exception {
        JsonArray lista = new JsonArray();
        for (Modelo.Fuente f : bd.fuentes()) {
            JsonObject o = new JsonObject();
            o.addProperty("nombre", f.nombre);
            o.addProperty("ruta", f.ruta);
            o.addProperty("sha256", f.sha256);
            o.addProperty("lineas", f.lineas);
            o.addProperty("importadaEn", f.importadaEn);
            lista.add(o);
        }
        responderJson(ex, 200, lista.toString());
    }

    private void problemas(HttpExchange ex) throws Exception {
        JsonArray lista = new JsonArray();
        for (Modelo.Problema p : bd.problemas()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id);
            o.addProperty("fuente", p.fuente);
            o.addProperty("ref", p.ref);
            o.addProperty("tipo", p.tipo);
            o.addProperty("detalle", p.detalle);
            lista.add(o);
        }
        responderJson(ex, 200, lista.toString());
    }

    private void timeline(HttpExchange ex) throws Exception {
        Map<String, String> q = parametrosConsulta(ex);
        String desde = q.getOrDefault("desde", "0000");
        String hasta = q.getOrDefault("hasta", "9999");
        JsonArray lista = new JsonArray();
        for (Modelo.Evento e : bd.timeline(desde, hasta)) {
            lista.add(eventoJson(e));
        }
        responderJson(ex, 200, lista.toString());
    }

    private void personas(HttpExchange ex) throws Exception {
        JsonArray lista = new JsonArray();
        for (Modelo.Persona p : bd.personas()) {
            JsonObject o = new JsonObject();
            o.addProperty("tarjeta", p.tarjeta);
            o.addProperty("nombre", p.nombre);
            o.addProperty("cargo", p.cargo);
            o.addProperty("accesos", p.accesos);
            lista.add(o);
        }
        responderJson(ex, 200, lista.toString());
    }

    private void puertas(HttpExchange ex) throws Exception {
        JsonArray lista = new JsonArray();
        for (Modelo.Puerta p : bd.puertas()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", p.id);
            o.addProperty("modulo1", p.modulo1);
            o.addProperty("modulo2", p.modulo2);
            o.addProperty("lector", p.lector);
            lista.add(o);
        }
        responderJson(ex, 200, lista.toString());
    }

    private void consultas(HttpExchange ex) throws Exception {
        Map<String, String> q = parametrosConsulta(ex);
        String investigador = q.getOrDefault("investigador", "");
        JsonArray lista = new JsonArray();
        for (Modelo.ConsultaGuardada c : bd.consultas()) {
            if (!investigador.isEmpty() && !c.investigador.equalsIgnoreCase(investigador)) {
                continue;
            }
            lista.add(consultaJson(c));
        }
        responderJson(ex, 200, lista.toString());
    }

    // -----------------------------------------------------------------------
    // API de preguntas y alertas (C2 y C4)
    // -----------------------------------------------------------------------

    private void preguntar(HttpExchange ex) throws Exception {
        JsonObject cuerpo = leerCuerpo(ex);
        String investigador = cadena(cuerpo, "investigador", "investigador");
        String tipo = cadena(cuerpo, "tipo", "");
        if (!Consultas.tipoValido(tipo)) {
            responderJson(ex, 400, error("tipo de consulta no reconocido"));
            return;
        }
        String modo = "CORREGIDA".equalsIgnoreCase(cadena(cuerpo, "modo", ""))
                ? "CORREGIDA" : "ORIGINAL";
        Map<String, String> params = new LinkedHashMap<>();
        for (String campo : camposDe(tipo)) {
            String valor = cadena(cuerpo, campo, "");
            if (campo.equals("desde") || campo.equals("hasta") || campo.equals("hora")) {
                valor = fechaCompleta(valor);
            }
            params.put(campo, valor);
        }
        Consultas.Respuesta r = consultas.preguntar(investigador, tipo, params, modo);
        responderJson(ex, 200, respuestaJson(r).toString());
    }

    /**
     * Acepta "01:30" o "01:30:00" y lo convierte a la fecha del caso
     * (2041-06-14). También acepta la fecha completa.
     */
    static String fechaCompleta(String valor) {
        String t = valor.trim();
        if (t.matches("\\d{1,2}:\\d{2}(:\\d{2})?")) {
            String[] partes = t.split(":");
            return "2041-06-14T" + String.format("%02d", Integer.parseInt(partes[0]))
                    + ":" + partes[1] + ":" + (partes.length > 2 ? partes[2] : "00");
        }
        if (t.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}")) {
            return t + ":00";
        }
        return t;
    }

    private void alertas(HttpExchange ex) throws Exception {
        Map<String, String> q = parametrosConsulta(ex);
        String investigador = q.getOrDefault("investigador", "");
        JsonArray lista = new JsonArray();
        for (Modelo.Alerta a : bd.alertasPendientes(investigador)) {
            JsonObject o = new JsonObject();
            o.addProperty("id", a.id);
            o.addProperty("consultaId", a.consultaId);
            o.addProperty("motivo", a.motivo);
            o.addProperty("creadaEn", a.creadaEn);
            lista.add(o);
        }
        if ("1".equals(q.get("marcar")) && !investigador.isEmpty()) {
            bd.marcarAlertasEntregadas(investigador);
        }
        responderJson(ex, 200, lista.toString());
    }

    private void reconstruir(HttpExchange ex) throws Exception {
        JsonObject cuerpo = leerCuerpo(ex);
        long id = cuerpo.has("consultaId") ? cuerpo.get("consultaId").getAsLong() : 0;
        if (id <= 0) {
            responderJson(ex, 400, error("indica el número de consulta"));
            return;
        }
        Consultas.Reconstruccion r = consultas.reconstruir(id);
        JsonObject o = new JsonObject();
        o.addProperty("consultaId", r.consultaId);
        o.addProperty("igual", r.igual);
        o.addProperty("respuestaGuardada", r.respuestaGuardada);
        o.addProperty("respuestaNueva", r.respuestaNueva);
        JsonArray diferencias = new JsonArray();
        for (String d : r.diferencias) {
            diferencias.add(d);
        }
        o.add("diferencias", diferencias);
        responderJson(ex, 200, o.toString());
    }

    /** Ocho consultas simultáneas con la misma foto deben dar la misma respuesta. */
    private void concurrencia(HttpExchange ex) throws Exception {
        JsonObject cuerpo = leerCuerpo(ex);
        String tipo = cadena(cuerpo, "tipo", "quien_pudo_estar");
        if (!Consultas.tipoValido(tipo)) {
            responderJson(ex, 400, error("tipo de consulta no reconocido"));
            return;
        }
        String modo = "CORREGIDA".equalsIgnoreCase(cadena(cuerpo, "modo", ""))
                ? "CORREGIDA" : "ORIGINAL";
        Map<String, String> params = new LinkedHashMap<>();
        for (String campo : camposDe(tipo)) {
            String valor = cadena(cuerpo, campo, "");
            if (campo.equals("desde") || campo.equals("hasta") || campo.equals("hora")) {
                valor = fechaCompleta(valor);
            }
            params.put(campo, valor);
        }
        int snapshot = bd.snapshotDelSegundo();

        ExecutorService grupo = Executors.newFixedThreadPool(8);
        List<Future<Consultas.Respuesta>> futuros = new ArrayList<>();
        final long inicio = System.currentTimeMillis();
        for (int i = 1; i <= 8; i++) {
            final int numero = i;
            Callable<Consultas.Respuesta> tarea = new Callable<Consultas.Respuesta>() {
                public Consultas.Respuesta call() throws Exception {
                    return consultas.preguntarConSnapshot(
                            "investigador-" + numero, tipo, params, modo, snapshot);
                }
            };
            futuros.add(grupo.submit(tarea));
        }
        grupo.shutdown();

        JsonArray resultados = new JsonArray();
        String primera = null;
        boolean iguales = true;
        for (Future<Consultas.Respuesta> futuro : futuros) {
            Consultas.Respuesta r = futuro.get();
            String normal = normalizarRespuesta(r);
            if (primera == null) {
                primera = normal;
            } else if (!primera.equals(normal)) {
                iguales = false;
            }
            JsonObject o = new JsonObject();
            o.addProperty("estado", r.estado);
            o.addProperty("consultaId", r.consultaId);
            o.addProperty("resumen", String.join(" | ", r.resumen));
            resultados.add(o);
        }
        JsonObject o = new JsonObject();
        o.addProperty("snapshot", snapshot);
        o.addProperty("iguales", iguales);
        o.addProperty("milisegundos", System.currentTimeMillis() - inicio);
        o.add("resultados", resultados);
        responderJson(ex, 200, o.toString());
    }

    private static String normalizarRespuesta(Consultas.Respuesta r) {
        StringBuilder sb = new StringBuilder(r.estado);
        for (String linea : r.resumen) {
            sb.append('\n').append(linea.trim());
        }
        return sb.toString();
    }

    // -----------------------------------------------------------------------
    // Correcciones, informe y estación en vivo
    // -----------------------------------------------------------------------

    private void corregir(HttpExchange ex) throws Exception {
        JsonObject cuerpo = leerCuerpo(ex);
        String ref = cadena(cuerpo, "ref", "");
        int evidenciaId = bd.evidenciaDeRef(ref);
        if (evidenciaId <= 0) {
            responderJson(ex, 400, error("no existe la evidencia " + ref));
            return;
        }
        String campo = cadena(cuerpo, "campo", "detalle");
        String original = cadena(cuerpo, "valorOriginal", "");
        String nuevo = cadena(cuerpo, "valorNuevo", "");
        String motivo = cadena(cuerpo, "motivo", "sin motivo");
        String autor = cadena(cuerpo, "autor", "investigador");
        if (nuevo.isEmpty()) {
            responderJson(ex, 400, error("indica el valor nuevo"));
            return;
        }
        long id = consultas.registrarCorreccion(evidenciaId, campo, original, nuevo, motivo, autor);
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("ref", ref);
        o.addProperty("mensaje", "corrección guardada aparte; el original no se modificó");
        responderJson(ex, 200, o.toString());
    }

    private void correcciones(HttpExchange ex) throws Exception {
        JsonArray lista = new JsonArray();
        for (Modelo.Correccion c : bd.correccionesHasta(Integer.MAX_VALUE)) {
            JsonObject o = new JsonObject();
            o.addProperty("id", c.id);
            o.addProperty("ref", bd.refDeEvidencia(c.evidenciaId));
            o.addProperty("campo", c.campo);
            o.addProperty("valorOriginal", c.valorOriginal);
            o.addProperty("valorNuevo", c.valorNuevo);
            o.addProperty("motivo", c.motivo);
            o.addProperty("autor", c.autor);
            o.addProperty("creadaEn", c.creadaEn);
            lista.add(o);
        }
        responderJson(ex, 200, lista.toString());
    }

    private void generarInforme(HttpExchange ex) throws Exception {
        String ruta = informe.generar();
        JsonObject o = new JsonObject();
        o.addProperty("ruta", ruta);
        responderJson(ex, 200, o.toString());
    }

    private void vivo(HttpExchange ex) throws Exception {
        JsonObject o = new JsonObject();
        o.addProperty("lecturas", bd.contar("lectura_vivo"));
        o.addProperty("guardadas", enVivo.lecturasGuardadas());
        o.addProperty("rechazadas", enVivo.lecturasRechazadas());
        JsonArray eventos = new JsonArray();
        for (Modelo.Evento e : bd.eventosVivo(15)) {
            eventos.add(eventoJson(e));
        }
        o.add("eventos", eventos);
        JsonArray avisos = new JsonArray();
        for (String aviso : enVivo.ultimosAvisos()) {
            avisos.add(aviso);
        }
        o.add("avisos", avisos);
        responderJson(ex, 200, o.toString());
    }

    // -----------------------------------------------------------------------
    // Control del simulador Scala (C3)
    // -----------------------------------------------------------------------

    private void simulador(HttpExchange ex) throws Exception {
        JsonObject cuerpo = leerCuerpo(ex);
        String accion = cadena(cuerpo, "accion", "estado");
        double intervalo = cuerpo.has("intervalo") ? cuerpo.get("intervalo").getAsDouble() : 3.0;
        if ("iniciar".equals(accion)) {
            iniciarSimulador(intervalo);
        } else if ("detener".equals(accion)) {
            detenerSimulador();
        }
        JsonObject o = new JsonObject();
        o.addProperty("estado", estadoSimulador());
        o.addProperty("log", leerLogSimulador());
        responderJson(ex, 200, o.toString());
    }

    private synchronized void iniciarSimulador(double intervalo) throws Exception {
        if (procesoSimulador != null && procesoSimulador.isAlive()) {
            avisoSimulador = "ya estaba en marcha";
            return;
        }
        File jar = new File(configuracion.dirProyecto, "scala/simulador.jar");
        List<String> comando = new ArrayList<>();
        if (jar.exists()) {
            comando.add("java");
            comando.add("-jar");
            comando.add(jar.getPath());
        } else {
            comando.add("cmd");
            comando.add("/c");
            comando.add("scala-cli");
            comando.add("run");
            comando.add("scala/Simulador.scala");
            comando.add("--");
        }
        comando.add("datos/lecturas_en_vivo.csv");
        comando.add("scala/cola_pendientes.jsonl");
        comando.add(String.valueOf(intervalo));
        comando.add("80");

        ProcessBuilder pb = new ProcessBuilder(comando);
        pb.directory(new File(configuracion.dirProyecto));
        pb.redirectErrorStream(true);
        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(
                new File(configuracion.dirBuild, "simulador.log")));
        procesoSimulador = pb.start();
        avisoSimulador = "simulador iniciado (intervalo " + intervalo + " s)";
        System.out.println(avisoSimulador);
    }

    private synchronized void detenerSimulador() {
        if (procesoSimulador != null && procesoSimulador.isAlive()) {
            procesoSimulador.destroy();
            try {
                procesoSimulador.waitFor(3, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            avisoSimulador = "simulador detenido";
        } else {
            avisoSimulador = "el simulador no estaba en marcha";
        }
    }

    private String estadoSimulador() {
        if (procesoSimulador != null && procesoSimulador.isAlive()) {
            return "en marcha";
        }
        return avisoSimulador;
    }

    private String leerLogSimulador() {
        try {
            File log = new File(configuracion.dirBuild, "simulador.log");
            if (!log.exists()) {
                return "";
            }
            List<String> lineas = Importador.dividirLineas(
                    Importador.leerArchivo(log.toPath()));
            int desde = Math.max(0, lineas.size() - 8);
            return String.join("\n", lineas.subList(desde, lineas.size()));
        } catch (Exception e) {
            return "no se pudo leer el registro del simulador: " + e.getMessage();
        }
    }

    // -----------------------------------------------------------------------
    // Utilidades HTTP y JSON
    // -----------------------------------------------------------------------

    private static List<String> camposDe(String tipo) {
        if (tipo.equals("quien_pudo_estar")) {
            return Arrays.asList("modulo", "desde", "hasta");
        } else if (tipo.equals("donde_pudo_estar")) {
            return Arrays.asList("persona", "hora");
        } else if (tipo.equals("recorrido_posible")) {
            return Arrays.asList("origen", "destino", "minutos");
        } else if (tipo.equals("pudo_usar_tarjeta")) {
            return Arrays.asList("persona", "puerta", "hora");
        }
        return new ArrayList<>();
    }

    private JsonObject respuestaJson(Consultas.Respuesta r) throws Exception {
        JsonObject o = new JsonObject();
        o.addProperty("consultaId", r.consultaId);
        o.addProperty("snapshot", r.snapshot);
        o.addProperty("modo", r.modo);
        o.addProperty("estado", r.estado);
        JsonArray resumen = new JsonArray();
        for (String linea : r.resumen) {
            resumen.add(linea);
        }
        o.add("resumen", resumen);
        JsonArray evidencia = new JsonArray();
        for (int id : r.evidenciaIds) {
            JsonObject ev = new JsonObject();
            ev.addProperty("id", id);
            ev.addProperty("ref", bd.refDeEvidencia(id));
            String contenido = bd.evidenciaContenido(id);
            ev.addProperty("contenido", contenido == null ? ""
                    : contenido.substring(0, Math.min(90, contenido.length())));
            evidencia.add(ev);
        }
        o.add("evidencia", evidencia);
        return o;
    }

    private JsonObject consultaJson(Modelo.ConsultaGuardada c) {
        JsonObject o = new JsonObject();
        o.addProperty("id", c.id);
        o.addProperty("investigador", c.investigador);
        o.addProperty("tipo", c.tipo);
        o.addProperty("parametros", c.parametros);
        o.addProperty("modo", c.modo);
        o.addProperty("snapshot", c.snapshot);
        o.addProperty("correccionHasta", c.correccionHasta);
        o.addProperty("estado", c.estado);
        o.addProperty("creadaEn", c.creadaEn);
        JsonArray resumen = new JsonArray();
        for (String linea : c.respuesta.split("\n")) {
            if (linea.startsWith("RESUMEN\t")) {
                resumen.add(linea.substring(8));
            }
        }
        o.add("resumen", resumen);
        return o;
    }

    private JsonObject eventoJson(Modelo.Evento e) {
        JsonObject o = new JsonObject();
        o.addProperty("id", e.id);
        o.addProperty("ts", e.ts);
        o.addProperty("fuente", e.fuente);
        o.addProperty("ref", e.ref);
        o.addProperty("tipo", e.tipo);
        o.addProperty("persona", e.persona == null ? "" : e.persona);
        o.addProperty("modulo", e.modulo == null ? "" : e.modulo);
        o.addProperty("puerta", e.puerta == null ? "" : e.puerta);
        o.addProperty("detalle", e.detalle);
        o.addProperty("enVivo", e.enVivo);
        return o;
    }

    private static JsonObject leerCuerpo(HttpExchange ex) throws Exception {
        String texto = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (texto.isBlank()) {
            return new JsonObject();
        }
        return com.google.gson.JsonParser.parseString(texto).getAsJsonObject();
    }

    private static String cadena(JsonObject o, String campo, String defecto) {
        return o.has(campo) && !o.get(campo).isJsonNull()
                ? o.get(campo).getAsString().trim() : defecto;
    }

    private static Map<String, String> parametrosConsulta(HttpExchange ex) {
        Map<String, String> mapa = new LinkedHashMap<>();
        String consulta = ex.getRequestURI().getRawQuery();
        if (consulta == null) {
            return mapa;
        }
        for (String parte : consulta.split("&")) {
            int igual = parte.indexOf('=');
            if (igual > 0) {
                mapa.put(decodificar(parte.substring(0, igual)),
                        decodificar(parte.substring(igual + 1)));
            }
        }
        return mapa;
    }

    private static String decodificar(String texto) {
        try {
            return java.net.URLDecoder.decode(texto, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return texto;
        }
    }

    private static String error(String mensaje) {
        JsonObject o = new JsonObject();
        o.addProperty("error", mensaje);
        return o.toString();
    }

    private void responderJson(HttpExchange ex, int codigo, String json) throws Exception {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(codigo, bytes.length);
        try (OutputStream salida = ex.getResponseBody()) {
            salida.write(bytes);
        }
    }

    private void responderTexto(HttpExchange ex, int codigo, String texto) {
        try {
            byte[] bytes = texto.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            ex.sendResponseHeaders(codigo, bytes.length);
            try (OutputStream salida = ex.getResponseBody()) {
                salida.write(bytes);
            }
        } catch (Exception ignorado) {
            // la conexión ya se cerró
        }
    }
}
