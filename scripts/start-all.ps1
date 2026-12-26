$ErrorActionPreference = "Continue"

$LowMemory = $false
$NoBrowser = $false
$RebuildJar = $false
$ShowHelp = $false

foreach ($arg in $args) {
    switch ($arg.ToLowerInvariant()) {
        "--low-memory"  { $LowMemory = $true }
        "-lowmemory"    { $LowMemory = $true }
        "--no-browser"  { $NoBrowser = $true }
        "-nobrowser"    { $NoBrowser = $true }
        "--rebuild-jar" { $RebuildJar = $true }
        "-rebuildjar"   { $RebuildJar = $true }
        "-h"            { $ShowHelp = $true }
        "--help"        { $ShowHelp = $true }
        "-help"         { $ShowHelp = $true }
    }
}

if ($ShowHelp) {
    Write-Host "Usage: .\start.bat [--low-memory] [--no-browser] [--rebuild-jar]"
    Write-Host "  --low-memory   Force Whisper 'base' directly (saves ~1.1 GB virtual memory)"
    Write-Host "  --no-browser   Start all services without opening http://localhost:8443"
    Write-Host "  --rebuild-jar  Force Maven repackage before starting Spring Boot"
    exit 0
}

$ProjectRoot = (Resolve-Path (Split-Path -Parent $PSScriptRoot)).Path
$LogDir = Join-Path $ProjectRoot "logs"
$PidFile = Join-Path $LogDir "service_pids.json"
$StopScript = Join-Path $PSScriptRoot "stop-all.ps1"

if (-not (Test-Path $LogDir)) {
    New-Item -ItemType Directory -Path $LogDir -Force | Out-Null
}

function Write-Section([string]$Text) {
    Write-Host ""
    Write-Host "=== $Text ===" -ForegroundColor Cyan
}

function Get-PortListenerPid([int]$Port) {
    try {
        $conns = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction Stop | Select-Object -First 1
        if ($conns) {
            return [int]$conns.OwningProcess
        }
    } catch {
        # Fallback to netstat parsing if Get-NetTCPConnection is restricted
        $lines = netstat -ano -p tcp | Select-String -Pattern ":\s*$Port\s+.*LISTENING\s+(\d+)$"
        foreach ($line in $lines) {
            if ($line.Line -match "127\.0\.0\.1:$Port\s+|0\.0\.0\.0:$Port\s+|\[::\]:$Port\s+|\[::1\]:$Port\s+") {
                if ($line.Line -match "(\d+)\s*$") {
                    return [int]$Matches[1]
                }
            }
        }
    }
    return $null
}

function Get-ProcessInfoSummary([int]$ProcessId) {
    try {
        $p = Get-CimInstance Win32_Process -Filter "ProcessId = $ProcessId" -ErrorAction Stop
        return @{
            Name = $p.Name
            CommandLine = $p.CommandLine
        }
    } catch {
        $gp = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        return @{
            Name = if ($gp) { $gp.ProcessName } else { "unknown" }
            CommandLine = ""
        }
    }
}

function Test-HttpReady([string]$Url, [int]$TimeoutSec = 2) {
    try {
        $resp = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec $TimeoutSec -ErrorAction Stop
        return ($resp.StatusCode -eq 200)
    } catch {
        return $false
    }
}

function Read-TrackedState {
    if (-not (Test-Path $PidFile)) {
        return @{}
    }
    try {
        $raw = Get-Content $PidFile -Raw -ErrorAction Stop
        if ([string]::IsNullOrWhiteSpace($raw)) { return @{} }
        $obj = $raw | ConvertFrom-Json
        $map = @{}
        foreach ($prop in $obj.PSObject.Properties) {
            $map[$prop.Name] = @{
                pid = [int]$prop.Value.pid
                port = [int]$prop.Value.port
                name = [string]$prop.Value.name
                startedAt = [string]$prop.Value.startedAt
                logOut = [string]$prop.Value.logOut
                logErr = [string]$prop.Value.logErr
            }
        }
        return $map
    } catch {
        return @{}
    }
}

function Save-TrackedState([hashtable]$State) {
    $State | ConvertTo-Json -Depth 4 | Set-Content -Path $PidFile -Encoding UTF8
}

function Test-TrackedPidAlive([hashtable]$Entry) {
    if (-not $Entry -or -not $Entry.pid) { return $false }
    $proc = Get-Process -Id $Entry.pid -ErrorAction SilentlyContinue
    return ($null -ne $proc -and -not $proc.HasExited)
}

