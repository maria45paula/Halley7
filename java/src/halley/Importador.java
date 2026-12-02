package halley;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Importa los ocho archivos de la estación (C1).
 * 1) Haskell lee y valida las fuentes y deja la línea de tiempo y los problemas.
 * 2) Java guarda cada línea original como evidencia inmutable (con hash).
 * 3) Java guarda personas, puertas, eventos y problemas en MySQL.
 */
public class Importador {

    private final Config configuracion;
    private final BaseDatos bd;

    public Importador(Config configuracion, BaseDatos bd) {
        this.configuracion = configuracion;
        this.bd = bd;
    }

    public static final String[] ARCHIVOS = {
        "personal.csv", "estacion.csv", "tarjetas.csv", "presencia.csv",
        "temperatura.csv", "energia.json", "radio.txt", "bitacora.txt"
    };

    public String importarTodo() throws Exception {
        File proyecto = new File(configuracion.dirProyecto);
        File build = new File(configuracion.dirBuild);
        if (!build.exists() && !build.mkdirs()) {
            throw new IllegalStateException("No se pudo crear la carpeta build");
        }

        // Paso 1: Haskell analiza las fuentes (validación funcional).
        Procesos.Resultado haskell = Procesos.ejecutar(proyecto, Arrays.asList(
                configuracion.runghc, "haskell/Main.hs", "datos", "build"), 240);
        if (!haskell.bien()) {
            throw new IllegalStateException(
                    "Haskell no pudo analizar las fuentes.\n" + haskell.salida
                    + "\nInstala GHC y comprueba que 'runghc' funciona.");
        }

        List<String[]> problemas = leerTSV(new File(build, "problemas.tsv"));
        List<String[]> personas = leerTSV(new File(build, "personas.tsv"));
        List<String[]> puertas = leerTSV(new File(build, "puertas.tsv"));
        List<String[]> timeline = leerTSV(new File(build, "timeline.tsv"));

        // Paso 2: guardar cada línea original como evidencia con hash.
        Map<String, Integer> idPorRef = new LinkedHashMap<>();
        int totalLineas = 0;
        for (String archivo : ARCHIVOS) {
            Path ruta = Path.of(configuracion.dirDatos, archivo);
            String texto = leerArchivo(ruta);
            String sha = BaseDatos.sha256(texto);
            List<String> lineas = dividirLineas(texto);
            bd.registrarFuente(archivo, "datos/" + archivo, sha, lineas.size());
            for (int i = 0; i < lineas.size(); i++) {
                String ref = archivo + ":" + (i + 1);
                String motivo = motivoDeCorrupcion(problemas, ref);
                int id = bd.insertarEvidencia(archivo, i + 1, lineas.get(i),
                        motivo == null, motivo);
                idPorRef.put(ref, id);
                totalLineas++;
            }
        }

        // Paso 3: personas y puertas normalizadas.
        for (String[] p : personas) {
            if (p.length >= 4) {
                bd.guardarPersona(new Modelo.Persona(p[0], p[1], p[2], p[3]));
            }
        }
        for (String[] p : puertas) {
            if (p.length >= 4) {
                bd.guardarPuerta(new Modelo.Puerta(p[0], p[1], p[2], "si".equals(p[3])));
            }
        }

        // Paso 4: línea de tiempo y problemas.
        for (String[] e : timeline) {
            if (e.length < 8) {
                continue;
            }
            int evidenciaId = idPorRef.getOrDefault(e[2], 0);
            bd.insertarEvento(new Modelo.Evento(0, e[0], e[1], e[2], e[3],
                    sinGuion(e[4]), sinGuion(e[5]), sinGuion(e[6]), e[7], evidenciaId, false));
        }
        for (String[] p : problemas) {
            if (p.length >= 4) {
                bd.insertarProblema(new Modelo.Problema(0, p[0], p[1], p[2], p[3]));
            }
        }

        StringBuilder resumenHaskell = new StringBuilder();
        for (String linea : haskell.salida.split("\n")) {
            if (linea.startsWith("Eventos en la linea") || linea.startsWith("Problemas detectados")) {
                if (resumenHaskell.length() > 0) {
                    resumenHaskell.append(" / ");
                }
                resumenHaskell.append(linea.trim());
            }
        }

        return "Haskell: " + resumenHaskell
                + "\nEvidencia guardada: " + totalLineas + " líneas de " + ARCHIVOS.length + " fuentes."
                + "\nPersonas: " + personas.size() + " | Puertas: " + puertas.size()
                + " | Eventos: " + timeline.size() + " | Problemas: " + problemas.size();
    }

    private static String motivoDeCorrupcion(List<String[]> problemas, String ref) {
        for (String[] p : problemas) {
            if (p.length >= 4 && "registro_corrupto".equals(p[2]) && p[1].equals(ref)) {
                return p[3];
            }
        }
        return null;
    }

    private static String sinGuion(String valor) {
        if (valor == null || valor.isEmpty() || "-".equals(valor)) {
            return null;
        }
        return valor;
    }

    public static String leerArchivo(Path ruta) throws Exception {
        byte[] bytes = Files.readAllBytes(ruta);
        String texto = new String(bytes, StandardCharsets.UTF_8);
        if (texto.startsWith("\uFEFF")) {
            texto = texto.substring(1);
        }
        return texto;
    }

    public static List<String> dividirLineas(String texto) {
        List<String> lineas = new ArrayList<>();
        for (String l : texto.split("\n", -1)) {
            lineas.add(l.endsWith("\r") ? l.substring(0, l.length() - 1) : l);
        }
        if (!lineas.isEmpty() && lineas.get(lineas.size() - 1).isEmpty()) {
            lineas.remove(lineas.size() - 1);
        }
        return lineas;
    }

    /** Lee un TSV devuelto por Haskell; descarta la cabecera. */
    public static List<String[]> leerTSV(File archivo) throws Exception {
        List<String[]> filas = new ArrayList<>();
        if (!archivo.exists()) {
            return filas;
        }
        List<String> lineas = dividirLineas(leerArchivo(archivo.toPath()));
        for (int i = 1; i < lineas.size(); i++) {
            if (!lineas.get(i).isEmpty()) {
                filas.add(lineas.get(i).split("\t", -1));
            }
        }
        return filas;
    }
}
