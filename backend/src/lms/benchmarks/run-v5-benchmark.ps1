#Requires -Version 7.4
param(
    [string]$DatabaseHost = '127.0.0.1',
    [int]$DatabasePort = 5433,
    [string]$OutputDirectory = '',
    [ValidateSet('all', 'phone', 'screenshot', 'low_evidence')]
    [string]$Kind = 'all'
)

$ErrorActionPreference = 'Stop'
$module = Split-Path -Parent $PSScriptRoot
$repo = (Resolve-Path (Join-Path $module '../../..')).Path
$settings = @{}
foreach ($line in Get-Content -LiteralPath (Join-Path $module '.env')) {
    if ($line -match '^\s*(?:export\s+)?([A-Za-z_]\w*)\s*=\s*(.*)$') {
        $name = $Matches[1]
        $value = $Matches[2].Trim()
        if ($value -match '^"([^"]*)"\s*(?:#.*)?$' -or $value -match "^'([^']*)'\s*(?:#.*)?$") {
            $value = $Matches[1]
        } else {
            $value = $value -replace '\s+#.*$', ''
        }
        $settings[$name] = $value
    }
}
if ($settings.DB_NAME -ne 'lms_web_dev') {
    throw 'This benchmark expects the local lms_web_dev database.'
}
$variables = @{
    V5_BENCHMARK_CORPUS = Join-Path $repo 'images-testcase'
    V5_BENCHMARK_KIND = $Kind
    V5_BENCHMARK_MANIFEST = Join-Path $PSScriptRoot 'v5-benchmark.csv'
    V5_BENCHMARK_OUTPUT = if ($OutputDirectory) { $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputDirectory) } else {
        Join-Path $repo '.cache/lms-dev/v5-capture-benchmark'
    }
    V5_BENCHMARK_JDBC = "jdbc:postgresql://${DatabaseHost}:${DatabasePort}/$($settings.DB_NAME)"
    V5_BENCHMARK_DB_USER = $settings.DB_USER ?? 'lms'
    V5_BENCHMARK_DB_PASSWORD = $settings.DB_PASSWORD ?? 'lms'
}
$settings.Keys | Where-Object {
    $_ -match '^(PAGE_MATCHING_TOKEN|APP_PAGE_MATCHING_URL|APP_BOOK_PREVIEW_STORAGE_DIRECTORY)$' -or
    $_ -match '^APP_BOOK_PREVIEW_(SPREAD_SPECTRUM_|TRACE_)'
} | ForEach-Object { $variables[$_] = $settings[$_] }

$previous = @{}
Push-Location -LiteralPath $module
try {
    foreach ($name in $variables.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name)
        [Environment]::SetEnvironmentVariable($name, $variables[$name])
    }
    .\mvnw.cmd test '-Dtest=V5CaptureBenchmarkTest'
    $benchmarkExit = $LASTEXITCODE
} finally {
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name])
    }
    Pop-Location
}
exit $benchmarkExit
