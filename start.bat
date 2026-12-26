@echo off
setlocal
set "SCRIPT_DIR=%~dp0scripts"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%SCRIPT_DIR%\start-all.ps1" %*
exit /b %ERRORLEVEL%
