# Arquitectura del sistema Halley-7

## 1. Responsabilidad de cada paradigma

- **Haskell (funcional, C1).** Funciones puras que transforman el texto de cada fuente en
  eventos, personas, puertas y problemas. Toda la lectura de archivos está en `main`; las
  funciones de análisis no tienen efectos. La normalización (UTC, alias, LAB_B) ocurre aquí.
- **Prolog (lógico, C2).** Los hechos describen personas, accesos, puertas, usos de tarjeta,
  presencias, testimonios, cortes y evidencia. Las reglas calculan quién pudo estar, dónde
  pudo estar, recorridos simples (sin ciclos por las visitas) y si una tarjeta pudo usarse.
  La respuesta usa tres valores y siempre cita evidencia; sin registro responde
  `no_se_puede_saber`.
- **Scala (multiparadigma, C3).** Objetos y funciones para generar lecturas y mantener una
  cola durable en archivo: la lectura se guarda en la cola, se intenta escribir en el CSV y
  solo se borra de la cola cuando la escritura se confirmó.
- **Java (orientado a objetos, C4/C5/C6).** Clases pequeñas con una responsabilidad cada una:
  `BaseDatos` (JDBC, hashes, triggers), `Importador`, `EnVivo`, `Consultas`, `Alertas`,
  `Informe`, `Servidor`, `Principal`. El servidor HTTP usa un grupo de hilos para atender a
  varios investigadores a la vez.
- **MySQL.** Motor relacional instalable, con triggers y procedimientos: permite demostrar
  custodia (inmutabilidad) y consultas concurrentes de forma verificable.

**Si se elimina un lenguaje se pierde su capacidad:** sin Haskell no hay validación
sistemática de las ocho fuentes ni línea de tiempo normalizada; sin Prolog no hay razonamiento
de rutas/permisos ni respuestas con evidencia; sin Scala no hay estación en vivo con cola
durable; sin Java no hay integración, custodia transaccional, concurrencia ni informe.

## 2. Flujo de la evidencia (C1 y C5)

1. Java ejecuta Haskell con `datos/ build/` y obtiene `timeline.tsv`, `problemas.tsv`,
   `personas.tsv`, `puertas.tsv`.
2. Java inserta **cada línea original** en la tabla `evidencia` con su SHA-256 encadenado:
   `hash_fila = SHA-256(hash_fila_anterior + "|" + fuente + "|" + línea + "|" + contenido)`.
3. Los problemas se guardan en la tabla `problema`; la fila corrupta se marca `valida = 0`.
4. Los triggers `evidencia_sin_update/delete`, `evento_sin_update/delete` y
   `correccion_sin_update/delete` impiden modificar o borrar lo ya custodiado.
5. `verificarCadena()` recorre toda la tabla y confirma que cada fila coincide con su hash y
   con el anterior. El resultado se muestra en la página y en el informe.

## 3. Flujo de las preguntas (C2 y C4)

1. Java toma una **foto** (`snapshot`): el mayor id de evidencia del segundo actual. Las
   consultas del mismo segundo usan exactamente la misma foto.
2. Java exporta los hechos a un archivo propio por consulta (así ocho consultas corren en
   paralelo sin pisarse) y ejecuta SWI-Prolog.
3. Prolog imprime `ESTADO`, `RESUMEN` y `EVID` (id, referencia y descripción de cada evidencia).
4. Java guarda la consulta con su foto, el modo (`ORIGINAL`/`CORREGIDA`), el número de
   correcciones usadas y el texto canónico de la respuesta.
5. **Reconstruir** vuelve a exportar con la misma foto y correcciones y compara el texto; debe
   coincidir exactamente.
6. Cuando llega evidencia nueva (o se registra una corrección), `Alertas` revisa las consultas
   vigentes y crea alertas para los investigadores afectados.

## 4. Flujo en vivo (C3)

1. Scala escribe cada lectura como una línea JSON en `datos/lecturas_en_vivo.csv`, previa copia
   en `scala/cola_pendientes.jsonl` (cola durable).
2. Java lee el archivo cada 700 ms, guarda cada línea como evidencia (`lecturas_en_vivo.csv:N`)
   con hash y crea el evento correspondiente.
3. Cada lectura trae un `lectura_id`; la tabla `lectura_vivo` lo registra una sola vez. Si el
   simulador repite una lectura por falta de confirmación, Java la ignora (idempotencia).
4. Si Java estuvo apagado, al volver lee el archivo completo y procesa lo pendiente.

## 5. Correcciones (C5)

- La corrección se guarda en la tabla `correccion` (evidencia, campo, valor original, valor
  nuevo, motivo, autor). El original **no se modifica** y los triggers lo impiden.
- Al responder en modo `CORREGIDA` se sustituyen los campos corregidos solo en la
  interpretación (los eventos exportados a Prolog); la respuesta deja una nota con la
  corrección aplicada.
- Las consultas que usaron esa evidencia reciben una alerta para que el investigador repita la
  pregunta en modo corregido si lo considera necesario.
