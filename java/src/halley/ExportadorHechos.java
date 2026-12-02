package halley;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Exporta los hechos que usa Prolog (C2) desde la base de datos.
 * Los hechos se construyen para una foto (snapshot) y con las correcciones
 * aplicadas hasta cierto número de corrección. Así la misma consulta repetida
 * con la misma foto y las mismas correcciones da la misma respuesta.
 */
public class ExportadorHechos {

    private final Config configuracion;
    private final BaseDatos bd;

    public ExportadorHechos(Config configuracion, BaseDatos bd) {
        this.configuracion = configuracion;
        this.bd = bd;
    }

    public static class Exportado {
        public final String ruta;
        public final int hechos;
        public final List<String> correccionesAplicadas;

        public Exportado(String ruta, int hechos, List<String> correccionesAplicadas) {
            this.ruta = ruta;
            this.hechos = hechos;
            this.correccionesAplicadas = correccionesAplicadas;
        }
    }

    public Exportado exportar(int snapshot, int correccionHasta) throws Exception {
        return exportar(snapshot, correccionHasta, "hechos.pl");
    }

    /**
     * Cada consulta usa su propio archivo de hechos para que ocho consultas
     * simultáneas no se pisen (C4).
     */
    public Exportado exportar(int snapshot, int correccionHasta, String nombreArchivo)
            throws Exception {
        List<Modelo.Persona> personas = bd.personas();
        List<Modelo.Puerta> puertas = bd.puertas();
        List<Modelo.Correccion> correcciones = bd.correccionesHasta(correccionHasta);
        List<Modelo.Evento> eventos = new ArrayList<>();
        for (Modelo.Evento e : bd.eventosHasta(snapshot)) {
            eventos.add(aplicarCorrecciones(e, correcciones));
        }

        StringBuilder sb = new StringBuilder();
        sb.append("% Hechos exportados por Java para Prolog.\n");
        sb.append("% Foto de evidencia: ").append(snapshot)
          .append(" | Correcciones hasta: ").append(correccionHasta).append('\n');
        int total = 0;

        for (Modelo.Persona p : personas) {
            int ev = bd.evidenciaDeLinea("personal.csv", p.tarjeta);
            sb.append("persona(").append(atom(p.tarjeta)).append(',')
              .append(atom(p.nombre)).append(',').append(atom(p.cargo)).append(',')
              .append(ev).append(").\n");
            total++;
        }
        for (Modelo.Persona p : personas) {
            int ev = bd.evidenciaDeLinea("personal.csv", p.tarjeta);
            for (String puerta : p.accesos.split("\\s+")) {
                if (!puerta.isBlank()) {
                    sb.append("acceso(").append(atom(p.tarjeta)).append(',')
                      .append(atom(puerta)).append(',').append(ev).append(").\n");
                    total++;
                }
            }
        }
        for (Modelo.Puerta p : puertas) {
            int ev = bd.evidenciaDeLinea("estacion.csv", p.id + ",");
            sb.append("puerta(").append(atom(p.id)).append(',')
              .append(atom(p.modulo1)).append(',').append(atom(p.modulo2)).append(',')
              .append(atom(p.lector ? "si" : "no")).append(',').append(ev).append(").\n");
            total++;
        }

        String corteIni = null;
        int corteIniId = 0;
        for (Modelo.Evento e : eventos) {
            int ev = Math.max(e.evidenciaId, 0);
            if ("tarjeta_ok".equals(e.tipo) || "tarjeta_denegada".equals(e.tipo)) {
                String desde = entre(e.detalle, "desde ", " hacia");
                String hacia = entre(e.detalle, "hacia ", ",");
                String resultado = "tarjeta_ok".equals(e.tipo) ? "OK" : "DENEGADO";
                sb.append("tarjeta_uso(").append(ev).append(',').append(atom(e.ts)).append(',')
                  .append(atom(e.persona)).append(',').append(atom(e.puerta)).append(',')
                  .append(atom(desde)).append(',').append(atom(hacia)).append(',')
                  .append(atom(resultado)).append(").\n");
                total++;
            } else if ("presencia".equals(e.tipo)) {
                int n = primerNumero(e.detalle);
                sb.append("presencia(").append(ev).append(',').append(atom(e.ts)).append(',')
                  .append(atom(e.modulo)).append(',').append(n).append(").\n");
                total++;
            } else if ("testimonio_ubicacion".equals(e.tipo)) {
                String testigo = entre(e.detalle, "testigo=", ";");
                sb.append("testimonio(").append(ev).append(',').append(atom(e.ts)).append(',')
                  .append(atom(e.persona)).append(',').append(atom(e.modulo)).append(',')
                  .append(atom(testigo)).append(").\n");
                total++;
            } else if ("corte".equals(e.tipo)) {
                corteIni = e.ts;
                corteIniId = ev;
            } else if ("restablecido".equals(e.tipo) && corteIni != null) {
                sb.append("corte(").append(corteIniId).append(',').append(atom(corteIni))
                  .append(',').append(ev).append(',').append(atom(e.ts)).append(").\n");
                total++;
                corteIni = null;
            }
        }

        List<Integer> idsCitados = idsCitados(eventos, personas, puertas);
        for (int id : idsCitados) {
            String ref = refDeEvidencia(id);
            if (ref == null) {
                continue;
            }
            String contenido = bd.evidenciaContenido(id);
            String desc = contenido == null ? "" : contenido;
            if (desc.length() > 70) {
                desc = desc.substring(0, 70);
            }
            sb.append("evidencia(").append(id).append(',').append(atom(ref)).append(',')
              .append(atom(desc)).append(").\n");
            total++;
        }

        File destino = new File(configuracion.dirBuild, nombreArchivo);
        Files.writeString(destino.toPath(), sb.toString(), StandardCharsets.UTF_8);

        List<String> aplicadas = new ArrayList<>();
        for (Modelo.Correccion c : correcciones) {
            aplicadas.add("corrección " + c.id + " sobre evidencia " + c.evidenciaId
                    + ": " + c.campo + " -> " + c.valorNuevo);
        }
        return new Exportado(destino.getPath(), total, aplicadas);
    }

