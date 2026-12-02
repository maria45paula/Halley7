package halley;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Alertas para varios investigadores (C4).
 * Cuando llega evidencia nueva se revisan las consultas guardadas: si la
 * nueva evidencia puede cambiar la respuesta, se registra una alerta para el
 * investigador que hizo esa consulta.
 */
public class Alertas {

    private final BaseDatos bd;

    public Alertas(BaseDatos bd) {
        this.bd = bd;
    }

    public List<String> evaluar(Modelo.Evento nuevo) throws Exception {
        List<String> avisos = new ArrayList<>();
        for (Modelo.ConsultaGuardada consulta : bd.consultasVigentes()) {
            String motivo = motivoSiAfecta(consulta, nuevo);
            if (motivo != null) {
                bd.insertarAlerta(consulta.investigador, consulta.id, motivo, nuevo.id);
                avisos.add(consulta.investigador + ": " + motivo);
            }
        }
        return avisos;
    }

    /** Devuelve el motivo si la evidencia nueva puede cambiar esa respuesta. */
    private String motivoSiAfecta(Modelo.ConsultaGuardada consulta, Modelo.Evento e)
            throws Exception {
        Map<String, String> p = Consultas.leerParametros(consulta.parametros);
        String ref = e.ref == null ? "evidencia nueva" : e.ref;
        if (consulta.tipo.equals("quien_pudo_estar")) {
            if (p.getOrDefault("modulo", "").equals(e.modulo)
                    && dentro(e.ts, p.get("desde"), p.get("hasta"))) {
                return "nueva lectura en " + e.modulo + " a las " + e.ts
                        + " (" + ref + ") afecta su pregunta de quién pudo estar";
            }
        } else if (consulta.tipo.equals("donde_pudo_estar")) {
            if (p.getOrDefault("persona", "").equals(e.persona)
                    && cerca(e.ts, p.get("hora"), 600)) {
                return "nueva evidencia de " + e.persona + " a las " + e.ts
                        + " (" + ref + ") afecta su pregunta de ubicación";
            }
        } else if (consulta.tipo.equals("pudo_usar_tarjeta")) {
            boolean esUso = "tarjeta_ok".equals(e.tipo) || "tarjeta_denegada".equals(e.tipo);
            if (esUso && p.getOrDefault("persona", "").equals(e.persona)
                    && p.getOrDefault("puerta", "").equals(e.puerta)
                    && cerca(e.ts, p.get("hora"), 300)) {
                return "nuevo uso de la tarjeta " + e.persona + " en " + e.puerta
                        + " a las " + e.ts + " (" + ref + ") afecta su pregunta";
            }
            if ("presencia".equals(e.tipo) && dentro(e.ts, p.get("hora"), p.get("hora"))) {
                return "nueva presencia cerca de la hora consultada (" + ref + ")";
            }
        }
        return null;
    }

    private static boolean dentro(String ts, String desde, String hasta) {
        if (ts == null || desde == null || hasta == null) {
            return false;
        }
        return ts.compareTo(desde) >= 0 && ts.compareTo(hasta) <= 0;
    }

    private static boolean cerca(String ts, String hora, int segundos) {
        try {
            LocalDateTime a = LocalDateTime.parse(ts);
            LocalDateTime b = LocalDateTime.parse(hora);
            return Math.abs(Duration.between(a, b).getSeconds()) <= segundos;
        } catch (Exception e) {
            return false;
        }
    }
}