function Wait-ForService(
    [string]$Label,
    [string]$Url,
    [int]$ProcessId,
    [int]$TimeoutSeconds,
    [string]$LogErrPath,
    [string]$LogOutPath
) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        $proc = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
        if ($null -eq $proc -or $proc.HasExited) {
            Write-Host "[FAIL] $Label process (PID $ProcessId) exited unexpectedly before becoming ready." -ForegroundColor Red
            foreach ($lp in @($LogErrPath, $LogOutPath)) {
                if ($lp -and (Test-Path $lp)) {
                    Write-Host "--- Tail of $lp ---" -ForegroundColor Yellow
                    Get-Content $lp -Tail 25 -ErrorAction SilentlyContinue | Write-Host
                }
            }
            return $false
        }
        if (Test-HttpReady -Url $Url -TimeoutSec 2) {
            return $true
        }
        Start-Sleep -Milliseconds 900
    }
    Write-Host "[FAIL] $Label did not respond HTTP 200 at $Url within $TimeoutSeconds seconds." -ForegroundColor Red
    foreach ($lp in @($LogErrPath, $LogOutPath)) {
        if ($lp -and (Test-Path $lp)) {
            Write-Host "--- Tail of $lp ---" -ForegroundColor Yellow
            Get-Content $lp -Tail 25 -ErrorAction SilentlyContinue | Write-Host
        }
    }
    return $false
}

function Rollback-NewlyStarted([System.Collections.Generic.List[int]]$NewPids, [hashtable]$Tracked) {
    if ($NewPids.Count -eq 0) { return }
    Write-Host "Cleaning up services started during this failed launch..." -ForegroundColor Yellow
    for ($i = $NewPids.Count - 1; $i -ge 0; $i--) {
        $targetPid = $NewPids[$i]
        try {
            & taskkill.exe /PID $targetPid /T /F >$null 2>&1
        } catch {}
    }
    foreach ($k in @($Tracked.Keys)) {
        if ($NewPids -contains $Tracked[$k].pid) {
            $Tracked.Remove($k)
        }
    }
    if ($Tracked.Count -eq 0) {
        Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
    } else {
        Save-TrackedState $Tracked
    }
}

Write-Host "==========================================================" -ForegroundColor White
Write-Host "   Smart Benefit AI - Single-Command Platform Launcher    " -ForegroundColor White
Write-Host "==========================================================" -ForegroundColor White
Write-Host "Project Root: $ProjectRoot"

# -----------------------------------------------------------------
# 1. Toolchain & Dependency Verification
# -----------------------------------------------------------------
Write-Section "1/5 Checking Toolchain, Memory, and MySQL"

$PythonCmd = Get-Command python -ErrorAction SilentlyContinue
if (-not $PythonCmd) {
    Write-Host "[ERROR] Python was not found in PATH." -ForegroundColor Red
    exit 1
}
$PythonExe = $PythonCmd.Source

$JavaExe = "C:\Program Files\Java\jdk-22\bin\java.exe"
if (-not (Test-Path $JavaExe)) {
    $JavaCmd = Get-Command java -ErrorAction SilentlyContinue
    if (-not $JavaCmd) {
        Write-Host "[ERROR] Java (JDK 21+) was not found." -ForegroundColor Red
        exit 1
    }
    $JavaExe = $JavaCmd.Source
}

$MvnCmd = Get-Command mvn.cmd -ErrorAction SilentlyContinue
if (-not $MvnCmd) { $MvnCmd = Get-Command mvn -ErrorAction SilentlyContinue }
if (-not $MvnCmd) {
    Write-Host "[ERROR] Maven (mvn) was not found in PATH." -ForegroundColor Red
    exit 1
}

$NodeCmd = Get-Command node -ErrorAction SilentlyContinue
$NpmCmd = Get-Command npm.cmd -ErrorAction SilentlyContinue
if (-not $NpmCmd) { $NpmCmd = Get-Command npm -ErrorAction SilentlyContinue }
if (-not $NodeCmd -or -not $NpmCmd) {
    Write-Host "[ERROR] Node.js or npm was not found in PATH." -ForegroundColor Red
    exit 1
}

