<#
    Windows runner for the taxonomy normalization pipeline.
    Scrape -> generate V10 -> apply to lms-postgres-1 -> verify.

        powershell -ExecutionPolicy Bypass -File .\run.ps1              # full run
        powershell -ExecutionPolicy Bypass -File .\run.ps1 -Limit 20    # try 20 books
        powershell -ExecutionPolicy Bypass -File .\run.ps1 -Background   # scrape only, detached
        powershell -ExecutionPolicy Bypass -File .\run.ps1 -SkipScrape   # generate + apply + verify

    Needs Python 3.8+ on PATH (winget install Python.Python.3.12) and, for the
    last two steps, Docker Desktop with the lms-postgres-1 container running.
#>
param(
    [int]$Limit = 0,
    [switch]$Background,
    [switch]$SkipScrape,
    [switch]$SkipDb
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$python = Get-Command python -ErrorAction SilentlyContinue
$pyArgs = @()
if (-not $python) {
    $python = Get-Command py -ErrorAction SilentlyContinue
    $pyArgs = @('-3')
}
if (-not $python) {
    throw 'Python 3 not found on PATH. Install with: winget install Python.Python.3.12'
}

if (-not $SkipScrape) {
    $scrapeArgs = @($pyArgs) + @('-u', 'scrape_subjects.py')
    if ($Limit -gt 0) { $scrapeArgs += @('--limit', $Limit) }

    if ($Background) {
        $log = Join-Path $PSScriptRoot 'scrape.log'
        $proc = Start-Process -FilePath $python.Source -ArgumentList $scrapeArgs `
            -RedirectStandardOutput $log -RedirectStandardError "$log.err" `
            -WindowStyle Hidden -PassThru
        Write-Host "Scraping in background, PID $($proc.Id). Follow with:"
        Write-Host "    Get-Content -Wait .\scrape.log"
        Write-Host "Then finish with: .\run.ps1 -SkipScrape"
        return
    }
    & $python.Source @scrapeArgs
    if ($LASTEXITCODE -ne 0) { throw "scraper exited with $LASTEXITCODE (checkpoint kept, re-run to resume)" }
}

$migration = (Resolve-Path (Join-Path $PSScriptRoot '..\..\backend\src\lms\src\main\resources\db\migration')).Path +
             '\V10__normalize_book_taxonomy.sql'
& $python.Source @pyArgs 'generate.py'
if ($LASTEXITCODE -ne 0) { throw 'generate.py failed' }
if ($SkipDb) { Write-Host "Wrote $migration. Skipping database apply."; return }

$status = (docker ps --filter name=lms-postgres-1 --format '{{.Status}}') 2>$null
if (-not $status) { throw 'Container lms-postgres-1 is not running. Start it with: docker start lms-postgres-1' }

function Invoke-Psql($file) {
    cmd /c ('docker exec -i lms-postgres-1 psql -U lms -d lms -X -q -v ON_ERROR_STOP=1 -f - < "' + $file + '"')
    if ($LASTEXITCODE -ne 0) { throw "psql failed on $file" }
}

Invoke-Psql $migration
Write-Host 'V10 applied.'
Invoke-Psql (Join-Path $PSScriptRoot 'verify.sql')
Write-Host 'verify passed.'
