@echo off
setlocal

set "EDGE=%ProgramFiles(x86)%\Microsoft\Edge\Application\msedge.exe"
if not exist "%EDGE%" set "EDGE=%ProgramFiles%\Microsoft\Edge\Application\msedge.exe"

if not exist "%EDGE%" (
    echo Microsoft Edge was not found. Install Microsoft Edge and try again.
    pause
    exit /b 1
)

start "" "%EDGE%" --app="https://omarprogarmmer.github.io/HDEES/"
