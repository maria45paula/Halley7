package halley;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Ejecuta herramientas externas (GHC, SWI-Prolog, Scala CLI) y devuelve su
 * salida como texto. Se usa desde Java para integrar los otros lenguajes.
 */
public class Procesos {

    public static class Resultado {
        public final int codigo;
        public final String salida;

        public Resultado(int codigo, String salida) {
            this.codigo = codigo;
            this.salida = salida;
        }

        public boolean bien() {
            return codigo == 0;
        }
    }

    public static Resultado ejecutar(File carpetaTrabajo, List<String> comando, long segundosMax)
            throws Exception {
        ProcessBuilder pb = new ProcessBuilder(comando);
        pb.directory(carpetaTrabajo);
        pb.redirectErrorStream(true);
        Process proceso;
        try {
            proceso = pb.start();
        } catch (Exception e) {
            return new Resultado(-1, "No se pudo iniciar el programa " + comando.get(0)
                    + ": " + e.getMessage() + "\n¿Está instalado y en el PATH?");
        }
        proceso.getOutputStream().close();
        StringBuilder salida = new StringBuilder();
        Runnable tareaLector = new Runnable() {
            public void run() {
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(proceso.getInputStream(), StandardCharsets.UTF_8))) {
                    String linea;
                    while ((linea = r.readLine()) != null) {
                        salida.append(linea).append('\n');
                    }
                } catch (Exception ignorado) {
                    // si el proceso termina, el lector también termina
                }
            }
        };
        Thread lector = new Thread(tareaLector);
        lector.start();
        boolean termino = proceso.waitFor(segundosMax, TimeUnit.SECONDS);
        if (!termino) {
            proceso.destroyForcibly();
            lector.join(2000);
            return new Resultado(-2, "El programa " + comando.get(0)
                    + " tardó más de " + segundosMax + " segundos y se detuvo.\n" + salida);
        }
        lector.join(2000);
        return new Resultado(proceso.exitValue(), salida.toString());
    }
}
