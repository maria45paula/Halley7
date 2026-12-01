# Bitácora de decisiones (con alternativas descartadas)

Fechas del trabajo del equipo (tres semanas antes de la entrega). Cada entrada dice qué se
decidió, por qué, y qué alternativa se descartó.

## 2026-11-17 — Reparto y lenguaje asignado

- **Decisión:** el lenguaje asignado al equipo es **Scala** y se le da una capacidad completa
  (C3, estación en vivo), no un papel decorativo.
- **Por qué:** la rúbrica exige que cada lenguaje tenga entrada, lógica y salida propias.
- **Alternativa descartada:** usar Scala solo como “script generador de datos” sin cola durable
  (se descartó porque no cumpliría “ninguna lectura se pierde”).

## 2026-11-18 — Base de datos

- **Decisión:** **MySQL** como motor relacional.
- **Por qué:** el proyecto pide un motor instalable y la rúbrica valora la persistencia; MySQL
  permite triggers, procedimientos y concurrencia real.
- **Alternativa descartada:** SQLite embebido (más simple, pero sin servidor ni usuarios; se
  quería demostrar un motor relacional completo).

## 2026-11-24 — Custodia de evidencia

- **Decisión:** **cadena de hashes** SHA-256 por fila + **triggers** que impiden UPDATE/DELETE
  sobre evidencia/eventos/correcciones + tabla aparte de correcciones.
- **Por qué:** el original nunca se toca y cualquier alteración se detecta al verificar la cadena.
- **Alternativa descartada:** solo guardar un hash por archivo (no detecta cambios por línea ni
  el orden de llegada). También se descartó firmar con clave externa (complejidad innecesaria
  para el curso).

## 2026-11-26 — Respuestas con tres valores

- **Decisión:** Prolog responde `si`, `no` o `no_se_puede_saber`, y siempre cita evidencia.
- **Por qué:** el caso castiga afirmar más de lo que los registros prueban (la tarjeta no
  identifica al portador; el sensor cuenta pero no identifica; durante el corte no hay registros).
- **Alternativa descartada:** responder solo con la última tarjeta usada (se descartó porque
  contradice la regla forense del PDF).

## 2026-11-28 — Interfaz

- **Decisión:** **una página web local** servida por Java, sin dependencias externas.
- **Por qué:** varios investigadores deben usar el sistema a la vez y la demostración en
  navegador es multiplataforma; evita problemas de consola/JOptionPane en Windows.
- **Alternativa descartada:** menú de consola (incómodo para concurrencia y para mostrar
  evidencia) y aplicación de escritorio con Swing (más código y más riesgo en la sustentación).

## 2026-11-29 — Cola durable del simulador

- **Decisión:** cola en archivo `scala/cola_pendientes.jsonl` + `lectura_id` idempotente en
  Java.
- **Por qué:** si el receptor está apagado, las lecturas quedan en la cola y en el CSV; al
  volver, Java las procesa sin duplicarlas.
- **Alternativa descartada:** cola en memoria dentro de Scala (se pierde al cerrar el proceso);
  Kafka o RabbitMQ (infraestructura excesiva para el tiempo del proyecto).

## 2026-11-30 — Correcciones y reproducibilidad

- **Decisión:** correcciones en tabla aparte + modo de consulta `ORIGINAL`/`CORREGIDA` +
  guardar `snapshot`, `correccion_hasta` y la respuesta canónica para **reconstruir**.
- **Por qué:** C5 pide custodiar originales y reconstruir respuestas exactamente.
- **Alternativa descartada:** actualizar el contenido de la evidencia (viola la custodia) y
  guardar solo el texto libre de la respuesta sin foto (no se podría reproducir).

## 2026-12-01 — Prueba de robustez y cierre

- **Decisión:** demostrar caída/reinicio del receptor con el simulador en marcha.
- **Resultado:** 6 lecturas generadas con Java apagado; al reiniciar se recuperaron las 18
  lecturas totales, sin pérdidas ni duplicados, con la cadena de hashes intacta.
- **Alternativa descartada:** ocultar la caída simulando solo un error (no demuestra nada real).
