@echo off
chcp 65001 >nul
rem Ejecuta el simulador Scala en su propia ventana.
rem Uso: scripts\simulador.bat [segundos_entre_lecturas] [total_lecturas]
cd /d "%~dp0.."
call scripts\entorno.bat
set INTERVALO=%1
if "%INTERVALO%"=="" set INTERVALO=2
set TOTAL=%2
if "%TOTAL%"=="" set TOTAL=240

if exist scala\simulador.jar (
  java -jar scala\simulador.jar datos\lecturas_en_vivo.csv scala\cola_pendientes.jsonl %INTERVALO% %TOTAL%
) else (
  scala-cli run scala\Simulador.scala -- datos\lecturas_en_vivo.csv scala\cola_pendientes.jsonl %INTERVALO% %TOTAL%
)