    private List<Integer> idsCitados(List<Modelo.Evento> eventos,
                                     List<Modelo.Persona> personas,
                                     List<Modelo.Puerta> puertas) throws Exception {
        List<Integer> ids = new ArrayList<>();
        for (Modelo.Persona p : personas) {
            agregar(ids, bd.evidenciaDeLinea("personal.csv", p.tarjeta));
        }
        for (Modelo.Puerta p : puertas) {
            agregar(ids, bd.evidenciaDeLinea("estacion.csv", p.id + ","));
        }
        for (Modelo.Evento e : eventos) {
            if (e.evidenciaId > 0) {
                agregar(ids, e.evidenciaId);
            }
        }
        return ids;
    }

    private static void agregar(List<Integer> ids, int id) {
        if (id > 0 && !ids.contains(id)) {
            ids.add(id);
        }
    }

    private String refDeEvidencia(int id) throws Exception {
        return bd.refDeEvidencia(id);
    }

    /** Aplica una corrección registrada a la interpretación de un evento. */
    public static Modelo.Evento aplicarCorrecciones(Modelo.Evento e,
                                                    List<Modelo.Correccion> correcciones) {
        for (Modelo.Correccion c : correcciones) {
            if (c.evidenciaId != e.evidenciaId) {
                continue;
            }
            if ("ts".equals(c.campo)) {
                e = conTs(e, c.valorNuevo);
            } else if ("persona".equals(c.campo)) {
                e = conPersona(e, c.valorNuevo);
            } else if ("modulo".equals(c.campo)) {
                e = conModulo(e, c.valorNuevo);
            } else if ("puerta".equals(c.campo)) {
                e = conPuerta(e, c.valorNuevo);
            } else if ("detalle".equals(c.campo)) {
                e = conDetalle(e, c.valorNuevo);
            }
        }
        return e;
    }

    private static Modelo.Evento conTs(Modelo.Evento e, String v) {
        return new Modelo.Evento(e.id, v, e.fuente, e.ref, e.tipo, e.persona,
                e.modulo, e.puerta, e.detalle, e.evidenciaId, e.enVivo);
    }

    private static Modelo.Evento conPersona(Modelo.Evento e, String v) {
        return new Modelo.Evento(e.id, e.ts, e.fuente, e.ref, e.tipo, v,
                e.modulo, e.puerta, e.detalle, e.evidenciaId, e.enVivo);
    }

    private static Modelo.Evento conModulo(Modelo.Evento e, String v) {
        return new Modelo.Evento(e.id, e.ts, e.fuente, e.ref, e.tipo, e.persona,
                v, e.puerta, e.detalle, e.evidenciaId, e.enVivo);
    }

    private static Modelo.Evento conPuerta(Modelo.Evento e, String v) {
        return new Modelo.Evento(e.id, e.ts, e.fuente, e.ref, e.tipo, e.persona,
                e.modulo, v, e.detalle, e.evidenciaId, e.enVivo);
    }

    private static Modelo.Evento conDetalle(Modelo.Evento e, String v) {
        return new Modelo.Evento(e.id, e.ts, e.fuente, e.ref, e.tipo, e.persona,
                e.modulo, e.puerta, v, e.evidenciaId, e.enVivo);
    }

    static String entre(String texto, String inicio, String fin) {
        if (texto == null) {
            return "";
        }
        int i = texto.indexOf(inicio);
        if (i < 0) {
            return "";
        }
        int desde = i + inicio.length();
        int f = texto.indexOf(fin, desde);
        return f < 0 ? texto.substring(desde).trim() : texto.substring(desde, f).trim();
    }

    static int primerNumero(String texto) {
        if (texto == null) {
            return 0;
        }
        String numero = "";
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (Character.isDigit(c)) {
                numero += c;
            } else if (!numero.isEmpty()) {
                break;
            }
        }
        return numero.isEmpty() ? 0 : Integer.parseInt(numero);
    }

    /** Convierte un texto en un átomo Prolog entre comillas simples. */
    public static String atom(String texto) {
        if (texto == null) {
            texto = "";
        }
        String escapado = texto.replace("\\", "\\\\").replace("'", "''");
        return "'" + escapado + "'";
    }
}
