package halley;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Base de datos MySQL. Custodia la evidencia con una cadena de hashes:
 * cada fila guarda el hash de la anterior y el suyo propio, y los triggers
 * impiden modificar o borrar la evidencia original (C5).
 */
public class BaseDatos {

    private final Config configuracion;
    private final Map<String, Integer> snapshotPorSegundo = new HashMap<>();

    public BaseDatos(Config configuracion) {
        this.configuracion = configuracion;
    }

    // -----------------------------------------------------------------------
    // Conexión y esquema
    // -----------------------------------------------------------------------

    public Connection conectar() throws SQLException {
        return DriverManager.getConnection(configuracion.urlConBase(),
                configuracion.dbUsuario, configuracion.dbClave);
    }

    public void crearBaseYEsquema() throws SQLException {
        try (Connection c = DriverManager.getConnection(configuracion.urlSinBase(),
                configuracion.dbUsuario, configuracion.dbClave);
             Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE IF NOT EXISTS `" + configuracion.dbNombre
                    + "` CHARACTER SET utf8mb4");
        }
        try (Connection c = conectar(); Statement s = c.createStatement()) {
            s.execute("""
                CREATE TABLE IF NOT EXISTS fuente (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  nombre VARCHAR(40) NOT NULL UNIQUE,
                  ruta VARCHAR(200) NOT NULL,
                  sha256 CHAR(64) NOT NULL,
                  lineas INT NOT NULL,
                  importada_en DATETIME NOT NULL
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS evidencia (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  fuente VARCHAR(40) NOT NULL,
                  linea INT NOT NULL,
                  contenido TEXT NOT NULL,
                  valida TINYINT NOT NULL DEFAULT 1,
                  motivo VARCHAR(255) NULL,
                  hash CHAR(64) NOT NULL,
                  hash_previo CHAR(64) NOT NULL,
                  creada_en DATETIME NOT NULL,
                  INDEX idx_evidencia_fuente (fuente, linea)
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS evento (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  ts VARCHAR(19) NOT NULL,
                  fuente VARCHAR(40) NOT NULL,
                  ref VARCHAR(60) NOT NULL,
                  tipo VARCHAR(40) NOT NULL,
                  persona VARCHAR(10) NULL,
                  modulo VARCHAR(10) NULL,
                  puerta VARCHAR(6) NULL,
                  detalle TEXT NOT NULL,
                  evidencia_id INT NULL,
                  en_vivo TINYINT NOT NULL DEFAULT 0,
                  INDEX idx_evento_ts (ts)
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS problema (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  fuente VARCHAR(40) NOT NULL,
                  ref VARCHAR(60) NOT NULL,
                  tipo VARCHAR(40) NOT NULL,
                  detalle TEXT NOT NULL,
                  creado_en DATETIME NOT NULL
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS persona (
                  tarjeta VARCHAR(10) PRIMARY KEY,
                  nombre VARCHAR(80) NOT NULL,
                  cargo VARCHAR(80) NOT NULL,
                  accesos VARCHAR(100) NOT NULL
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS puerta (
                  id VARCHAR(6) PRIMARY KEY,
                  modulo1 VARCHAR(10) NOT NULL,
                  modulo2 VARCHAR(10) NOT NULL,
                  lector VARCHAR(2) NOT NULL
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS consulta (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  investigador VARCHAR(80) NOT NULL,
                  tipo VARCHAR(40) NOT NULL,
                  parametros TEXT NOT NULL,
                  modo VARCHAR(12) NOT NULL,
                  snapshot INT NOT NULL,
                  correccion_hasta INT NOT NULL,
                  estado VARCHAR(20) NOT NULL,
                  respuesta MEDIUMTEXT NOT NULL,
                  evidencia_ids VARCHAR(255) NOT NULL,
                  creada_en DATETIME NOT NULL
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS alerta (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  investigador VARCHAR(80) NOT NULL,
                  consulta_id INT NOT NULL,
                  motivo VARCHAR(255) NOT NULL,
                  evento_id INT NULL,
                  creada_en DATETIME NOT NULL,
                  entregada TINYINT NOT NULL DEFAULT 0,
                  INDEX idx_alerta_inv (investigador, entregada)
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS correccion (
                  id INT AUTO_INCREMENT PRIMARY KEY,
                  evidencia_id INT NOT NULL,
                  campo VARCHAR(20) NOT NULL,
                  valor_original VARCHAR(40) NOT NULL,
                  valor_nuevo VARCHAR(40) NOT NULL,
                  motivo VARCHAR(255) NOT NULL,
                  autor VARCHAR(80) NOT NULL,
                  creada_en DATETIME NOT NULL
                )""");
            s.execute("""
                CREATE TABLE IF NOT EXISTS lectura_vivo (
                  lectura_id VARCHAR(60) PRIMARY KEY,
                  evidencia_id INT NOT NULL,
                  evento_id INT NOT NULL,
                  recibida_en DATETIME NOT NULL
                )""");
        }
        crearTriggers();
    }