$javaVerLine = (cmd /c "`"$JavaExe`" -version 2>&1" | Select-Object -First 1)
$pyVerLine = (cmd /c "`"$PythonExe`" --version 2>&1" | Select-Object -First 1)
$nodeVerLine = (& $NodeCmd.Source -v 2>$null)
Write-Host ("Toolchain: {0} | {1} | {2} | Node {3}" -f `
    $pyVerLine, `
    ($javaVerLine -replace '"',''), `
    $MvnCmd.Name, `
    $nodeVerLine)

$depScript = @'
import importlib.util, psutil, json
missing = [p for p in ("fastapi","uvicorn","sentence_transformers","faster_whisper","av","mysql.connector","multipart") if not importlib.util.find_spec(p)]
vm = psutil.virtual_memory()
sm = psutil.swap_memory()
print(json.dumps({
    "missing": missing,
    "total_gb": round(vm.total / (1024**3), 2),
    "avail_mb": int(vm.available / (1024**2)),
    "swap_free_mb": int(sm.free / (1024**2)),
    "used_pct": vm.percent
}))
'@
$depJson = $depScript | & $PythonExe -
$depInfo = $depJson | ConvertFrom-Json
if ($depInfo.missing.Count -gt 0) {
    Write-Host "[ERROR] Missing Python dependencies: $($depInfo.missing -join ', '). Run: pip install -r ml-engine/requirements.txt" -ForegroundColor Red
    exit 1
}

$NodeModulesDir = Join-Path $ProjectRoot "frontend\node_modules"
if (-not (Test-Path $NodeModulesDir)) {
    Write-Host "[ERROR] frontend\node_modules not found. Run 'npm --prefix frontend install' once before starting." -ForegroundColor Red
    exit 1
}

$BackendJar = Join-Path $ProjectRoot "backend\target\beneficiary-system-v2-0.0.1-SNAPSHOT.jar"
if ($RebuildJar -or -not (Test-Path $BackendJar)) {
    Write-Host "Building backend JAR (mvn package -DskipTests)..." -ForegroundColor Yellow
    & $MvnCmd.Source -f (Join-Path $ProjectRoot "backend\pom.xml") package -DskipTests
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $BackendJar)) {
        Write-Host "[ERROR] Failed to build backend JAR." -ForegroundColor Red
        exit 1
    }
}

$AvailMb = [int]$depInfo.avail_mb
$SwapFreeMb = [int]$depInfo.swap_free_mb
$PressureLabel = if ($AvailMb -lt 1200) { "HIGH (Low free RAM)" } elseif ($AvailMb -lt 2200) { "MODERATE" } else { "HEALTHY" }
Write-Host ("Memory   : Total={0} GB | Available={1} MB | SwapFree={2} MB | Pressure={3}" -f $depInfo.total_gb, $AvailMb, $SwapFreeMb, $PressureLabel) -ForegroundColor $(if ($AvailMb -lt 1200) { "Yellow" } else { "Green" })

# Parse MySQL credentials from application.properties and check DB connectivity
$AppPropsPath = Join-Path $ProjectRoot "backend\src\main\resources\application.properties"
$AppProps = @{}
if (Test-Path $AppPropsPath) {
    foreach ($line in Get-Content $AppPropsPath) {
        if ($line -match "^\s*([^#=]+?)\s*=\s*(.*)$") {
            $AppProps[$Matches[1].Trim()] = $Matches[2].Trim()
        }
    }
}
$DbUrl = $AppProps["spring.datasource.url"]
$DbHost = "localhost"; $DbPort = 3306; $DbName = "beneficiary_system_v2"
if ($DbUrl -match "jdbc:mysql://([^:/?]+):(\d+)/([^?]+)") {
    $DbHost = $Matches[1]; $DbPort = [int]$Matches[2]; $DbName = $Matches[3]
}
$DbUser = if ($AppProps["spring.datasource.username"]) { $AppProps["spring.datasource.username"] } else { "root" }
$DbPass = if ($AppProps["spring.datasource.password"]) { $AppProps["spring.datasource.password"] } else { "root" }

$env:SB_DB_HOST = $DbHost
$env:SB_DB_PORT = "$DbPort"
$env:SB_DB_USER = $DbUser
$env:SB_DB_PASS = $DbPass
$env:SB_DB_NAME = $DbName

