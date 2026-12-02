@echo off
chcp 65001 >nul
rem Detiene la instancia de MySQL del proyecto Halley-7.
cd /d "%~dp0.."
call scripts\entorno.bat
echo Deteniendo MySQL del proyecto (puerto %HALLEY_MYSQL_PORT%)...
"%HALLEY_MYSQL_BIN%\mysqladmin" -h 127.0.0.1 -P %HALLEY_MYSQL_PORT% -u root shutdown
echo Listo.
