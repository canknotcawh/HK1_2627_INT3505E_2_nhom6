<#
    Live progress for the scrape, refreshed every few seconds.
    With -AutoFinish it also runs the last three steps (generate V10, apply,
    verify) once every target has been scraped, so you can start it and walk away.

        powershell -ExecutionPolicy Bypass -File .\watch.ps1
        powershell -ExecutionPolicy Bypass -File .\watch.ps1 -AutoFinish
#>
param(
    [int]$Interval = 10,
    [switch]$AutoFinish
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$targets = (Import-Csv 'targets.csv').Count
$secondsPerBook = 6.5

while ($true) {
    $done = if (Test-Path 'subjects.csv') { (Get-Content 'subjects.csv' | Measure-Object -Line).Lines - 1 } else { 0 }
    $eta = [TimeSpan]::FromSeconds([Math]::Max(0, $targets - $done) * $secondsPerBook)
    $pct = if ($targets) { 100.0 * $done / $targets } else { 0 }

    Clear-Host
    '{0:HH:mm:ss}  {1}/{2} sach  ({3:N1}%)  con lai ~{4:hh\:mm}' -f (Get-Date), $done, $targets, $pct, $eta
    if (Test-Path 'scrape.log') { '--- scrape.log ---'; Get-Content 'scrape.log' -Tail 3 -ErrorAction SilentlyContinue }
    if (Test-Path 'finish.log') { '--- finish.log ---'; Get-Content 'finish.log' -Tail 5 -ErrorAction SilentlyContinue }

    if ($AutoFinish -and $done -ge $targets) {
        'Scrape complete - generating V10, applying, verifying...'
        & powershell -ExecutionPolicy Bypass -File (Join-Path $PSScriptRoot 'run.ps1') -SkipScrape
        'Done. Press Ctrl+C to exit.'
        return
    }
    Start-Sleep $Interval
}