$dbCheckCode = @'
import os, sys, mysql.connector
try:
    conn = mysql.connector.connect(
        host=os.environ["SB_DB_HOST"],
        port=int(os.environ["SB_DB_PORT"]),
        user=os.environ["SB_DB_USER"],
        password=os.environ["SB_DB_PASS"],
        database=os.environ["SB_DB_NAME"],
        connection_timeout=4,
    )
    cur = conn.cursor()
    cur.execute("SELECT COUNT(*) FROM government_schemes")
    cnt = cur.fetchone()[0]
    conn.close()
    print(f"OK:{cnt}")
except Exception as exc:
    print(f"ERR:{exc}", file=sys.stderr)
    sys.exit(1)
'@
$dbCheckOut = $dbCheckCode | & $PythonExe - 2>&1
if ($LASTEXITCODE -ne 0) {
    Write-Host "[ERROR] MySQL ($DbHost`:$DbPort/$DbName) is not accessible: $dbCheckOut" -ForegroundColor Red
    Write-Host "Ensure MySQL service is running and database '$DbName' exists." -ForegroundColor Yellow
    exit 1
}
$SchemeCount = ($dbCheckOut -replace "^OK:", "").Trim()
Write-Host "MySQL    : CONNECTED ($DbHost`:$DbPort/$DbName | schemes=$SchemeCount)" -ForegroundColor Green

# -----------------------------------------------------------------
# 2. Port & Duplicate Instance Protection
# -----------------------------------------------------------------
$Tracked = Read-TrackedState
foreach ($k in @($Tracked.Keys)) {
    if (-not (Test-TrackedPidAlive $Tracked[$k])) {
        $Tracked.Remove($k)
    }
}

$ServicesMeta = @(
    @{ key = "fastapi";  port = 8000; label = "FastAPI ML & Voice"; health = "http://127.0.0.1:8000/api/v1/health" },
    @{ key = "backend";  port = 8080; label = "Spring Boot Backend"; health = "http://127.0.0.1:8080/api/schemes" },
    @{ key = "frontend"; port = 8443; label = "React Frontend";     health = "http://127.0.0.1:8443/" }
)

$ReuseServices = @{}
foreach ($svc in $ServicesMeta) {
    $listeningPid = Get-PortListenerPid $svc.port
    $trackedEntry = $Tracked[$svc.key]
    if ($null -ne $listeningPid) {
        $isTrackedOwner = ($null -ne $trackedEntry) -and (
            ($trackedEntry.pid -eq $listeningPid) -or (Test-HttpReady -Url $svc.health -TimeoutSec 2)
        )
        # Strict check: only reuse when our tracked PID for this service is alive AND endpoint matches
        if ($null -ne $trackedEntry -and (Test-TrackedPidAlive $trackedEntry) -and (Test-HttpReady -Url $svc.health -TimeoutSec 2)) {
            $ReuseServices[$svc.key] = $true
            Write-Host "[SKIP] $($svc.label) already running on port $($svc.port) (tracked PID $($trackedEntry.pid))." -ForegroundColor Yellow
        } else {
            $info = Get-ProcessInfoSummary $listeningPid
            Write-Host "[ERROR] Port $($svc.port) is already occupied by an unrelated process: '$($info.Name)' (PID $listeningPid)." -ForegroundColor Red
            Write-Host "Command: $($info.CommandLine)" -ForegroundColor DarkGray
            Write-Host "Smart Benefit AI will NOT terminate unrelated processes. Free port $($svc.port) and run .\start.bat again." -ForegroundColor Yellow
            exit 1
        }
    } else {
        $ReuseServices[$svc.key] = $false
    }
}

$NewlyStartedPids = New-Object 'System.Collections.Generic.List[int]'

# Configure Speech Model Size (supports --low-memory or env override)
$WhisperModel = if ($LowMemory) { "base" } elseif ($env:SPEECH_MODEL_SIZE) { $env:SPEECH_MODEL_SIZE } else { "small" }
$WhisperFallback = if ($env:SPEECH_FALLBACK_MODEL_SIZE) { $env:SPEECH_FALLBACK_MODEL_SIZE } else { "base" }

