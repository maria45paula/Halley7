@echo off
chcp 65001 >nul
cd /d "%~dp0.."
call scripts\entorno.bat

echo ============================================================
echo  Halley-7 - Inicio del sistema
echo ============================================================

rem 1) MySQL del proyecto (puerto %HALLEY_MYSQL_PORT%)
netstat -an | findstr ":%HALLEY_MYSQL_PORT%" | findstr LISTENING >nul
if errorlevel 1 (
  echo Iniciando MySQL en el puerto %HALLEY_MYSQL_PORT%...
  start "MySQL Halley-7" /min "%HALLEY_MYSQL_BIN%\mysqld" --datadir="%HALLEY_MYSQL_DATOS%\data" --port=%HALLEY_MYSQL_PORT% --bind-address=127.0.0.1 --console
  timeout /t 6 /nobreak >nul
) else (
  echo MySQL ya estaba en marcha.
)

rem 2) Servidor Java en una ventana propia (cerrar esa ventana lo detiene)
echo Iniciando el servidor Java...
start "Halley-7 servidor" cmd /k java -cp "java\build;java\lib\*" halley.Principal %*

rem 3) Abrir el navegador cuando el servidor este listo
timeout /t 10 /nobreak >nul
start "" "http://127.0.0.1:8080"

echo.
echo El sistema quedó abierto en http://127.0.0.1:8080
echo Para detenerlo: cierra la ventana "Halley-7 servidor" con Ctrl+C.
echo Para detener MySQL: ejecuta scripts\mysql_detener.bat
