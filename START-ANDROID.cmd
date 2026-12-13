@echo off
setlocal
cd /d "%~dp0"
set "BOTROOM_IP="
if "%~1"=="" goto ask
set "BOTROOM_IP=%~1"
goto run
:ask
echo Use your Wi-Fi adapter IPv4 address from ipconfig.
set /p "BOTROOM_IP=Windows Wi-Fi IPv4: "
:run
if not defined BOTROOM_IP exit /b 1
py -3 mobile.py "%BOTROOM_IP%"