# -----------------------------------------------------------------
# 3. Start FastAPI (:8000)
# -----------------------------------------------------------------
Write-Section "2/5 FastAPI Semantic & Speech Service (:8000)"
if (-not $ReuseServices["fastapi"]) {
    $env:OMP_NUM_THREADS = "1"
    $env:MKL_NUM_THREADS = "1"
    $env:USE_TF = "0"
    $env:TRANSFORMERS_NO_TF = "1"
    $env:SPEECH_MODEL_SIZE = $WhisperModel
    $env:SPEECH_FALLBACK_MODEL_SIZE = $WhisperFallback
    $env:SPEECH_COMPUTE_TYPE = "int8"
    $env:SPEECH_CPU_THREADS = "2"
    $env:SPEECH_BEAM_SIZE = if ($env:SPEECH_BEAM_SIZE) { $env:SPEECH_BEAM_SIZE } else { "3" }
    $env:SPEECH_ENABLE_HOTWORDS = if ($env:SPEECH_ENABLE_HOTWORDS) { $env:SPEECH_ENABLE_HOTWORDS } else { "false" }
    $env:SPEECH_AUDIO_PREPROCESS = if ($env:SPEECH_AUDIO_PREPROCESS) { $env:SPEECH_AUDIO_PREPROCESS } else { "true" }

    $fastOut = Join-Path $LogDir "fastapi.log"
    $fastErr = Join-Path $LogDir "fastapi.err.log"
    Write-Host "Starting FastAPI (Whisper=$WhisperModel, fallback=$WhisperFallback, int8, cpu_threads=2)..."
    $fastProc = Start-Process -FilePath $PythonExe `
        -ArgumentList @("-m", "uvicorn", "service.app:app", "--app-dir", "ml-engine", "--host", "127.0.0.1", "--port", "8000") `
        -WorkingDirectory $ProjectRoot `
        -WindowStyle Hidden `
        -RedirectStandardOutput $fastOut `
        -RedirectStandardError $fastErr `
        -PassThru

    $NewlyStartedPids.Add($fastProc.Id) | Out-Null
    $Tracked["fastapi"] = @{
        pid = $fastProc.Id
        port = 8000
        name = "python"
        startedAt = (Get-Date).ToString("o")
        logOut = $fastOut
        logErr = $fastErr
    }
    Save-TrackedState $Tracked

    if (-not (Wait-ForService -Label "FastAPI" -Url "http://127.0.0.1:8000/api/v1/health" -ProcessId $fastProc.Id -TimeoutSeconds 60 -LogErrPath $fastErr -LogOutPath $fastOut)) {
        Rollback-NewlyStarted $NewlyStartedPids $Tracked
        exit 1
    }
}

$HealthJson = Invoke-RestMethod -Uri "http://127.0.0.1:8000/api/v1/health" -TimeoutSec 5
$SemanticStatus = if ($HealthJson.offlineLoaded) { "UP ($($HealthJson.modelName), $($HealthJson.embeddingCount) embeddings)" } else { "NOT LOADED" }
$WhisperLoadedNote = if ($HealthJson.speechLoaded) { "loaded: $($HealthJson.speechModelName)" } else { "lazy-ready: $($HealthJson.speechModelName) (fallback: $WhisperFallback)" }
Write-Host "FastAPI  : READY (PID $($Tracked['fastapi'].pid) | Semantic=$SemanticStatus | Whisper=$WhisperLoadedNote)" -ForegroundColor Green

# -----------------------------------------------------------------
# 4. Start Spring Boot (:8080)
# -----------------------------------------------------------------
Write-Section "3/5 Spring Boot Backend (:8080)"
if (-not $ReuseServices["backend"]) {
    if ($null -eq $env:GEMINI_API_KEY) {
        $env:GEMINI_API_KEY = ""
    }
    $JvmOpts = if ($env:SB_JVM_OPTS) { $env:SB_JVM_OPTS -split "\s+" } else { @("-Xms128m", "-Xmx512m") }
    $BackendJarRel = "target\beneficiary-system-v2-0.0.1-SNAPSHOT.jar"
    $JavaArgs = @() + $JvmOpts + @(
        "-jar", $BackendJarRel,
        "--app.ml.enabled=true",
        "--app.voice.enabled=true"
    )
    $javaOut = Join-Path $LogDir "backend.log"
    $javaErr = Join-Path $LogDir "backend.err.log"
    Write-Host "Starting Spring Boot (JVM=$($JvmOpts -join ' '), app.ml.enabled=true, app.voice.enabled=true)..."
    $javaProc = Start-Process -FilePath $JavaExe `
        -ArgumentList $JavaArgs `
        -WorkingDirectory (Join-Path $ProjectRoot "backend") `
        -WindowStyle Hidden `
        -RedirectStandardOutput $javaOut `
        -RedirectStandardError $javaErr `
        -PassThru

    $NewlyStartedPids.Add($javaProc.Id) | Out-Null
    $Tracked["backend"] = @{
        pid = $javaProc.Id
        port = 8080
        name = "java"
        startedAt = (Get-Date).ToString("o")
        logOut = $javaOut
        logErr = $javaErr
    }
    Save-TrackedState $Tracked

    if (-not (Wait-ForService -Label "Spring Boot" -Url "http://127.0.0.1:8080/api/schemes" -ProcessId $javaProc.Id -TimeoutSeconds 90 -LogErrPath $javaErr -LogOutPath $javaOut)) {
        Rollback-NewlyStarted $NewlyStartedPids $Tracked
        exit 1
    }
}
Write-Host "Backend  : READY (PID $($Tracked['backend'].pid) | http://localhost:8080 | AIBERA + Hybrid ML + Voice enabled)" -ForegroundColor Green

