# Halley-7 — lo que pasó durante la tormenta

Sistema forense académico del proyecto final de **Paradigmas del Lenguaje 2026-03**.
Integra los ocho archivos de evidencia del anexo A, responde preguntas honestas a varios
investigadores, recibe lecturas de la estación en vivo y genera un informe del caso.

**Tecnologías y responsabilidad (ninguna es decorativa):**

| Tecnología | Responsabilidad |
|---|---|
| **Java** | Coordina todo, guarda la evidencia en MySQL, atiende a los investigadores (servidor web local), vigila la estación en vivo, aplica la concurrencia y genera el informe. |
| **Haskell** | C1: lee y valida las ocho fuentes, normaliza identidades/UTC, detecta duplicados, fila corrupta, alias y contradicciones; produce la línea de tiempo y los problemas. |
| **Prolog** | C2: razona con hechos y reglas (accesos, puertas, recorridos sin ciclos, ubicaciones, uso de tarjetas) y responde con tres valores: `si`, `no`, `no_se_puede_saber`, citando evidencia. |
| **Scala** | C3: genera lecturas nuevas (presencia, temperatura, tarjetas) con velocidad configurable y cola durable, de modo que ninguna lectura se pierde. |
| **MySQL** | Persistencia relacional con custodia: cadena de hashes SHA-256 por fila, triggers que bloquean modificar/borrar la evidencia y tabla aparte de correcciones. |

## 1. Requisitos (Windows)

Instala y agrega al `PATH`: JDK 17 o superior, GHC (con ghcup), SWI-Prolog, Scala CLI y
MySQL Server (probado con 26.7; funciona con 8.0). Comprueba con:

```
java -version
runghc --version
swipl --version
scala-cli version
```

Las rutas de MySQL se configuran en `scripts\entorno.bat` si no están en la carpeta por defecto.

## 2. Ejecución

1. Descomprime el proyecto y entra a la carpeta `Halley7`.
2. Ejecuta **una sola vez** `scripts\preparar.bat` (inicializa la base local, compila Java y empaqueta el simulador).
3. Ejecuta `scripts\iniciar.bat`. Se inicia MySQL (puerto 33306), el servidor Java y se abre
   el navegador en `http://127.0.0.1:8080`.
4. Para detener: cierra la ventana **“Halley-7 servidor”** (Ctrl+C). Para apagar MySQL:
   `scripts\mysql_detener.bat`.

La primera ejecución importa automáticamente los ocho archivos con Haskell (unos segundos).
Si los archivos ya estaban importados, el sistema lo detecta y no duplica la evidencia.

## 3. Qué se puede hacer en la página

- **Preguntar** (Prolog): quién pudo estar en un módulo y cuándo; dónde pudo estar una
  persona a una hora; si un recorrido es posible en cierto tiempo; si una tarjeta pudo usarse
  en una puerta. Cada respuesta cita la evidencia y aclara sus límites.
- **Modo original / corregido**: la misma pregunta puede responderse con la evidencia original
  o con las correcciones registradas.
- **Estación en vivo** (Scala): iniciar/detener el simulador y ver las lecturas que llegan.
- **Alertas**: cuando una lectura nueva afecta una pregunta ya respondida, el investigador recibe
  una alerta (y también cuando se corrige una evidencia que su respuesta usó).
- **Línea de tiempo**, **problemas detectados**, **fuentes y cadena de custodia**.
- **Registrar correcciones** sin tocar los originales.
- **Probar 8 consultas simultáneas** con la misma foto: todas reciben la misma respuesta.
- **Reconstruir una consulta** con su misma foto y correcciones y comparar exactamente.
- **Generar `informe_halley7.txt`**.

## 4. Problemas que el sistema detecta en las fuentes

Fila corrupta en `tarjetas.csv:8`; duplicado exacto `tarjetas.csv:5/6`; alias `LAB_B`; fila
comodín `01.40;*;SIN_ENERGIA`; alias de radio (“jefe”, “Luka”); contradicción de horas del
corte entre energía, radio y bitácora; total de presencia de 02:20 que suma 5 de 6; uso de la
tarjeta LP-04 después de reportada como perdida; “antena del sur” sin respaldo en los planos;
caída anómala de temperatura del almacén. Todo se conserva: la evidencia original no se edita.

## 5. Estructura

```
Halley7/
  datos/        los ocho archivos originales (no se modifican)
  haskell/      Main.hs        C1 validación e integración
  prolog/       halley.pl      C2 reglas de razonamiento
  scala/        Simulador.scala C3 estación en vivo con cola durable
  java/src/     código Java (coordinación, custodia, web, informe)
  java/lib/     MySQL Connector y Gson
  web/          index.html (una sola página, sin dependencias externas)
  scripts/      preparar.bat, iniciar.bat, simulador.bat, mysql_detener.bat, entorno.bat
  build/        archivos generados (línea de tiempo, hechos para Prolog, registros)
  mysql-datos/  base local del proyecto (se crea con preparar.bat)
  docs/         arquitectura, protocolo, decisiones, pruebas, reparto, guion de demo, uso de IA
```

## 6. Límites honestos

- El titular de una tarjeta no prueba quién la llevaba.
- El sensor de presencia cuenta personas, no las identifica.
- Durante el corte (01:40–02:15) los lectores no registraron: la respuesta correcta suele ser
  “no se puede saber”. El sistema nunca inventa una respuesta.
- La base local usa `root` sin contraseña y solo escucha en `127.0.0.1`: es para la demostración,
  no para producción.

## 7. Documentos del equipo

`docs/ARQUITECTURA.md`, `docs/PROTOCOLO.md`, `docs/DECISIONES.md`, `docs/PRUEBAS.md`,
`docs/REPARTO.md`, `docs/GUION_DEMOSTRACION.md` y `docs/USO_IA.md`.

## 8. Uso de IA

El equipo usó asistencia de IA durante el desarrollo; los detalles y lo que cada integrante debe
poder explicar están en `docs/USO_IA.md`. La rúbrica exige declararlo y defender las decisiones.
