$ErrorActionPreference = "Continue"

$ProjectRoot = (Resolve-Path (Split-Path -Parent $PSScriptRoot)).Path
$LogDir = Join-Path $ProjectRoot "logs"
$PidFile = Join-Path $LogDir "service_pids.json"

Write-Host "==========================================================" -ForegroundColor White
Write-Host "   Smart Benefit AI - Safe Service Shutdown               " -ForegroundColor White
Write-Host "==========================================================" -ForegroundColor White

if (-not (Test-Path $PidFile)) {
    Write-Host "No tracked Smart Benefit AI process file found ($PidFile)." -ForegroundColor Yellow
    Write-Host "Nothing to stop (MySQL and unrelated processes are left untouched)."
    exit 0
}

try {
    $StateObj = Get-Content $PidFile -Raw | ConvertFrom-Json
} catch {
    Write-Host "[ERROR] Could not read $PidFile cleanly. Remove stale file manually after verifying processes." -ForegroundColor Red
    exit 1
}

function Stop-TrackedService([string]$Key, $Entry) {
    if ($null -eq $Entry -or -not $Entry.pid) {
        return
    }
    $targetPid = [int]$Entry.pid
    $expectedName = [string]$Entry.name
    $proc = Get-Process -Id $targetPid -ErrorAction SilentlyContinue
    if ($null -eq $proc -or $proc.HasExited) {
        Write-Host "[$Key] PID $targetPid already stopped." -ForegroundColor DarkGray
        return
    }

    # Verify process identity (never kill unrelated PID reuse or MySQL)
    $actualName = $proc.ProcessName.ToLowerInvariant()
    if ($actualName -like "*mysql*") {
        Write-Host "[$Key] Skipping PID $targetPid ($actualName) — MySQL is never stopped." -ForegroundColor Yellow
        return
    }
    if ($expectedName -and -not ($actualName -like "*$($expectedName.ToLowerInvariant())*" -or $actualName -eq "node")) {
        Write-Host "[$Key] Skipping PID $targetPid ($actualName) — does not match expected '$expectedName' (possible PID reuse)." -ForegroundColor Yellow
        return
    }

    Write-Host "Stopping $Key (PID $targetPid, port $($Entry.port))..." -ForegroundColor Cyan
    # Graceful tree termination first, then forced tree termination if still alive
    & taskkill.exe /PID $targetPid /T >$null 2>&1
    Start-Sleep -Milliseconds 700
    $stillAlive = Get-Process -Id $targetPid -ErrorAction SilentlyContinue
    if ($null -ne $stillAlive -and -not $stillAlive.HasExited) {
        & taskkill.exe /PID $targetPid /T /F >$null 2>&1
        Start-Sleep -Milliseconds 400
    }
    $after = Get-Process -Id $targetPid -ErrorAction SilentlyContinue
    if ($null -eq $after -or $after.HasExited) {
        Write-Host "[$Key] Stopped cleanly." -ForegroundColor Green
    } else {
        Write-Host "[$Key] Warning: PID $targetPid may still be exiting." -ForegroundColor Yellow
    }
}

# Stop in reverse dependency order: Frontend -> Backend -> FastAPI
foreach ($svcKey in @("frontend", "backend", "fastapi")) {
    if ($StateObj.PSObject.Properties.Name -contains $svcKey) {
        Stop-TrackedService -Key $svcKey -Entry $StateObj.$svcKey
    }
}

Remove-Item $PidFile -Force -ErrorAction SilentlyContinue
Write-Host ""
Write-Host "Smart Benefit AI services stopped cleanly. MySQL and unrelated processes remain untouched." -ForegroundColor Green
exit 0
