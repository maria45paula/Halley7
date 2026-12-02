package halley;

/**
 * Modelos de datos simples usados por toda la aplicación.
 * Cada uno es una clase normal con campos públicos y un constructor.
 */
public final class Modelo {

    private Modelo() {
    }

    public static class Evento {
        public final long id;
        public final String ts;
        public final String fuente;
        public final String ref;
        public final String tipo;
        public final String persona;
        public final String modulo;
        public final String puerta;
        public final String detalle;
        public final int evidenciaId;
        public final boolean enVivo;

        public Evento(long id, String ts, String fuente, String ref, String tipo,
                      String persona, String modulo, String puerta, String detalle,
                      int evidenciaId, boolean enVivo) {
            this.id = id;
            this.ts = ts;
            this.fuente = fuente;
            this.ref = ref;
            this.tipo = tipo;
            this.persona = persona;
            this.modulo = modulo;
            this.puerta = puerta;
            this.detalle = detalle;
            this.evidenciaId = evidenciaId;
            this.enVivo = enVivo;
        }
    }

    public static class Problema {
        public final long id;
        public final String fuente;
        public final String ref;
        public final String tipo;
        public final String detalle;

        public Problema(long id, String fuente, String ref, String tipo, String detalle) {
            this.id = id;
            this.fuente = fuente;
            this.ref = ref;
            this.tipo = tipo;
            this.detalle = detalle;
        }
    }

    public static class Persona {
        public final String tarjeta;
        public final String nombre;
        public final String cargo;
        public final String accesos;

        public Persona(String tarjeta, String nombre, String cargo, String accesos) {
            this.tarjeta = tarjeta;
            this.nombre = nombre;
            this.cargo = cargo;
            this.accesos = accesos;
        }
    }

    public static class Puerta {
        public final String id;
        public final String modulo1;
        public final String modulo2;
        public final boolean lector;

        public Puerta(String id, String modulo1, String modulo2, boolean lector) {
            this.id = id;
            this.modulo1 = modulo1;
            this.modulo2 = modulo2;
            this.lector = lector;
        }
    }

    public static class Fuente {
        public final String nombre;
        public final String ruta;
        public final String sha256;
        public final int lineas;
        public final String importadaEn;

        public Fuente(String nombre, String ruta, String sha256, int lineas, String importadaEn) {
            this.nombre = nombre;
            this.ruta = ruta;
            this.sha256 = sha256;
            this.lineas = lineas;
            this.importadaEn = importadaEn;
        }
    }

    public static class Correccion {
        public final long id;
        public final int evidenciaId;
        public final String campo;
        public final String valorOriginal;
        public final String valorNuevo;
        public final String motivo;
        public final String autor;
        public final String creadaEn;

        public Correccion(long id, int evidenciaId, String campo, String valorOriginal,
                          String valorNuevo, String motivo, String autor, String creadaEn) {
            this.id = id;
            this.evidenciaId = evidenciaId;
            this.campo = campo;
            this.valorOriginal = valorOriginal;
            this.valorNuevo = valorNuevo;
            this.motivo = motivo;
            this.autor = autor;
            this.creadaEn = creadaEn;
        }
    }

    public static class ConsultaGuardada {
        public final long id;
        public final String investigador;
        public final String tipo;
        public final String parametros;
        public final String modo;
        public final int snapshot;
        public final int correccionHasta;
        public final String estado;
        public final String respuesta;
        public final String evidenciaIds;
        public final String creadaEn;

        public ConsultaGuardada(long id, String investigador, String tipo, String parametros,
                                String modo, int snapshot, int correccionHasta, String estado,
                                String respuesta, String evidenciaIds, String creadaEn) {
            this.id = id;
            this.investigador = investigador;
            this.tipo = tipo;
            this.parametros = parametros;
            this.modo = modo;
            this.snapshot = snapshot;
            this.correccionHasta = correccionHasta;
            this.estado = estado;
            this.respuesta = respuesta;
            this.evidenciaIds = evidenciaIds;
            this.creadaEn = creadaEn;
        }
    }

    public static class Alerta {
        public final long id;
        public final String investigador;
        public final long consultaId;
        public final String motivo;
        public final String creadaEn;

        public Alerta(long id, String investigador, long consultaId, String motivo, String creadaEn) {
            this.id = id;
            this.investigador = investigador;
            this.consultaId = consultaId;
            this.motivo = motivo;
            this.creadaEn = creadaEn;
        }
    }
}
