package halley;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Recepción de la estación en vivo (C3).
 * El simulador (Scala) agrega lecturas al final de datos/lecturas_en_vivo.csv.
 * Java vigila ese archivo, guarda cada lectura como evidencia con hash y crea
 * el evento correspondiente. Si Java estuvo apagado, al volver lee todo lo que
 * quedó pendiente. Cada lectura trae un lectura_id: si el simulador la repite
 * por falta de confirmación, no se guarda dos veces.
 */
public class EnVivo implements Runnable {

    private final Config configuracion;
    private final BaseDatos bd;
    private final Alertas alertas;
    private final File archivo;
    private final ArrayList<String> ultimosAvisos = new ArrayList<>();

    private volatile boolean activo = true;
    private long lecturasGuardadas;
    private long lecturasRechazadas;

    public EnVivo(Config configuracion, BaseDatos bd, Alertas alertas) {
        this.configuracion = configuracion;
        this.bd = bd;
        this.alertas = alertas;
        this.archivo = new File(configuracion.dirDatos, "lecturas_en_vivo.csv");
    }

    public void iniciar() {
        try {
            if (!archivo.exists()) {
                archivo.createNewFile();
            }
        } catch (Exception e) {
            System.err.println("No se pudo crear el archivo en vivo: " + e.getMessage());
        }
        Thread hilo = new Thread(this, "receptor-en-vivo");
        hilo.setDaemon(true);
        hilo.start();
    }

    public void detener() {
        activo = false;
    }

    public long lecturasGuardadas() {
        return lecturasGuardadas;
    }

    public long lecturasRechazadas() {
        return lecturasRechazadas;
    }

    public synchronized List<String> ultimosAvisos() {
        return new ArrayList<>(ultimosAvisos);
    }

    private synchronized void guardarAviso(String aviso) {
        ultimosAvisos.add(aviso);
        if (ultimosAvisos.size() > 50) {
            ultimosAvisos.remove(0);
        }
    }

