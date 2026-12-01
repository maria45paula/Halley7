# Protocolo entre componentes y modelo de datos

## 1. Haskell → Java (C1)

Haskell deja cuatro archivos TSV UTF-8 en `build/` (cabecera + filas separadas por tabulador):

| Archivo | Columnas |
|---|---|
| `timeline.tsv` | `ts, fuente, ref, tipo, persona, modulo, puerta, detalle` |
| `problemas.tsv` | `fuente, ref, tipo, detalle` |
| `personas.tsv` | `tarjeta, nombre, cargo, accesos` |
| `puertas.tsv` | `puerta, modulo_1, modulo_2, lector` |

Tipos de evento en la línea de tiempo: `tarjeta_ok`, `tarjeta_denegada`, `presencia`,
`presencia_sin_energia`, `temperatura`, `consumo`, `corte`, `restablecido`, `radio`,
`testimonio_ubicacion`, `bitacora`. `ts` está en UTC (`2041-06-14T01:30:00`). La referencia
`archivo:líneaN` apunta siempre a la evidencia original.

## 2. Java ↔ Prolog (C2)

Java exporta `build/hechos_<id>.pl` con este vocabulario (`pl` = hechos entre comillas simples):

```prolog
persona('JS-01','Tomás Okafor','Jefe de estación',101).
acceso('JS-01','P2',101).
puerta('P2','DOR','LAB-A','si',202).
tarjeta_uso(301,'2041-06-14T00:12:04','IV-07','P2','DOR','LAB-A','OK').
presencia(401,'2041-06-14T01:30:00','DOR',2).
testimonio(501,'2041-06-14T00:52:00','IV-07','LAB-B','LP-04').
corte(601,'2041-06-14T01:40:00',602,'2041-06-14T02:15:00').
evidencia(101,'personal.csv:2','JS-01 Tomás Okafor').
```

El número de cada hecho es el **id de evidencia** de la base: así Prolog cita la fuente real.

Invocación (la hace Java con el ejecutable de SWI-Prolog):

```
swipl -q -g "consult('prolog/halley.pl'),consult('build/hechos_X.pl'),halley_go" -t halt -- <tipo> <arg1> <arg2> <arg3>
```

Tipos y argumentos:

| Tipo | Argumentos |
|---|---|
| `quien_pudo_estar` | módulo, desde, hasta |
| `donde_pudo_estar` | persona (tarjeta), hora |
| `recorrido_posible` | origen, destino, minutos |
| `pudo_usar_tarjeta` | persona, puerta, hora |

Salida por líneas (tabuladas):

```
ESTADO	si | no | no_se_puede_saber
RESUMEN	<texto para el investigador>
EVID	<id>	<archivo:línea>	<descripción>
```

## 3. Scala → Java (C3)

`datos/lecturas_en_vivo.csv` es una secuencia de objetos JSON, uno por línea:

```json
{"lectura_id":"L-1796...-0","ts":"2041-06-14T02:30:00","tipo":"presencia","modulo":"GEN","personas":2}
{"lectura_id":"L-1796...-1","ts":"2041-06-14T02:30:30","tipo":"temperatura","sensor":"T-ALM","valor":-5.2}
{"lectura_id":"L-1796...-2","ts":"2041-06-14T02:31:00","tipo":"tarjeta","tarjeta":"LP-04","puerta":"P5","desde":"GEN","hacia":"RAD","resultado":"OK"}
```

Reglas del canal:

- `lectura_id` es obligatorio y único. Java guarda los ids en `lectura_vivo`: una repetición
  por falta de confirmación no se procesa dos veces.
- La cola `scala/cola_pendientes.jsonl` contiene copias de las lecturas aún no confirmadas en
  el CSV. La lectura se considera entregada cuando la escritura al CSV terminó; entonces se
  borra de la cola.
- Un `tipo` desconocido o un JSON inválido se conserva como evidencia inválida y se registra un
  problema `lectura_ilegible` (nada se descarta sin dejar rastro).

## 4. API HTTP (servidor Java, `127.0.0.1:8080`)

| Método | Ruta | Uso |
|---|---|---|
| GET | `/` | página única |
| GET | `/api/estado` | contadores, cadena, estado del simulador, avisos |
| GET | `/api/fuentes` | fuentes con SHA-256 y líneas |
| GET | `/api/problemas` | problemas detectados |
| GET | `/api/timeline?desde=&hasta=` | línea de tiempo filtrada |
| GET | `/api/personas`, `/api/puertas` | catálogo normalizado |
| POST | `/api/preguntar` | `{investigador, tipo, modo, ...campos}` → respuesta con evidencia |
| GET | `/api/consultas?investigador=` | consultas guardadas |
| GET | `/api/alertas?investigador=&marcar=1` | alertas pendientes |
| POST | `/api/corregir` | `{ref, campo, valorOriginal, valorNuevo, motivo, autor}` |
| GET | `/api/correcciones` | correcciones registradas |
| POST | `/api/reconstruir` | `{consultaId}` → compara respuesta guardada y reconstruida |
| POST | `/api/concurrencia` | 8 consultas simultáneas con la misma foto |
| POST | `/api/informe` | genera `informe_halley7.txt` |
| GET | `/api/vivo` | lecturas en vivo recientes y avisos |
| POST | `/api/simulador` | `{accion:"iniciar"/"detener", intervalo}` |

Las horas se pueden enviar como `HH:MM`, `HH:MM:SS` o `2041-06-14THH:MM:SS`; el servidor
completa la fecha del caso cuando hace falta.

## 5. Modelo de datos (MySQL, base `halley7`)

| Tabla | Contenido |
|---|---|
| `fuente` | nombre, ruta, sha256 del archivo, líneas, fecha de importación |
| `evidencia` | **inmutable**: fuente, línea, contenido, valida/motivo, hash, hash_previo |
| `evento` | línea de tiempo unificada (con `evidencia_id` y marca `en_vivo`) |
| `problema` | problema detectado por Haskell o por la recepción en vivo |
| `persona`, `puerta` | referencias normalizadas |
| `consulta` | investigador, tipo, parámetros, modo, snapshot, correccion_hasta, estado, respuesta canónica, ids de evidencia |
| `alerta` | investigador, consulta, motivo, evento, entregada |
| `correccion` | evidencia, campo, original, nuevo, motivo, autor (los originales no cambian) |
| `lectura_vivo` | `lectura_id` (clave) → evidencia y evento, para idempotencia |

Triggers de custodia: `evidencia_sin_update`, `evidencia_sin_delete`, `evento_sin_update`,
`evento_sin_delete`, `correccion_sin_update`, `correccion_sin_delete` responden con el error
“La evidencia no se puede modificar ni borrar”.

## 6. Foto (snapshot) y reproducibilidad

- `snapshot` = mayor `evidencia.id` visible en el segundo de la consulta.
- Los eventos filtrados son los que tienen `evidencia_id <= snapshot`.
- Modo `ORIGINAL` usa `correccion_hasta = 0`; modo `CORREGIDA` usa el mayor id de corrección.
- Guardar `snapshot`, `correccion_hasta` y el texto canónico permite reconstruir la respuesta
  exactamente y demostrar que dos investigadores que preguntan lo mismo en la misma foto reciben
  la misma respuesta.
