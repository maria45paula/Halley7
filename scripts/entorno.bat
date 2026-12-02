@echo off
rem Rutas de las herramientas del proyecto Halley-7.
rem Si MySQL esta instalado en otra carpeta, cambia la primera linea.
set "HALLEY_MYSQL_BIN=C:\Program Files\MySQL\MySQL Server 26.7\bin"
if not exist "%HALLEY_MYSQL_BIN%\mysqld.exe" set "HALLEY_MYSQL_BIN=C:\Program Files\MySQL\MySQL Server 8.0\bin"

rem La base de datos vive dentro del proyecto (carpeta mysql-datos).
set "HALLEY_MYSQL_DATOS=%~dp0..\mysql-datos"
set "HALLEY_MYSQL_PORT=33306"

rem Herramientas que no siempre estan en el PATH.
set "PATH=%PATH%;C:\Program Files\swipl\bin;C:\ghcup\bin;%LOCALAPPDATA%\Coursier\data\bin"
