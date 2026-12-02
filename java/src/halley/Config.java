package halley;

/**
 * Configuración del sistema. Todos los valores se pueden cambiar con variables
 * de entorno, y si no existen se usan los de este archivo.
 */
public class Config {

    public final String dirProyecto;
    public final String dirDatos;
    public final String dirBuild;

    public final String dbHost;
    public final String dbPuerto;
    public final String dbUsuario;
    public final String dbClave;
    public final String dbNombre;

    public final int puertoHttp;
    public final boolean reiniciar;

    /** Rutas de las herramientas externas (se pueden cambiar por variable de entorno). */
    public final String swipl;
    public final String runghc;

    public Config(String[] args) {
        dirProyecto = System.getProperty("user.dir");
        dirDatos = dirProyecto + "/datos";
        dirBuild = dirProyecto + "/build";

        dbHost = env("HALLEY_DB_HOST", "127.0.0.1");
        dbPuerto = env("HALLEY_DB_PORT", "33306");
        dbUsuario = env("HALLEY_DB_USER", "root");
        dbClave = env("HALLEY_DB_PASS", "");
        dbNombre = env("HALLEY_DB_NAME", "halley7");

        puertoHttp = Integer.parseInt(env("HALLEY_HTTP_PORT", "8080"));
        reiniciar = contiene(args, "--reiniciar");

        swipl = programa("HALLEY_SWIPL", "swipl",
                "C:/Program Files/swipl/bin/swipl.exe",
                "C:/Program Files (x86)/swipl/bin/swipl.exe");
        runghc = programa("HALLEY_RUNGHC", "runghc",
                "C:/ghcup/bin/runghc.exe",
                "C:/Program Files/GHC/bin/runghc.exe");
    }

    /** Usa la variable de entorno, o el primer programa que exista, o el nombre simple. */
    private static String programa(String variable, String nombre, String... rutas) {
        String configurado = System.getenv(variable);
        if (configurado != null && !configurado.isBlank()) {
            return configurado;
        }
        for (String ruta : rutas) {
            if (new java.io.File(ruta).exists()) {
                return ruta;
            }
        }
        return nombre;
    }

    public String urlSinBase() {
        return "jdbc:mysql://" + dbHost + ":" + dbPuerto
                + "/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    }

    public String urlConBase() {
        return "jdbc:mysql://" + dbHost + ":" + dbPuerto + "/" + dbNombre
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
                + "&characterEncoding=utf8";
    }

    private static String env(String nombre, String porDefecto) {
        String valor = System.getenv(nombre);
        return valor == null || valor.isBlank() ? porDefecto : valor;
    }

    private static boolean contiene(String[] args, String buscado) {
        for (String a : args) {
            if (a.equalsIgnoreCase(buscado)) {
                return true;
            }
        }
        return false;
    }
}