    private void crearTriggers() throws SQLException {
        String[][] triggers = {
            {"evidencia_sin_update", "evidencia", "UPDATE"},
            {"evidencia_sin_delete", "evidencia", "DELETE"},
            {"evento_sin_update", "evento", "UPDATE"},
            {"evento_sin_delete", "evento", "DELETE"},
            {"correccion_sin_update", "correccion", "UPDATE"},
            {"correccion_sin_delete", "correccion", "DELETE"}
        };
        try (Connection c = conectar()) {
            for (String[] t : triggers) {
                if (triggerExiste(c, t[0])) {
                    continue;
                }
                String sql = "CREATE TRIGGER " + t[0] + " BEFORE " + t[2] + " ON " + t[1]
                        + " FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT ="
                        + " 'La evidencia no se puede modificar ni borrar'";
                try (Statement s = c.createStatement()) {
                    s.execute(sql);
                }
            }
        }
    }

    private boolean triggerExiste(Connection c, String nombre) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM information_schema.triggers"
                        + " WHERE trigger_schema = DATABASE() AND trigger_name = ?")) {
            ps.setString(1, nombre);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    public void borrarTodo() throws SQLException {
        try (Connection c = conectar(); Statement s = c.createStatement()) {
            for (String tabla : Arrays.asList("lectura_vivo", "alerta", "consulta", "correccion",
                    "evento", "problema", "persona", "puerta", "fuente", "evidencia")) {
                s.execute("DROP TABLE IF EXISTS " + tabla);
            }
        }
        snapshotPorSegundo.clear();
    }

    // -----------------------------------------------------------------------
    // Evidencia inmutable y cadena de hashes
    // -----------------------------------------------------------------------

    public static String sha256(String texto) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return aHexadecimal(md.digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("No se pudo calcular SHA-256", e);
        }
    }

    /** Convierte bytes a texto hexadecimal, dos caracteres por byte. */
    private static String aHexadecimal(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            String trozo = Integer.toHexString(b & 0xff);
            if (trozo.length() == 1) {
                sb.append('0');
            }
            sb.append(trozo);
        }
        return sb.toString();
    }

    /** Inserta una línea de evidencia original. Devuelve el id asignado. */
    public synchronized int insertarEvidencia(String fuente, int linea, String contenido,
                                              boolean valida, String motivo) throws SQLException {
        try (Connection c = conectar()) {
            c.setAutoCommit(false);
            String previo = "GENESIS";
            try (Statement s = c.createStatement();
                 ResultSet rs = s.executeQuery(
                     "SELECT hash FROM evidencia ORDER BY id DESC LIMIT 1 FOR UPDATE")) {
                if (rs.next()) {
                    previo = rs.getString(1);
                }
            }
            String hash = sha256(previo + "|" + fuente + "|" + linea + "|" + contenido);
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO evidencia (fuente, linea, contenido, valida, motivo,"
                            + " hash, hash_previo, creada_en)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, NOW())",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, fuente);
                ps.setInt(2, linea);
                ps.setString(3, contenido);
                ps.setInt(4, valida ? 1 : 0);
                ps.setString(5, motivo);
                ps.setString(6, hash);
                ps.setString(7, previo);
                ps.executeUpdate();
                try (ResultSet claves = ps.getGeneratedKeys()) {
                    claves.next();
                    int id = claves.getInt(1);
                    c.commit();
                    return id;
                }
            }
        }
    }

    /** Verifica toda la cadena: devuelve lista de errores (vacía si está bien). */
    public List<String> verificarCadena() throws SQLException {
        List<String> errores = new ArrayList<>();
        String previo = "GENESIS";
        try (Connection c = conectar();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT id, fuente, linea, contenido, hash, hash_previo FROM evidencia ORDER BY id")) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String fuente = rs.getString("fuente");
                int linea = rs.getInt("linea");
                String contenido = rs.getString("contenido");
                String hash = rs.getString("hash");
                String hashPrevio = rs.getString("hash_previo");
                if (!hashPrevio.equals(previo)) {
                    errores.add("fila " + id + ": hash_previo no coincide con la fila anterior");
                }
                String esperado = sha256(previo + "|" + fuente + "|" + linea + "|" + contenido);
                if (!hash.equals(esperado)) {
                    errores.add("fila " + id + ": el contenido no coincide con su hash");
                }
                previo = hash;
            }
            if (errores.isEmpty()) {
                errores.add("OK");
            }
        }
        return errores;
    }

    /**
     * Inserta una lectura del archivo en vivo. Como el simulador puede repetir
     * una lectura si no recibió confirmación, el lectura_id evita duplicados.
     * Devuelve false si esa lectura ya estaba registrada.
     */
    public synchronized boolean registrarLecturaVivo(String lecturaId, int evidenciaId,
                                                     long eventoId) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT IGNORE INTO lectura_vivo (lectura_id, evidencia_id, evento_id, recibida_en)"
                         + " VALUES (?, ?, ?, NOW())")) {
            ps.setString(1, lecturaId);
            ps.setInt(2, evidenciaId);
            ps.setLong(3, eventoId);
            return ps.executeUpdate() == 1;
        }
    }

    public boolean existeLecturaVivo(String lecturaId) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT COUNT(*) FROM lectura_vivo WHERE lectura_id = ?")) {
            ps.setString(1, lecturaId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    // -----------------------------------------------------------------------
    // Fuentes, personas y puertas
    // -----------------------------------------------------------------------

    public void registrarFuente(String nombre, String ruta, String sha, int lineas)
            throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO fuente (nombre, ruta, sha256, lineas, importada_en)"
                         + " VALUES (?, ?, ?, ?, NOW())")) {
            ps.setString(1, nombre);
            ps.setString(2, ruta);
            ps.setString(3, sha);
            ps.setInt(4, lineas);
            ps.executeUpdate();
        }
    }

    public void guardarPersona(Modelo.Persona p) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "REPLACE INTO persona (tarjeta, nombre, cargo, accesos) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, p.tarjeta);
            ps.setString(2, p.nombre);
            ps.setString(3, p.cargo);
            ps.setString(4, p.accesos);
            ps.executeUpdate();
        }
    }

    public void guardarPuerta(Modelo.Puerta p) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "REPLACE INTO puerta (id, modulo1, modulo2, lector) VALUES (?, ?, ?, ?)")) {
            ps.setString(1, p.id);
            ps.setString(2, p.modulo1);
            ps.setString(3, p.modulo2);
            ps.setString(4, p.lector ? "si" : "no");
            ps.executeUpdate();
        }
    }

    // -----------------------------------------------------------------------
    // Línea de tiempo y problemas
    // -----------------------------------------------------------------------

    public long insertarEvento(Modelo.Evento e) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO evento (ts, fuente, ref, tipo, persona, modulo, puerta,"
                         + " detalle, evidencia_id, en_vivo)"
                         + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                 Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, e.ts);
            ps.setString(2, e.fuente);
            ps.setString(3, e.ref);
            ps.setString(4, e.tipo);
            ps.setString(5, e.persona);
            ps.setString(6, e.modulo);
            ps.setString(7, e.puerta);
            ps.setString(8, e.detalle);
            ps.setInt(9, e.evidenciaId);
            ps.setInt(10, e.enVivo ? 1 : 0);
            ps.executeUpdate();
            try (ResultSet claves = ps.getGeneratedKeys()) {
                claves.next();
                return claves.getLong(1);
            }
        }
    }

    public void insertarProblema(Modelo.Problema p) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO problema (fuente, ref, tipo, detalle, creado_en)"
                         + " VALUES (?, ?, ?, ?, NOW())")) {
            ps.setString(1, p.fuente);
            ps.setString(2, p.ref);
            ps.setString(3, p.tipo);
            ps.setString(4, p.detalle);
            ps.executeUpdate();
        }
    }

    // -----------------------------------------------------------------------
    // Consultas de lectura
    // -----------------------------------------------------------------------

    public int contar(String tabla) throws SQLException {
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM " + tabla)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    public int maxEvidencia() throws SQLException {
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COALESCE(MAX(id), 0) FROM evidencia")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    public int maxCorreccion() throws SQLException {
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COALESCE(MAX(id), 0) FROM correccion")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    /**
     * Foto consistente: todas las consultas del mismo segundo usan el mismo
     * corte de evidencia, aunque esté llegando evidencia nueva (C4).
     */
    public synchronized int snapshotDelSegundo() throws SQLException {
        String segundo = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        Integer guardado = snapshotPorSegundo.get(segundo);
        if (guardado != null) {
            return guardado;
        }
        snapshotPorSegundo.clear();
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT COALESCE(MAX(id), 0) FROM evidencia WHERE creada_en <= ?")) {
            ps.setString(1, segundo);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                int snap = rs.getInt(1);
                snapshotPorSegundo.put(segundo, snap);
                return snap;
            }
        }
    }

    public List<Modelo.Evento> eventosHasta(int snapshot) throws SQLException {
        List<Modelo.Evento> lista = new ArrayList<>();
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id, ts, fuente, ref, tipo, persona, modulo, puerta, detalle,"
                         + " evidencia_id, en_vivo FROM evento"
                         + " WHERE evidencia_id <= ? ORDER BY ts, id")) {
            ps.setInt(1, snapshot);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(leerEvento(rs));
                }
            }
        }
        return lista;
    }

    public List<Modelo.Evento> timeline(String desde, String hasta) throws SQLException {
        List<Modelo.Evento> lista = new ArrayList<>();
        String sql = "SELECT id, ts, fuente, ref, tipo, persona, modulo, puerta, detalle,"
                + " evidencia_id, en_vivo FROM evento WHERE ts >= ? AND ts <= ? ORDER BY ts, id";
        try (Connection c = conectar(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, desde);
            ps.setString(2, hasta);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(leerEvento(rs));
                }
            }
        }
        return lista;
    }

    private Modelo.Evento leerEvento(ResultSet rs) throws SQLException {
        return new Modelo.Evento(rs.getLong("id"), rs.getString("ts"),
                rs.getString("fuente"), rs.getString("ref"), rs.getString("tipo"),
                rs.getString("persona"), rs.getString("modulo"), rs.getString("puerta"),
                rs.getString("detalle"), rs.getInt("evidencia_id"),
                rs.getInt("en_vivo") == 1);
    }

    public List<Modelo.Evento> eventosVivo(int limite) throws SQLException {
        List<Modelo.Evento> lista = new ArrayList<>();
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id, ts, fuente, ref, tipo, persona, modulo, puerta, detalle,"
                         + " evidencia_id, en_vivo FROM evento WHERE en_vivo = 1"
                         + " ORDER BY id DESC LIMIT ?")) {
            ps.setInt(1, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(leerEvento(rs));
                }
            }
        }
        return lista;
    }

    public List<Modelo.Problema> problemas() throws SQLException {
        List<Modelo.Problema> lista = new ArrayList<>();
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT id, fuente, ref, tipo, detalle FROM problema ORDER BY id")) {
            while (rs.next()) {
                lista.add(new Modelo.Problema(rs.getLong(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5)));
            }
        }
        return lista;
    }

    public List<Modelo.Persona> personas() throws SQLException {
        List<Modelo.Persona> lista = new ArrayList<>();
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT tarjeta, nombre, cargo, accesos FROM persona ORDER BY tarjeta")) {
            while (rs.next()) {
                lista.add(new Modelo.Persona(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getString(4)));
            }
        }
        return lista;
    }

    public List<Modelo.Puerta> puertas() throws SQLException {
        List<Modelo.Puerta> lista = new ArrayList<>();
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT id, modulo1, modulo2, lector FROM puerta ORDER BY id")) {
            while (rs.next()) {
                lista.add(new Modelo.Puerta(rs.getString(1), rs.getString(2),
                        rs.getString(3), "si".equals(rs.getString(4))));
            }
        }
        return lista;
    }

    public List<Modelo.Fuente> fuentes() throws SQLException {
        List<Modelo.Fuente> lista = new ArrayList<>();
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT nombre, ruta, sha256, lineas, importada_en FROM fuente ORDER BY id")) {
            while (rs.next()) {
                lista.add(new Modelo.Fuente(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getInt(4), rs.getString(5)));
            }
        }
        return lista;
    }

    /** Primer id de evidencia cuya línea de una fuente contiene el prefijo. */
    public int evidenciaDeLinea(String fuente, String prefijo) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id FROM evidencia WHERE fuente = ? AND contenido LIKE ?"
                         + " ORDER BY id LIMIT 1")) {
            ps.setString(1, fuente);
            ps.setString(2, prefijo + "%");
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Primer id de evidencia cuya línea de una fuente contiene el texto. */
    public int evidenciaQueContiene(String fuente, String texto) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id FROM evidencia WHERE fuente = ? AND contenido LIKE ?"
                         + " ORDER BY id LIMIT 1")) {
            ps.setString(1, fuente);
            ps.setString(2, "%" + texto + "%");
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Referencia "archivo:línea" de una evidencia. */
    public String refDeEvidencia(int id) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT fuente, linea FROM evidencia WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) + ":" + rs.getInt(2) : null;
            }
        }
    }

    /** Busca la evidencia de una referencia "archivo:línea". */
    public int evidenciaDeRef(String ref) throws SQLException {
        int corte = ref == null ? -1 : ref.lastIndexOf(':');
        if (corte <= 0) {
            return 0;
        }
        String fuente = ref.substring(0, corte).trim();
        int linea;
        try {
            linea = Integer.parseInt(ref.substring(corte + 1).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id FROM evidencia WHERE fuente = ? AND linea = ? LIMIT 1")) {
            ps.setString(1, fuente);
            ps.setInt(2, linea);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    // -----------------------------------------------------------------------
    // Consultas del sistema, alertas y correcciones
    // -----------------------------------------------------------------------

    public long guardarConsulta(String investigador, String tipo, String parametros,
                                String modo, int snapshot, int correccionHasta,
                                String estado, String respuesta, String evidenciaIds)
            throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO consulta (investigador, tipo, parametros, modo, snapshot,"
                         + " correccion_hasta, estado, respuesta, evidencia_ids, creada_en)"
                         + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())",
                 Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, investigador);
            ps.setString(2, tipo);
            ps.setString(3, parametros);
            ps.setString(4, modo);
            ps.setInt(5, snapshot);
            ps.setInt(6, correccionHasta);
            ps.setString(7, estado);
            ps.setString(8, respuesta);
            ps.setString(9, evidenciaIds);
            ps.executeUpdate();
            try (ResultSet claves = ps.getGeneratedKeys()) {
                claves.next();
                return claves.getLong(1);
            }
        }
    }

    public Modelo.ConsultaGuardada consulta(long id) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id, investigador, tipo, parametros, modo, snapshot, correccion_hasta,"
                         + " estado, respuesta, evidencia_ids, creada_en"
                         + " FROM consulta WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new Modelo.ConsultaGuardada(rs.getLong(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getInt(6), rs.getInt(7), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11));
            }
        }
    }

    public List<Modelo.ConsultaGuardada> consultas() throws SQLException {
        List<Modelo.ConsultaGuardada> lista = new ArrayList<>();
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT id, investigador, tipo, parametros, modo, snapshot, correccion_hasta,"
                         + " estado, respuesta, evidencia_ids, creada_en"
                         + " FROM consulta ORDER BY id")) {
            while (rs.next()) {
                lista.add(new Modelo.ConsultaGuardada(rs.getLong(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getInt(6), rs.getInt(7), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11)));
            }
        }
        return lista;
    }

    public void insertarAlerta(String investigador, long consultaId, String motivo, long eventoId)
            throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO alerta (investigador, consulta_id, motivo, evento_id, creada_en)"
                         + " VALUES (?, ?, ?, ?, NOW())")) {
            ps.setString(1, investigador);
            ps.setLong(2, consultaId);
            ps.setString(3, motivo);
            ps.setLong(4, eventoId);
            ps.executeUpdate();
        }
    }

    public List<Modelo.Alerta> alertasPendientes(String investigador) throws SQLException {
        List<Modelo.Alerta> lista = new ArrayList<>();
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id, investigador, consulta_id, motivo, creada_en FROM alerta"
                         + " WHERE investigador = ? AND entregada = 0 ORDER BY id")) {
            ps.setString(1, investigador);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new Modelo.Alerta(rs.getLong(1), rs.getString(2),
                            rs.getLong(3), rs.getString(4), rs.getString(5)));
                }
            }
        }
        return lista;
    }

    public void marcarAlertasEntregadas(String investigador) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "UPDATE alerta SET entregada = 1 WHERE investigador = ? AND entregada = 0")) {
            ps.setString(1, investigador);
            ps.executeUpdate();
        }
    }

    public List<String> todasLasAlertas(int limite) throws SQLException {
        List<String> lista = new ArrayList<>();
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT creada_en, investigador, consulta_id, motivo FROM alerta"
                         + " ORDER BY id DESC LIMIT ?")) {
            ps.setInt(1, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(rs.getString(1) + " | " + rs.getString(2)
                            + " | consulta #" + rs.getLong(3) + " | " + rs.getString(4));
                }
            }
        }
        return lista;
    }

    public long insertarCorreccion(int evidenciaId, String campo, String valorOriginal,
                                   String valorNuevo, String motivo, String autor)
            throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "INSERT INTO correccion (evidencia_id, campo, valor_original, valor_nuevo,"
                         + " motivo, autor, creada_en) VALUES (?, ?, ?, ?, ?, ?, NOW())",
                 Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, evidenciaId);
            ps.setString(2, campo);
            ps.setString(3, valorOriginal);
            ps.setString(4, valorNuevo);
            ps.setString(5, motivo);
            ps.setString(6, autor);
            ps.executeUpdate();
            try (ResultSet claves = ps.getGeneratedKeys()) {
                claves.next();
                return claves.getLong(1);
            }
        }
    }

    public List<Modelo.Correccion> correccionesHasta(int maxId) throws SQLException {
        List<Modelo.Correccion> lista = new ArrayList<>();
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT id, evidencia_id, campo, valor_original, valor_nuevo, motivo, autor,"
                         + " creada_en FROM correccion WHERE id <= ? ORDER BY id")) {
            ps.setInt(1, maxId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new Modelo.Correccion(rs.getLong(1), rs.getInt(2),
                            rs.getString(3), rs.getString(4), rs.getString(5),
                            rs.getString(6), rs.getString(7), rs.getString(8)));
                }
            }
        }
        return lista;
    }

    public String evidenciaContenido(int id) throws SQLException {
        try (Connection c = conectar();
             PreparedStatement ps = c.prepareStatement(
                 "SELECT contenido FROM evidencia WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Consultas vigentes (la última de cada investigador, tipo y parámetros). */
    public List<Modelo.ConsultaGuardada> consultasVigentes() throws SQLException {
        List<Modelo.ConsultaGuardada> lista = new ArrayList<>();
        try (Connection c = conectar(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT id, investigador, tipo, parametros, modo, snapshot, correccion_hasta,"
                         + " estado, respuesta, evidencia_ids, creada_en FROM consulta"
                         + " WHERE id IN (SELECT MAX(id) FROM consulta"
                         + " GROUP BY investigador, tipo, parametros)")) {
            while (rs.next()) {
                lista.add(new Modelo.ConsultaGuardada(rs.getLong(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getInt(6), rs.getInt(7), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11)));
            }
        }
        return lista;
    }
}
