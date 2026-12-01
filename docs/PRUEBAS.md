# Pruebas ejecutadas

Todas estas pruebas se corrieron en Windows con JDK 25, GHC 9.10.3, SWI-Prolog 11,
Scala CLI 1.x y MySQL 26.7. Reproducirlas es parte de la sustentación.

## 1. Importación e integración (C1)

- Comando: `scripts\preparar.bat` y luego `scripts\iniciar.bat` (o
  `java -cp "java\build;java\lib\*" halley.Principal --reiniciar`).
- Resultado:

```
Haskell: Eventos en la linea de tiempo: 61 / Problemas detectados: 13
Evidencia guardada: 84 líneas de 8 fuentes.
Personas: 6 | Puertas: 8 | Eventos: 61 | Problemas: 13
Custodia SHA-256: OK
```

- Los 13 problemas incluyen: fila corrupta (`tarjetas.csv:8`), duplicado (`tarjetas.csv:5/6`),
  alias `LAB_B`, `SIN_ENERGIA`, alias de radio, dos contradicciones del corte, total de
  presencia 5/6, tarjeta perdida usada, antena sin respaldo y dos anomalías de temperatura.

## 2. Preguntas con evidencia (C2)

| Pregunta | Resultado observado |
|---|---|
| ¿Quién pudo estar en LAB-B de 00:30 a 01:30? | `si` — usos de IV-07 por P3 y P4 y testimonio de LP-04; aclara que la tarjeta no identifica al portador |
| ¿Quién pudo estar en GEN de 01:45 a 02:05? | `no_se_puede_saber` — cae en el corte 01:40–02:15 |
| ¿Dónde pudo estar IV-07 a las 01:00? | `si` — último registro por P3 hacia LAB-B + testimonio; aclara que es una posibilidad |
| ¿DV-02 pudo usar la tarjeta en P4? | `no` — la tarjeta no está autorizada en esa puerta |
| ¿Recorrido COM→ALM en 7 minutos? | `si` — ruta con 5 tramos = 10 min ≤ 7? (se informó el tiempo real de la ruta) |
| Pregunta inventada / sin datos | siempre responde `no_se_puede_saber` con explicación |

Cada respuesta vino con la tabla de evidencia citada (id, `archivo:línea`, contenido).

## 3. Corrección y reconstrucción (C5)

- Se registró: corrección #1 sobre `radio.txt:2`, campo `ts`, de `00:52` a `01:35`.
- La misma pregunta (LAB-B, 01:30–01:40) en modo `ORIGINAL` respondió `no` (presencia 0, sin
  testimonios en el intervalo); en modo `CORREGIDA` respondió `si` con el testimonio de LP-04 y
  una nota “corrección 1 aplicada”.
- `POST /api/reconstruir {"consultaId":2}` devolvió `"igual": true` con el texto guardado.
- El original `datos/radio.txt` no cambió; los triggers impiden UPDATE/DELETE sobre la
  evidencia (`ERROR 1644: La evidencia no se puede modificar ni borrar`).

## 4. Concurrencia (C4)

- `POST /api/concurrencia` con 8 hilos y la misma foto respondió `"iguales": true` en 1,2–2,2 s.
- Las 8 respuestas tienen el mismo estado y el mismo resumen; cada una quedó guardada como
  consulta independiente.

## 5. Estación en vivo y alertas (C3/C4)

- `java -jar scala/simulador.jar datos/lecturas_en_vivo.csv scala/cola_pendientes.jsonl 0.4 12`
  generó 12 lecturas; Java las guardó todas (`lecturasVivo: 12`, `rechazadas: 0`).
- Se creó una alerta para la consulta de Beto sobre GEN 02:30–03:30 cuando llegó una presencia
  en GEN a las 02:30 (motivo registrado en la tabla `alerta`).
- Registrar una corrección sobre evidencia usada por una consulta generó alerta para ese
  investigador (“puede repetirla en modo corregido”).

## 6. Robustez (lecturas no perdidas)

1. Con 12 lecturas ya recibidas se apagó el servidor Java.
2. Se generaron 6 lecturas más (el CSV creció a 18 líneas, la cola quedó vacía y se borró).
3. Se reinició Java: `lecturasVivo: 18`, evidencia 102 (84 + 18), eventos 79 (61 + 18),
   `cadena: OK`, `rechazadas: 0`. Ninguna lectura se perdió y ninguna se duplicó.

## 7. Informe (C6)

- `POST /api/informe` generó `informe_halley7.txt` (248 líneas) con las nueve secciones:
  fuentes y SHA-256, verificación de custodia, problemas, línea de tiempo, consultas con
  evidencia, correcciones, alertas, lecturas en vivo y límites de la evidencia.

## 8. Interfaz

- `GET /` respondió 200 con la página (23 KB) y el JavaScript pasó `node --check`.
- El control del simulador desde la página (iniciar/detener con intervalo) funcionó y el
  registro de salida se mostró en pantalla.
