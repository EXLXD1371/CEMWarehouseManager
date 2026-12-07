$ErrorActionPreference = 'Stop'
$ProjectRoot = Split-Path $PSScriptRoot -Parent
$LocalConfig = Join-Path $ProjectRoot '.local/config.psd1'
if (Test-Path -LiteralPath $LocalConfig) {
    $WarehouseConfig = Import-PowerShellDataFile -LiteralPath $LocalConfig
    $AllowedKeys = @('JAVA_HOME', 'DB_URL', 'DB_USER', 'DB_PASSWORD', 'BOOTSTRAP_PASSWORD', 'BACKEND_PORT', 'FRONTEND_PORT', 'DEPLOY_PORT', 'TEST_DB_URL', 'TEST_DB_USER', 'TEST_DB_PASSWORD')
    foreach ($ConfigKey in $AllowedKeys) {
        if ($WarehouseConfig.ContainsKey($ConfigKey)) {
            [Environment]::SetEnvironmentVariable($ConfigKey, [string]$WarehouseConfig[$ConfigKey], 'Process')
        }
    }
}
if (-not $env:JAVA_HOME -or -not (Test-Path -LiteralPath "$env:JAVA_HOME/bin/javac.exe")) {
    $JavaCandidate = Get-ChildItem 'D:/Programming/IDE' -Directory -Filter 'IntelliJ IDEA*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'jbr/bin/javac.exe') } | Select-Object -First 1
    if ($JavaCandidate) { $env:JAVA_HOME = Join-Path $JavaCandidate.FullName 'jbr' }
}
if (-not $env:BACKEND_PORT) { $env:BACKEND_PORT = '9131' }
if (-not $env:FRONTEND_PORT) { $env:FRONTEND_PORT = '9132' }
if (-not $env:DEPLOY_PORT) { $env:DEPLOY_PORT = '9132' }
$env:UPLOAD_DIR = Join-Path $ProjectRoot '.local/uploads'
function Assert-Exit([string]$Step) { if ($LASTEXITCODE -ne 0) { throw "$Step failed (exit $LASTEXITCODE)." } }
function Assert-DatabaseConfig {
    if (-not $env:DB_URL -or -not $env:DB_USER -or -not $env:DB_PASSWORD) {
        throw 'Fill .local/config.psd1 using scripts/config.example.psd1 before starting the backend.'
    }
}
