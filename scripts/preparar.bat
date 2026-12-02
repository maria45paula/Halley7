@echo off
chcp 65001 >nul
cd /d "%~dp0.."
call scripts\entorno.bat

echo ============================================================
echo  Halley-7 - Preparacion (se ejecuta UNA vez)
echo ============================================================

echo.
echo [1/4] Comprobando herramientas...
where java >nul 2>nul
if errorlevel 1 (
  echo   FALTA Java. Instala JDK 17 o superior y agregalo al PATH.
  exit /b 1
)
where javac >nul 2>nul
if errorlevel 1 (
  echo   FALTA javac. Instala el JDK completo, no solo el runtime.
  exit /b 1
)
where runghc >nul 2>nul
if errorlevel 1 (
  echo   FALTA runghc. Instala GHC con ghcup y agrega C:\ghcup\bin al PATH.
  exit /b 1
)
where swipl >nul 2>nul
if errorlevel 1 (
  echo   FALTA swipl. Instala SWI-Prolog y agrega su carpeta bin al PATH.
  exit /b 1
)
where scala-cli >nul 2>nul
if errorlevel 1 (
  echo   FALTA scala-cli. Instala Scala CLI y agrega su carpeta al PATH.
  exit /b 1
)
if not exist "%HALLEY_MYSQL_BIN%\mysqld.exe" (
  echo   FALTA MySQL. Revisa la ruta en scripts\entorno.bat.
  exit /b 1
)
echo   Java, GHC, SWI-Prolog, Scala CLI y MySQL: OK

echo.
echo [2/4] Preparando la base de datos local (MySQL en el puerto %HALLEY_MYSQL_PORT%)...
if not exist "%HALLEY_MYSQL_DATOS%\data" mkdir "%HALLEY_MYSQL_DATOS%\data"
if not exist "%HALLEY_MYSQL_DATOS%\data\mysql" (
  echo   Inicializando carpeta de datos de MySQL...
  "%HALLEY_MYSQL_BIN%\mysqld" --initialize-insecure --datadir="%HALLEY_MYSQL_DATOS%\data"
) else (
  echo   La carpeta de datos ya existe.
)

echo.
echo [3/4] Compilando Java...
if not exist java\build mkdir java\build
javac -encoding UTF-8 -cp "java\lib\*" -d java\build java\src\halley\*.java
if errorlevel 1 (
  echo   ERROR al compilar Java. Revisa el mensaje anterior.
  exit /b 1
)
echo   Java compilado en java\build

echo.
echo [4/4] Empaquetando el simulador Scala (puede tardar la primera vez)...
call scala-cli --power package scala\Simulador.scala -o scala\simulador.jar --assembly --main-class Simulador -f >nul
if errorlevel 1 (
  echo   AVISO: no se pudo empaquetar el simulador.
  echo   No pasa nada: el sistema lo ejecutara con "scala-cli run" (mas lento al inicio).
) else (
  echo   Simulador empaquetado en scala\simulador.jar
)

echo.
echo Listo. Ejecuta scripts\iniciar.bat para arrancar el sistema.
