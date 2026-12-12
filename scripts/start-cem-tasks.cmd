@echo off
setlocal
title CEM-730XD - Warehouse Manager
set "CEM_LAUNCH_FILE=%~f0"
powershell.exe -NoLogo -NoProfile -ExecutionPolicy Bypass -Command "$src=[IO.File]::ReadAllText($env:CEM_LAUNCH_FILE); $body=($src -split '(?m)^# PS-START\r?$',2)[1]; if (!$body){exit 1}; & ([scriptblock]::Create($body))"
set "CEM_EXIT=%ERRORLEVEL%"
if not "%CEM_EXIT%"=="0" echo FAILED. Please send the error message above.
echo.
pause
exit /b %CEM_EXIT%
# PS-START
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
$project = 'C:\Programs\Programming\Project\CEMWarehouseManager'
$base = 'http://127.0.0.1:9132'
$jarName = 'warehouse-manager-1.0.0-SNAPSHOT.jar'
$mysqlBin = 'C:\Program Files\MySQL\MySQL Server 8.0\bin'

function Assert-CemResult([string]$name) {
    if ($LASTEXITCODE -ne 0) { throw "$name failed (exit $LASTEXITCODE)." }
}

function Get-CemListeners {
    [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() |
        Where-Object { $_.Port -eq 9132 }
}

function Test-CemWeb {
    try {
        $page = Invoke-WebRequest -Uri "$base/tasks" -UseBasicParsing -TimeoutSec 5
        if ($page.Content -notmatch 'src="(/assets/index-[^"]+\.js)"') { return $false }
        $js = Invoke-WebRequest -Uri ($base + $Matches[1]) -UseBasicParsing -TimeoutSec 8
        if ($js.Content -notmatch 'TaskDetailView-' -or $js.Content -notmatch 'TasksView-') { return $false }
        $csrf = Invoke-RestMethod -Uri "$base/api/auth/csrf" -TimeoutSec 5
        return [bool]$csrf.token
    } catch { return $false }
}

function Get-CemMigrationCount {
    $env:MYSQL_PWD = $env:DB_PASSWORD
    try {
        $sql = "SELECT COUNT(*) FROM flyway_schema_history WHERE version IN ('7','8') AND success=1"
        $count = & "$mysqlBin\mysql.exe" --host=127.0.0.1 --port=3306 "--user=$env:DB_USER" --batch --skip-column-names --database=warehouse_manager_v2 "--execute=$sql"
        Assert-CemResult 'Check MySQL migrations'
        return [int]$count
    } finally { $env:MYSQL_PWD = $null }
}

function Backup-CemDatabase([string]$file) {
    $env:MYSQL_PWD = $env:DB_PASSWORD
    try {
        & "$mysqlBin\mysqldump.exe" --host=127.0.0.1 --port=3306 "--user=$env:DB_USER" --single-transaction --set-gtid-purged=OFF --no-tablespaces --hex-blob --default-character-set=utf8mb4 "--result-file=$file" warehouse_manager_v2
        Assert-CemResult 'Database backup'
        if (!(Select-String -LiteralPath $file -Pattern '^CREATE TABLE .employee.' -Quiet) -or
            !(Select-String -LiteralPath $file -Pattern '^CREATE TABLE .equipment.' -Quiet)) {
            throw 'Incomplete database backup.'
        }
    } finally { $env:MYSQL_PWD = $null }
}

function Build-CemRelease([string]$folder, [string]$revision) {
    $node = Get-ChildItem -LiteralPath '.local\tools' -Directory -Filter 'node-v24*-win-x64' |
        Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'npm.cmd') } |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (!$node) { throw 'Project-local Node.js 24 is missing.' }
    $env:Path = "$($node.FullName);$env:JAVA_HOME\bin;$env:Path"
    $archive = Join-Path $folder 'source.zip'
    & git.exe archive --format=zip "--output=$archive" $revision -- backend frontend
    Assert-CemResult 'Export Git source'
    [IO.Compression.ZipFile]::ExtractToDirectory($archive, $folder)
    Push-Location -LiteralPath (Join-Path $folder 'frontend')
    try {
        & npm.cmd ci --prefer-offline --no-audit --no-fund
        Assert-CemResult 'Install frontend packages'
        & npm.cmd run format
        Assert-CemResult 'Normalize line endings in build copy'
        & npm.cmd run lint
        Assert-CemResult 'Frontend lint'
        & npm.cmd test
        Assert-CemResult 'Frontend tests'
        & npm.cmd run build
        Assert-CemResult 'Frontend build'
    } finally { Pop-Location }
    Push-Location -LiteralPath (Join-Path $folder 'backend')
    try {
        $env:TEST_DB_URL = ''
        & .\mvnw.cmd package
        Assert-CemResult 'Backend package'
    } finally { Pop-Location }
    $package = [IO.Compression.ZipFile]::OpenRead((Join-Path $folder "backend\target\$jarName"))
    try {
        foreach ($entry in @('db/migration/V7__task_plans.sql','db/migration/V8__task_completion.sql','static/index.html','cn/edu/hgcm/warehouse/TaskController.class')) {
            if (!$package.GetEntry("BOOT-INF/classes/$entry")) { throw "Missing JAR entry: $entry" }
        }
    } finally { $package.Dispose() }
}

