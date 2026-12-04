#Requires -Version 7.4
param(
    [Parameter(Mandatory)]
    [ValidateSet('main-web', 'admin-web')]
    [string]$App,
    [ValidateRange(1, 65535)]
    [int]$BackendPort = 8080,
    [ValidateRange(1, 65535)]
    [int]$MainPort = 5173,
    [ValidateRange(1, 65535)]
    [int]$AdminPort = 5175,
    [switch]$NoBrowser
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$backend = Join-Path $repo 'backend/src/lms'
$frontend = Join-Path $repo "frontend/$App"
$logs = Join-Path $repo '.cache/lms-dev'
$frontendPort = if ($App -eq 'main-web') { $MainPort } else { $AdminPort }
$frontendUrl = "http://localhost:$frontendPort"
$backendUrl = "http://127.0.0.1:$BackendPort"
$openUrl = if ($App -eq 'admin-web') { "$frontendUrl/admin" } else { "$frontendUrl/" }
$frontendProbe = $openUrl.Replace('http://localhost:', 'http://127.0.0.1:')
$portSettings = "$BackendPort/$MainPort/$AdminPort"

function Read-DotEnv([string]$Path) {
    $settings = @{}
    if (Test-Path -LiteralPath $Path -PathType Leaf) {
        foreach ($line in Get-Content -LiteralPath $Path) {
            if ($line -match '^\s*(?:export\s+)?([A-Za-z_][A-Za-z_0-9]*)\s*=\s*(.*)$') {
                $name = $Matches[1]
                $value = $Matches[2].Trim()
                if ($value -match '^"([^"]*)"\s*(?:#.*)?$' -or $value -match "^'([^']*)'\s*(?:#.*)?$") {
                    $value = $Matches[1]
                } else {
                    $value = ($value -replace '\s+#.*$', '').TrimEnd()
                }
                $settings[$name] = $value
            }
        }
    }
    return $settings
}

function Test-LocalPort([int]$Port) {
    $socket = [Net.Sockets.TcpClient]::new()
    try {
        return $socket.ConnectAsync('127.0.0.1', $Port).Wait(500) -and $socket.Connected
    } catch {
        return $false
    } finally {
        $socket.Dispose()
    }
}

function Get-DevProcess([string]$Name, [int]$Port, [switch]$IgnorePort) {
    $stateFile = Join-Path $logs "$Name-$Port.json"
    if (Test-Path -LiteralPath $stateFile) {
        $state = Get-Content -LiteralPath $stateFile -Raw | ConvertFrom-Json
        $process = Get-Process -Id $state.ProcessId -ErrorAction SilentlyContinue
        if ($process -and $process.StartTime.ToUniversalTime().Ticks -eq $state.StartTicks) {
            if ($state.Ports -ne $portSettings) {
                throw "$Name on port $Port was started with different port settings. Pass the same ports to both launchers."
            }
            return $process
        }
    }
    if (-not $IgnorePort -and (Test-LocalPort $Port)) {
        throw "Port $Port is already in use by another process. Stop it or choose a different port."
    }
}

function Start-DevProcess([string]$Name, [int]$Port, [string]$Directory, [string]$Command, [hashtable]$Environment) {
    $logBase = Join-Path $logs "$Name-$Port"
    $process = Start-Process -FilePath $env:ComSpec -ArgumentList "/d /c $Command" -WorkingDirectory $Directory `
        -Environment $Environment -WindowStyle Hidden -RedirectStandardOutput "$logBase.out.log" `
        -RedirectStandardError "$logBase.err.log" -PassThru
    @{ ProcessId = $process.Id; StartTicks = $process.StartTime.ToUniversalTime().Ticks; Ports = $portSettings } |
        ConvertTo-Json -Compress | Set-Content -LiteralPath "$logBase.json"
    return $process
}

function Wait-DevHttp([string]$Name, [int]$Port, [string]$Url, [Diagnostics.Process]$Process, [int]$Timeout) {
    $timer = [Diagnostics.Stopwatch]::StartNew()
    do {
        $Process.Refresh()
        if ($Process.HasExited) { break }
        try {
            $response = Invoke-WebRequest -Uri $Url -NoProxy -TimeoutSec 2
            if ($response.StatusCode -eq 200) { return }
        } catch {
            Start-Sleep -Milliseconds 500
        }
    } while ($timer.Elapsed.TotalSeconds -lt $Timeout)
    throw "$Name did not become ready at $Url. See $logs/$Name-$Port.out.log and $logs/$Name-$Port.err.log."
}

if (@($BackendPort, $MainPort, $AdminPort | Sort-Object -Unique).Count -ne 3) {
    throw 'Backend, main-web and admin-web need different ports.'
}
Get-Command wsl.exe, npm.cmd -ErrorAction Stop | Out-Null
if (-not $env:JAVA_HOME) {
    Get-Command java.exe -ErrorAction Stop | Out-Null
}
New-Item -ItemType Directory -Path $logs -Force | Out-Null

try {
    $lock = [IO.File]::Open((Join-Path $logs 'startup.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
} catch [IO.IOException] {
    throw 'Another LMS launcher is starting the stack. Run this command again after it finishes.'
}
try {
    $api = Get-DevProcess 'backend' $BackendPort
    $web = Get-DevProcess $App $frontendPort

    Write-Host '[1/3] Starting PostgreSQL in WSL'
    if (-not (Get-DevProcess 'wsl' $BackendPort -IgnorePort)) {
        # WSL can stop an idle distro even while its Docker service is running.
        $null = Start-DevProcess 'wsl' $BackendPort $repo 'wsl.exe --exec sleep infinity' @{}
    }
    & wsl.exe --cd $backend --exec docker compose up -d --wait --wait-timeout 120 postgres
    if ($LASTEXITCODE -ne 0) {
        throw 'WSL Docker Compose could not start PostgreSQL.'
    }
    $dbBinding = & wsl.exe --cd $backend --exec docker compose port postgres 5432
    if ($LASTEXITCODE -ne 0 -or "$dbBinding" -notmatch ':(\d+)\s*$') {
        throw 'Could not find the PostgreSQL port published by WSL Docker.'
    }
    $dbPort = [int]$Matches[1]

    Write-Host "[2/3] Waiting for the backend at $backendUrl"
    if (-not $api) {
        $settings = Read-DotEnv (Join-Path $backend '.env')
        if (-not $settings['SPRING_PROFILES_ACTIVE']) {
            $settings['SPRING_PROFILES_ACTIVE'] = $env:SPRING_PROFILES_ACTIVE ?? 'dev'
        }
        $configuredOrigins = $settings['APP_CORS_ALLOWED_ORIGINS'] ?? $env:APP_CORS_ALLOWED_ORIGINS
        $localOrigins = @("http://localhost:$MainPort", "http://localhost:$AdminPort",
            "http://127.0.0.1:$MainPort", "http://127.0.0.1:$AdminPort")
        $settings['APP_CORS_ALLOWED_ORIGINS'] = (
            ($configuredOrigins -split ',') + $localOrigins | Where-Object { $_ } | Select-Object -Unique
        ) -join ','
        $settings['DB_HOST'] = '127.0.0.1'
        $settings['DB_PORT'] = [string]$dbPort
        $settings['SERVER_PORT'] = [string]$BackendPort
        $settings['SERVER_ADDRESS'] = '127.0.0.1'
        $settings['MAIN_WEB_URL'] = "http://localhost:$MainPort"
        $api = Start-DevProcess 'backend' $BackendPort $backend 'mvnw.cmd spring-boot:run' $settings
    }
    Wait-DevHttp 'backend' $BackendPort "$backendUrl/api/v1/public/books?size=1" $api 180

    Write-Host "[3/3] Starting $App at $frontendUrl"
    if (-not $web) {
        if (-not (Test-Path -LiteralPath (Join-Path $frontend 'node_modules/.bin/vite.cmd'))) {
            Push-Location -LiteralPath $frontend
            try {
                & npm.cmd ci
                if ($LASTEXITCODE -ne 0) { throw "npm ci failed in $App." }
            } finally {
                Pop-Location
            }
        }
        $viteEnv = @{
            VITE_API_BASE_URL = $backendUrl
            VITE_MAIN_WEB_URL = "http://localhost:$MainPort"
            VITE_ADMIN_WEB_URL = "http://localhost:$AdminPort"
        }
        $web = Start-DevProcess $App $frontendPort $frontend "npm.cmd run dev -- --host 127.0.0.1 --port $frontendPort --strictPort" $viteEnv
    }
    Wait-DevHttp $App $frontendPort $frontendProbe $web 60
    Write-Host "$App is ready at $openUrl"
    Write-Host "Logs: $logs"
    if (-not $NoBrowser) { Start-Process $openUrl }
} finally {
    $lock.Dispose()
}
