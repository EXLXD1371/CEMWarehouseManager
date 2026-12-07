. "$PSScriptRoot/common.ps1"
Assert-DatabaseConfig
$RuntimePath = Join-Path $ProjectRoot '.runtime'
New-Item -ItemType Directory -Path $RuntimePath -Force | Out-Null
foreach ($Port in @($env:BACKEND_PORT, $env:FRONTEND_PORT)) {
    if (Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue) { throw "Port $Port is already in use." }
}
$ComponentScript = Join-Path $PSScriptRoot 'start-component.ps1'
$Started = @()
foreach ($Component in @('Backend', 'Frontend')) {
    $AppProcess = Start-Process powershell.exe -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$ComponentScript`"", '-Component', $Component -WorkingDirectory $ProjectRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $RuntimePath "$Component.out.log") -RedirectStandardError (Join-Path $RuntimePath "$Component.err.log")
    $Started += @{ Component = $Component; Pid = $AppProcess.Id; StartedAt = $AppProcess.StartTime.ToString('o') }
}
$Started | ConvertTo-Json | Set-Content (Join-Path $RuntimePath 'dev-processes.json') -Encoding UTF8
Write-Host "Started. Logs: $RuntimePath"
Write-Host "Open http://<server-LAN-IP>:$env:FRONTEND_PORT from another device after startup completes."
Write-Host 'Backend requires a new database and BOOTSTRAP_PASSWORD on first startup.'