    @Override
    public void run() {
        while (activo) {
            try {
                revisarArchivo();
            } catch (Exception e) {
                System.err.println("Error al leer lecturas en vivo: " + e.getMessage());
            }
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void revisarArchivo() throws Exception {
        if (!archivo.exists()) {
            return;
        }
        String texto = Importador.leerArchivo(archivo.toPath());
        List<String> lineas = Importador.dividirLineas(texto);
        for (int i = 0; i < lineas.size(); i++) {
            String linea = lineas.get(i).trim();
            if (linea.isEmpty()) {
                continue;
            }
            procesarLinea(linea, i + 1);
        }
    }

    private void procesarLinea(String linea, int numeroLinea) throws Exception {
        JsonObject datos;
        try {
            JsonElement elemento = JsonParser.parseString(linea);
            if (!elemento.isJsonObject()) {
                throw new IllegalArgumentException("no es un objeto JSON");
            }
            datos = elemento.getAsJsonObject();
        } catch (Exception e) {
            registrarIlegible(linea, numeroLinea, e.getMessage());
            return;
        }
        String lecturaId = texto(datos, "lectura_id");
        String ts = texto(datos, "ts");
        String tipo = texto(datos, "tipo");
        if (lecturaId.isEmpty() || ts.isEmpty() || tipo.isEmpty()) {
            registrarIlegible(linea, numeroLinea,
                    "faltan lectura_id, ts o tipo");
            return;
        }
        if (bd.existeLecturaVivo(lecturaId)) {
            return;
        }

        Modelo.Evento evento = construirEvento(datos, ts, tipo);
        if (evento == null) {
            registrarIlegible(linea, numeroLinea, "tipo de lectura desconocido: " + tipo);
            return;
        }
        int evidenciaId = bd.insertarEvidencia("lecturas_en_vivo.csv", numeroLinea, linea,
                true, null);
        long eventoId = bd.insertarEvento(new Modelo.Evento(0, evento.ts,
                "lecturas_en_vivo.csv", "lecturas_en_vivo.csv:" + numeroLinea,
                evento.tipo, evento.persona, evento.modulo, evento.puerta,
                evento.detalle, evidenciaId, true));
        bd.registrarLecturaVivo(lecturaId, evidenciaId, eventoId);
        lecturasGuardadas++;

        Modelo.Evento guardado = new Modelo.Evento(eventoId, evento.ts, "lecturas_en_vivo.csv",
                "lecturas_en_vivo.csv:" + numeroLinea, evento.tipo, evento.persona,
                evento.modulo, evento.puerta, evento.detalle, evidenciaId, true);
        for (String aviso : alertas.evaluar(guardado)) {
            guardarAviso(aviso);
        }
    }

    private Modelo.Evento construirEvento(JsonObject datos, String ts, String tipo) {
        switch (tipo) {
            case "presencia": {
                int personas = numero(datos, "personas");
                String modulo = texto(datos, "modulo");
                if (modulo.isEmpty()) {
                    return null;
                }
                return new Modelo.Evento(0, ts, "", "", "presencia", null, modulo, null,
                        personas + " personas según sensor (en vivo; no identifica a nadie)",
                        0, true);
            }
            case "temperatura": {
                String sensor = texto(datos, "sensor");
                double valor = decimal(datos, "valor");
                if (sensor.isEmpty()) {
                    return null;
                }
                String modulo = sensor.startsWith("T-") ? sensor.substring(2) : sensor;
                return new Modelo.Evento(0, ts, "", "", "temperatura", null, modulo, null,
                        sensor + " " + valor + " °C (en vivo)", 0, true);
            }
            case "tarjeta": {
                String tarjeta = texto(datos, "tarjeta");
                String puerta = texto(datos, "puerta");
                String desde = texto(datos, "desde");
                String hacia = texto(datos, "hacia");
                String resultado = texto(datos, "resultado");
                if (tarjeta.isEmpty() || puerta.isEmpty()) {
                    return null;
                }
                String tipoEvento = "DENEGADO".equalsIgnoreCase(resultado)
                        ? "tarjeta_denegada" : "tarjeta_ok";
                return new Modelo.Evento(0, ts, "", "", tipoEvento, tarjeta, hacia, puerta,
                        "desde " + desde + " hacia " + hacia + ", resultado "
                                + ("DENEGADO".equalsIgnoreCase(resultado) ? "DENEGADO" : "OK")
                                + " (en vivo)", 0, true);
            }
            default:
                return null;
        }
    }

    private void registrarIlegible(String linea, int numeroLinea, String motivo)
            throws Exception {
        try {
            JsonObject datos = JsonParser.parseString(linea).getAsJsonObject();
            String lecturaId = texto(datos, "lectura_id");
            if (!lecturaId.isEmpty() && bd.existeLecturaVivo(lecturaId)) {
                return;
            }
        } catch (Exception ignorado) {
            // sin lectura_id no hay forma de deduplicar
        }
        bd.insertarEvidencia("lecturas_en_vivo.csv", numeroLinea, linea, false,
                "lectura en vivo ilegible: " + motivo);
        bd.insertarProblema(new Modelo.Problema(0, "lecturas_en_vivo.csv",
                "lecturas_en_vivo.csv:" + numeroLinea, "lectura_ilegible",
                "no se pudo interpretar la lectura: " + motivo));
        lecturasRechazadas++;
    }

    private static String texto(JsonObject datos, String campo) {
        return datos.has(campo) && !datos.get(campo).isJsonNull()
                ? datos.get(campo).getAsString().trim() : "";
    }

    private static int numero(JsonObject datos, String campo) {
        try {
            return datos.has(campo) ? datos.get(campo).getAsInt() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static double decimal(JsonObject datos, String campo) {
        try {
            return datos.has(campo) ? datos.get(campo).getAsDouble() : 0;
        } catch (Exception e) {
            return 0;
        }
    }
}
