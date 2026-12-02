package halley;

import java.util.List;

/**
 * Arranque del sistema Halley-7.
 * 1) Prepara la base MySQL y los triggers de custodia.
 * 2) Importa las ocho fuentes con Haskell y guarda la evidencia.
 * 3) Arranca el receptor de lecturas en vivo y el servidor web.
 *
 * Uso:  java -cp "build;java/lib/*" halley.Principal [--reiniciar]
 */
public class Principal {

    public static void main(String[] args) {
        try {
            Config configuracion = new Config(args);
            BaseDatos bd = new BaseDatos(configuracion);

            bd.crearBaseYEsquema();
            if (configuracion.reiniciar) {
                System.out.println("Reinicio pedido: se borran las tablas de halley7.");
                bd.borrarTodo();
                bd.crearBaseYEsquema();
            }

            if (bd.contar("fuente") < Importador.ARCHIVOS.length) {
                System.out.println("Importando las fuentes de datos (Haskell -> MySQL)...");
                String resumen = new Importador(configuracion, bd).importarTodo();
                System.out.println(resumen);
            } else {
                System.out.println("Las fuentes ya estaban importadas: "
                        + bd.contar("evidencia") + " líneas de evidencia.");
            }

            List<String> cadena = bd.verificarCadena();
            System.out.println("Custodia SHA-256: " + cadena.get(0)
                    + (cadena.size() > 1 ? " (" + (cadena.size() - 1) + " errores)" : ""));

            Alertas alertas = new Alertas(bd);
            EnVivo enVivo = new EnVivo(configuracion, bd, alertas);
            enVivo.iniciar();

            Consultas consultas = new Consultas(configuracion, bd);
            Informe informe = new Informe(configuracion, bd);
            Servidor servidor = new Servidor(configuracion, bd, consultas, enVivo, informe);
            servidor.iniciar();

            System.out.println("Sistema Halley-7 en marcha. Presiona Ctrl+C para detenerlo.");
            Thread.currentThread().join();
        } catch (Exception e) {
            System.err.println("ERROR al iniciar el sistema: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
