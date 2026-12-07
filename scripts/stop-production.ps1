. "$PSScriptRoot/common.ps1"
$ProcessFile = Join-Path $ProjectRoot '.runtime/production-process.json'
if (-not (Test-Path -LiteralPath $ProcessFile)) { Write-Host 'No recorded application process.'; return }
$Entry = Get-Content -LiteralPath $ProcessFile -Raw | ConvertFrom-Json
$ExpectedJar = Join-Path $ProjectRoot 'backend/target/warehouse-manager-1.0.0-SNAPSHOT.jar'
if ($Entry.JarPath -ne $ExpectedJar) { throw 'Recorded JAR does not belong to this project.' }
$AppProcess = Get-CimInstance Win32_Process -Filter "ProcessId = $($Entry.Pid)" -ErrorAction SilentlyContinue
$LiveProcess = Get-Process -Id $Entry.Pid -ErrorAction SilentlyContinue
if ($AppProcess -and $LiveProcess -and $AppProcess.CommandLine.Contains($ExpectedJar) -and $LiveProcess.StartTime.ToString('o') -eq $Entry.StartedAt) {
    Stop-Process -Id $Entry.Pid
    Write-Host 'Stopped the recorded application process.'
} else { Write-Host 'Recorded application is no longer running; no process was stopped.' }
