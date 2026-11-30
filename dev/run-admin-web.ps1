#Requires -Version 7.4
param(
    [int]$BackendPort = 8080,
    [int]$MainPort = 5173,
    [int]$AdminPort = 5175,
    [switch]$NoBrowser
)

& "$PSScriptRoot/dev/start-web.ps1" -App admin-web @PSBoundParameters