# -----------------------------------------------------------------
# 5. Start React Frontend (:8443)
# -----------------------------------------------------------------
Write-Section "4/5 React + Vite Frontend (:8443)"
if (-not $ReuseServices["frontend"]) {
    $frontOut = Join-Path $LogDir "frontend.log"
    $frontErr = Join-Path $LogDir "frontend.err.log"
    Write-Host "Starting React dev server (npm --prefix frontend run dev on port 8443)..."
    $frontProc = Start-Process -FilePath "cmd.exe" `
        -ArgumentList @("/c", "npm", "--prefix", "frontend", "run", "dev") `
        -WorkingDirectory $ProjectRoot `
        -WindowStyle Hidden `
        -RedirectStandardOutput $frontOut `
        -RedirectStandardError $frontErr `
        -PassThru

    $NewlyStartedPids.Add($frontProc.Id) | Out-Null
    $Tracked["frontend"] = @{
        pid = $frontProc.Id
        port = 8443
        name = "cmd"
        startedAt = (Get-Date).ToString("o")
        logOut = $frontOut
        logErr = $frontErr
    }
    Save-TrackedState $Tracked

    if (-not (Wait-ForService -Label "React Frontend" -Url "http://127.0.0.1:8443/" -ProcessId $frontProc.Id -TimeoutSeconds 45 -LogErrPath $frontErr -LogOutPath $frontOut)) {
        Rollback-NewlyStarted $NewlyStartedPids $Tracked
        exit 1
    }
}
Write-Host "Frontend : READY (PID $($Tracked['frontend'].pid) | http://localhost:8443)" -ForegroundColor Green

# -----------------------------------------------------------------
# 6. Final Startup Dashboard
# -----------------------------------------------------------------
$FinalAvailMb = [int]((& $PythonExe -c "import psutil; print(int(psutil.virtual_memory().available/(1024**2)))") | Out-String).Trim()
Write-Section "5/5 Smart Benefit AI Ready"
Write-Host ("  MySQL DB           : UP ({0}:{1}/{2}, {3} schemes)" -f $DbHost, $DbPort, $DbName, $SchemeCount) -ForegroundColor Green
Write-Host ("  FastAPI (:8000)    : UP (PID {0})" -f $Tracked["fastapi"].pid) -ForegroundColor Green
Write-Host ("  Semantic Retrieval : {0}" -f $SemanticStatus) -ForegroundColor Green
Write-Host ("  Whisper Speech     : configured={0} | {1}" -f $WhisperModel, $WhisperLoadedNote) -ForegroundColor Green
Write-Host ("  Spring Boot (:8080): UP (PID {0}, -Xmx512m, ML+Voice=true)" -f $Tracked["backend"].pid) -ForegroundColor Green
Write-Host ("  React UI (:8443)   : UP (PID {0}, proxy -> :8080)" -f $Tracked["frontend"].pid) -ForegroundColor Green
Write-Host ("  Available RAM      : {0} MB (Total {1} GB)" -f $FinalAvailMb, $depInfo.total_gb) -ForegroundColor $(if ($FinalAvailMb -lt 700) { "Yellow" } else { "Green" })
Write-Host ("  Application URL    : http://localhost:8443") -ForegroundColor Cyan
Write-Host ("  Logs Directory     : {0}" -f $LogDir)
Write-Host ("  Stop Command       : .\stop.bat")
Write-Host ""

if (-not $NoBrowser) {
    Start-Process "http://localhost:8443" | Out-Null
}
exit 0
