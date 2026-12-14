@echo off
title Beneficiary System v2 - Launcher
echo ===================================================
echo   Starting Beneficiary System v2 (Backend + UI)
echo ===================================================
echo.

set "JAVA_EXE=C:\Program Files\Java\jdk-22\bin\java.exe"
if not exist "%JAVA_EXE%" set "JAVA_EXE=java"

echo [1/2] Starting Spring Boot Backend (Port 8080)...
start "Beneficiary Backend (Port 8080)" /D "%~dp0backend" cmd /k ""%JAVA_EXE%" -jar target\beneficiary-system-v2-0.0.1-SNAPSHOT.jar"

echo [2/2] Starting React + Vite Frontend (Port 8443)...
start "Beneficiary Frontend (Port 8443)" /D "%~dp0frontend" cmd /k "npm run dev"

echo.
echo Waiting for Backend (Port 8080) to finish starting up...
:WAIT_BACKEND
powershell -NoProfile -Command "try { $r = Invoke-WebRequest -Uri 'http://localhost:8080/api/schemes' -Method Head -UseBasicParsing -TimeoutSec 2; if ($r.StatusCode -eq 200) { exit 0 } else { exit 1 } } catch { exit 1 }" >nul 2>&1
if errorlevel 1 (
    timeout /t 2 /nobreak >nul
    echo   ...still initializing Spring Boot...
    goto WAIT_BACKEND
)

echo.
echo Backend is READY! Opening application in browser...
start http://localhost:8443

echo.
echo ===================================================
echo   Frontend:   http://localhost:8443
echo   Backend:    http://localhost:8080
echo   Swagger UI: http://localhost:8080/swagger-ui/index.html
echo ===================================================
echo.
