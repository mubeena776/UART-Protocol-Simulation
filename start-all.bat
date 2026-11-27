@echo off
cd /d "%~dp0"
start "UART API" cmd /k start-api.bat
start "UART Frontend" cmd /k start-frontend.bat
timeout /t 8 >nul
start http://127.0.0.1:5173
