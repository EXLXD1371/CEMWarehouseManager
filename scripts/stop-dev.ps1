. "$PSScriptRoot/common.ps1"
$PidFile = Join-Path $ProjectRoot '.runtime/dev-processes.json'
if (-not (Test-Path -LiteralPath $PidFile)) { Write-Host 'No recorded development processes.'; return }
$Entries = Get-Content -LiteralPath $PidFile -Raw | ConvertFrom-Json
foreach ($Entry in $Entries) {
    $AppProcess = Get-CimInstance Win32_Process -Filter "ProcessId = $($Entry.Pid)" -ErrorAction SilentlyContinue
    if ($AppProcess -and $AppProcess.CommandLine.Contains($ProjectRoot) -and $AppProcess.CommandLine.Contains('start-component.ps1')) {
        $LiveProcess = Get-Process -Id $Entry.Pid -ErrorAction SilentlyContinue
        if ($LiveProcess -and $LiveProcess.StartTime.ToString('o') -eq $Entry.StartedAt) {
            & taskkill.exe /PID $Entry.Pid /T /F | Out-Null
        }
    }
}
Write-Host 'Stopped recorded development process trees.'