function Protect-CemFolder([string]$directory) {
    $acl = Get-Acl -LiteralPath $directory
    $acl.SetAccessRuleProtection($true,$false)
    foreach ($sid in @([Security.Principal.WindowsIdentity]::GetCurrent().User, [Security.Principal.SecurityIdentifier]::new('S-1-5-18'), [Security.Principal.SecurityIdentifier]::new('S-1-5-32-544'))) {
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($sid,'FullControl','ContainerInherit,ObjectInherit','None','Allow'))
    }
    Set-Acl -LiteralPath $directory -AclObject $acl
}

function Install-CemStartup {
    $startup = Join-Path $project '.runtime\cem-startup'
    $file = Join-Path $startup 'boot.ps1'
    $name = 'CEMWarehouseManager-9132'
    $exe = Join-Path $PSHOME 'powershell.exe'
    $arguments = '-NoLogo -NoProfile -NonInteractive -WindowStyle Hidden -ExecutionPolicy Bypass -File "' + $file + '"'
    $existing = Get-ScheduledTask -ErrorAction Stop | Where-Object { $_.TaskPath -eq '\' -and $_.TaskName -eq $name }
    if ($existing -and ($existing.Actions.Count -ne 1 -or $existing.Actions[0].Arguments -ne $arguments)) {
        throw "A different task named $name exists. It was not changed."
    }
    New-Item -ItemType Directory -Path $startup -Force | Out-Null
    Protect-CemFolder $startup
    $boot = @'
$ErrorActionPreference = 'Stop'
if ([Environment]::MachineName -ine 'CEM-730XD') { throw 'Wrong host.' }
$project = 'C:\Programs\Programming\Project\CEMWarehouseManager'
Set-Location -LiteralPath $project
function Write-BootLog([string]$text) {
    Add-Content -LiteralPath "$PSScriptRoot\boot.log" -Value "$(Get-Date -Format s) $text" -Encoding UTF8
}
try {
    Write-BootLog 'Waiting for MySQL80.'
    . .\scripts\common.ps1
    Assert-DatabaseConfig
    if ($env:DEPLOY_PORT -ne '9132' -or $env:DB_URL -notmatch '^jdbc:mysql://(127\.0\.0\.1|localhost)(:3306)?/warehouse_manager_v2(\?|$)') {
        throw 'Unexpected database or port.'
    }
    $mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
    $limit = (Get-Date).AddMinutes(5)
    $ready = $false
    do {
        $service = Get-Service -Name MySQL80
        if ($service.Status -eq 'Stopped') { Start-Service -Name MySQL80 -ErrorAction SilentlyContinue }
        if ($service.Status -eq 'Running') {
            $env:MYSQL_PWD = $env:DB_PASSWORD
            try {
                & $mysql --host=127.0.0.1 --port=3306 "--user=$env:DB_USER" --connect-timeout=3 --database=warehouse_manager_v2 '--execute=SELECT 1' *> $null
                $ready = ($LASTEXITCODE -eq 0)
            } catch { $ready = $false }
            finally { $env:MYSQL_PWD = $null }
        }
        if (!$ready) { Start-Sleep -Seconds 5 }
    } until ($ready -or (Get-Date) -gt $limit)
    if (!$ready) { throw 'MySQL readiness check timed out.' }
    $busy = [Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners() |
        Where-Object { $_.Port -eq 9132 }
    if ($busy) { throw 'Port 9132 is occupied. No second instance was started.' }
    & .\scripts\start-production.ps1 -Background
    $record = Get-Content -LiteralPath '.runtime\production-process.json' -Raw | ConvertFrom-Json
    $java = Get-Process -Id $record.Pid
    if ($java.ProcessName -ne 'java' -or $java.StartTime.ToString('o') -ne $record.StartedAt) {
        throw 'Started process does not match project PID file.'
    }
    Write-BootLog "Started Java PID $($java.Id)."
    $limit = (Get-Date).AddMinutes(2)
    $live = $false
    do {
        Start-Sleep -Seconds 2
        if ($java.HasExited) { throw 'Java exited during startup. See .runtime\production.out.log.' }
        try { $live = [bool](Invoke-RestMethod -Uri 'http://127.0.0.1:9132/api/auth/csrf' -TimeoutSec 5).token }
        catch { $live = $false }
    } until ($live -or (Get-Date) -gt $limit)
    if ($live) { Write-BootLog 'PASS: application ready on 9132.' }
    else { Write-BootLog 'Readiness timeout. Java still running, see production logs.' }
    $java.WaitForExit()
    Write-BootLog 'Service stopped.'
} catch {
    Write-BootLog ("FAILED: " + $_.Exception.Message)
    exit 1
}
'@
    if (!$existing -or !(Test-Path -LiteralPath $file) -or [IO.File]::ReadAllText($file) -cne $boot) {
        [IO.File]::WriteAllText($file, $boot, [Text.UTF8Encoding]::new($true))
    }
    $action = New-ScheduledTaskAction -Execute $exe -Argument $arguments -WorkingDirectory $project
    $trigger = New-ScheduledTaskTrigger -AtStartup
    $trigger.Delay = 'PT20S'
    $principal = New-ScheduledTaskPrincipal -UserId 'SYSTEM' -LogonType ServiceAccount -RunLevel Highest
    $settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit ([TimeSpan]::Zero) -MultipleInstances IgnoreNew -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries
    Register-ScheduledTask -TaskPath '\' -TaskName $name -Action $action -Trigger $trigger -Principal $principal -Settings $settings -Description 'Start CEM Warehouse Manager on system boot after MySQL is ready.' -Force | Out-Null
    $task = Get-ScheduledTask -TaskPath '\' -TaskName $name
    if (!$task.Settings.Enabled -or $task.Triggers[0].CimClass.CimClassName -ne 'MSFT_TaskBootTrigger' -or
        $task.Actions[0].Arguments -ne $arguments -or $task.Principal.UserId -notin @('SYSTEM','S-1-5-18','NT AUTHORITY\SYSTEM')) {
        throw 'Scheduled task verification failed.'
    }
    Write-Host "AUTO-START OK: $name (SYSTEM, boot + 20 seconds)" -ForegroundColor Green
}

function Invoke-CemDeployment {
    if ([Environment]::MachineName -ine 'CEM-730XD') { throw 'Wrong host. Run this file on CEM-730XD only.' }
    $user = [Security.Principal.WindowsPrincipal]::new([Security.Principal.WindowsIdentity]::GetCurrent())
    if (!$user.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        throw 'Right-click the CMD file and choose Run as administrator to install automatic startup.'
    }
    Set-Location -LiteralPath $project
    if ((Get-Service -Name MySQL80).Status -eq 'Stopped') { Start-Service -Name MySQL80 }
    (Get-Service -Name MySQL80).WaitForStatus('Running', [TimeSpan]::FromMinutes(2))
    $commit = & git.exe rev-parse --verify HEAD
    Assert-CemResult 'Check Git version'
    if ($commit -notmatch '^[a-f0-9]{40}$') { throw 'Invalid Git revision.' }
    Write-Host "Server: CEM-730XD    Source: $commit"
    & git.exe cat-file -e "$($commit):backend/src/main/resources/db/migration/V8__task_completion.sql"
    Assert-CemResult 'Verify task feature is present in HEAD'
    . .\scripts\common.ps1
    Assert-DatabaseConfig
    if ($env:DEPLOY_PORT -ne '9132' -or $env:DB_URL -notmatch '^jdbc:mysql://(127\.0\.0\.1|localhost)(:3306)?/warehouse_manager_v2(\?|$)') {
        throw 'Unexpected database or web port. No changes made.'
    }
    if (!(Test-Path -LiteralPath "$env:JAVA_HOME\bin\javac.exe")) { throw 'Missing project JDK.' }
    if (!(Test-Path -LiteralPath "$mysqlBin\mysqldump.exe")) { throw 'Missing mysqldump.exe.' }
    $migrations = Get-CemMigrationCount
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $jar = Join-Path $project "backend/target/$jarName"
    $stampPath = Join-Path $project '.runtime\task-release.json'
    $cacheHit = $false
    if ((Test-Path -LiteralPath $jar) -and (Test-Path -LiteralPath $stampPath)) {
        $stamp = Get-Content -LiteralPath $stampPath -Raw | ConvertFrom-Json
        $cacheHit = $stamp.commit -eq $commit -and $stamp.sha256 -eq (Get-FileHash -LiteralPath $jar).Hash -and $migrations -eq 2
    }
    $running = [bool](Get-CemListeners)
    if ($running -and $cacheHit -and (Test-CemWeb)) {
        Install-CemStartup
        Write-Host 'PASS: Already running. http://127.0.0.1:9132/tasks' -ForegroundColor Green
        return
    }
    $backup = Join-Path $project ('.runtime\task-upgrade-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
    New-Item -ItemType Directory -Path $backup | Out-Null
    Protect-CemFolder $backup
    $stopped = $false
    $replacing = $false
    $launching = $false
    $oldJar = Join-Path $backup 'before.jar'
    Write-Host "Logs and backups: $backup"
    Start-Transcript -Path (Join-Path $backup 'update.log') | Out-Null
    try {
        if (!$cacheHit) {
            Write-Host '[1/4] Building a separate copy of the pulled source...'
            $build = Join-Path $backup 'build'
            New-Item -ItemType Directory -Path $build | Out-Null
            $dbPass = $env:DB_PASSWORD
            $bootstrap = $env:BOOTSTRAP_PASSWORD
            $env:DB_PASSWORD = $null
            $env:BOOTSTRAP_PASSWORD = $null
            try { Build-CemRelease $build $commit }
            finally { $env:DB_PASSWORD = $dbPass; $env:BOOTSTRAP_PASSWORD = $bootstrap }
            $builtJar = Join-Path $build "backend\target\$jarName"
            $newHash = (Get-FileHash -LiteralPath $builtJar).Hash
            if ((& git.exe rev-parse HEAD) -ne $commit) { throw 'Git revision changed during build. Run again.' }
        }
        Write-Host '[2/4] Setting up automatic startup and backup...'
        Install-CemStartup
        if (Test-Path -LiteralPath $jar) { Copy-Item -LiteralPath $jar -Destination $oldJar }
        if (Get-CemListeners) {
            & .\scripts\stop-production.ps1
            for ($i=0; $i -lt 15 -and (Get-CemListeners); $i++) { Start-Sleep -Seconds 1 }
            if (Get-CemListeners) { throw '9132 still occupied. Check the recorded service. No other process was stopped.' }
            $stopped = $true
        }
        if (!$cacheHit) {
            Backup-CemDatabase (Join-Path $backup 'database-before.sql')
            New-Item -ItemType Directory -Force -Path (Split-Path $jar) | Out-Null
            $replacing = $true
            Copy-Item -LiteralPath $builtJar -Destination $jar -Force
            if ((Get-FileHash -LiteralPath $jar).Hash -ne $newHash) { throw 'JAR copy failed verification.' }
        }
        Write-Host '[3/4] Starting production service...'
        $launching = $true
        $taskName = 'CEMWarehouseManager-9132'
        for ($i=0; $i -lt 15 -and (Get-ScheduledTask -TaskPath '\' -TaskName $taskName).State -eq 'Running'; $i++) {
            Start-Sleep -Seconds 1
        }
        if ((Get-ScheduledTask -TaskPath '\' -TaskName $taskName).State -eq 'Running') {
            throw 'The startup task is still busy. Check .runtime\cem-startup\boot.log.'
        }
        $startTime = Get-Date
        Start-ScheduledTask -TaskPath '\' -TaskName $taskName
        $process = $null
        $waitUntil = (Get-Date).AddMinutes(6)
        do {
            Start-Sleep -Seconds 2
            if (Test-Path -LiteralPath '.runtime\production-process.json') {
                try {
                    $record = Get-Content -LiteralPath '.runtime\production-process.json' -Raw | ConvertFrom-Json
                    if ([DateTime]::Parse($record.StartedAt) -ge $startTime) { $process = $record }
                } catch { $process = $null }
            }
            if (!$process -and (Get-Date) -gt $startTime.AddSeconds(10) -and
                (Get-ScheduledTask -TaskPath '\' -TaskName $taskName).State -ne 'Running') {
                throw 'Scheduled start failed. Check .runtime\cem-startup\boot.log.'
            }
        } until ($process -or (Get-Date) -gt $waitUntil)
        if (!$process) { throw 'No fresh service PID. Check .runtime\cem-startup\boot.log.' }
        Write-Host '[4/4] Verifying web assets, CSRF and migrations V7/V8...'
        $limit = (Get-Date).AddSeconds(120)
        do {
            Start-Sleep -Seconds 2
            $app = Get-Process -Id $process.Pid -ErrorAction SilentlyContinue
            if (!$app) { throw 'The Java process exited. Check .runtime\production.out.log and production.err.log.' }
            if ((Get-CemListeners) -and (Test-CemWeb)) {
                if ((Get-CemMigrationCount) -ne 2) { throw 'V7/V8 verification failed.' }
                @{commit=$commit;sha256=(Get-FileHash -LiteralPath $jar).Hash} | ConvertTo-Json | Set-Content -LiteralPath $stampPath -Encoding UTF8
                Write-Host "PASS: CEM-730XD  PID $($app.Id)  V7/V8  http://127.0.0.1:9132/tasks" -ForegroundColor Green
                return
            }
        } while ((Get-Date) -lt $limit)
        throw 'Timed out waiting for task pages. Check .runtime\production.out.log.'
    } catch {
        if (!$launching -and (Test-Path -LiteralPath $oldJar)) {
            if ($replacing) { Copy-Item -LiteralPath $oldJar -Destination $jar -Force }
            if ($stopped -and !(Get-CemListeners)) { & .\scripts\start-production.ps1 -Background }
        }
        throw
    } finally { Stop-Transcript | Out-Null }
}

$lock = [Threading.Mutex]::new($false, 'Local\CEMWarehouseManagerTaskDeploy')
try {
    if (!$lock.WaitOne(0)) { throw 'Another deployment is in progress.' }
    try { Invoke-CemDeployment } finally { $lock.ReleaseMutex() }
} catch {
    Write-Host ("FAILED: " + $_.Exception.Message) -ForegroundColor Red
    Write-Host ("At line " + $_.InvocationInfo.ScriptLineNumber)
    exit 1
} finally { $lock.Dispose() }
