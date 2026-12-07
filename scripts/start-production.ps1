param([switch]$Background)
. "$PSScriptRoot/common.ps1"
Assert-DatabaseConfig
$env:SERVER_PORT = $env:DEPLOY_PORT
$env:SERVER_ADDRESS = '0.0.0.0'
$JarPath = Join-Path $ProjectRoot 'backend/target/warehouse-manager-1.0.0-SNAPSHOT.jar'
if (-not (Test-Path -LiteralPath $JarPath)) { throw 'Run scripts/build.ps1 first.' }
if ($Background) {
    if (Get-NetTCPConnection -State Listen -LocalPort $env:DEPLOY_PORT -ErrorAction SilentlyContinue) {
        throw "Port $env:DEPLOY_PORT is already in use."
    }
    $RuntimePath = Join-Path $ProjectRoot '.runtime'
    New-Item -ItemType Directory -Path $RuntimePath -Force | Out-Null
    $AppProcess = Start-Process -FilePath "$env:JAVA_HOME/bin/java.exe" -ArgumentList '-jar', "`"$JarPath`"" -WorkingDirectory $ProjectRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $RuntimePath 'production.out.log') -RedirectStandardError (Join-Path $RuntimePath 'production.err.log')
    @{ Pid = $AppProcess.Id; StartedAt = $AppProcess.StartTime.ToString('o'); JarPath = $JarPath } | ConvertTo-Json | Set-Content (Join-Path $RuntimePath 'production-process.json') -Encoding UTF8
    Write-Host "Application process started (PID $($AppProcess.Id)); check .runtime/production.out.log for readiness."
    return
}
& "$env:JAVA_HOME/bin/java.exe" -jar $JarPath
Assert-Exit 'Application'
