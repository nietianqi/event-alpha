@echo off
setlocal enabledelayedexpansion
cd /d %~dp0

if not exist out mkdir out
set SOURCES_FILE=%TEMP%\event-alpha-sources.txt
if exist "%SOURCES_FILE%" del "%SOURCES_FILE%"
for /r src %%f in (*.java) do echo %%f>>"%SOURCES_FILE%"

javac -encoding UTF-8 -d out @"%SOURCES_FILE%"
if errorlevel 1 exit /b %errorlevel%

java --add-opens=java.base/sun.nio.ch=ALL-UNNAMED -cp out com.eventalpha.Application %*
