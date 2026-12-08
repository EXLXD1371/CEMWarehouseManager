# First deployment on the remote CEM server. Run from Windows PowerShell 5.1+.
# This script never imports or modifies the legacy warehouse_manager database.
[CmdletBinding()]
param(
    [string]$ProjectPath = 'C:\Programs\Programming\Project\CEMWarehouseManager',
    [string]$ExpectedComputerName = 'CEM-730XD',
    [switch]$AllowLan,
    [switch]$CheckOnly
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

function Assert-Step([string]$Name) {
    if ($LASTEXITCODE -ne 0) { throw "$Name failed (exit $LASTEXITCODE)." }
}

function Write-PrivateFile([string]$Path, [string]$Text) {
    # Create the file with a restrictive ACL before writing credentials.
    if (-not (Test-Path -LiteralPath $Path)) {
        New-Item -ItemType File -Path $Path | Out-Null
    }
    $acl = Get-Acl -LiteralPath $Path
    $acl.SetAccessRuleProtection($true, $false)
    foreach ($rule in @($acl.Access)) { [void]$acl.RemoveAccessRuleSpecific($rule) }
    $identities = @(
        [Security.Principal.WindowsIdentity]::GetCurrent().User,
        [Security.Principal.SecurityIdentifier]::new('S-1-5-18'),
        [Security.Principal.SecurityIdentifier]::new('S-1-5-32-544')
    )
    foreach ($identity in $identities) {
        $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($identity, 'FullControl', 'Allow'))
    }
    Set-Acl -LiteralPath $Path -AclObject $acl
    # PowerShell 5.1 needs a BOM for non-ASCII PSD1 values; MySQL option files do not.
    $withBom = [IO.Path]::GetExtension($Path) -eq '.psd1'
    [IO.File]::WriteAllText($Path, $Text, [Text.UTF8Encoding]::new($withBom))
}

function Read-Password([string]$Prompt) {
    $secret = Read-Host $Prompt -AsSecureString
    try { return [Net.NetworkCredential]::new('', $secret).Password }
    finally { $secret.Dispose() }
}

function Get-CheckedArchive([string]$Uri, [string]$Path, [string]$Sha256) {
    if ($Sha256 -notmatch '^[a-fA-F0-9]{64}$') { throw 'Invalid download checksum.' }
    if ((Test-Path -LiteralPath $Path) -and (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -eq $Sha256) {
        return
    }
    Write-Host "Downloading $Uri"
    Invoke-WebRequest -UseBasicParsing -Uri $Uri -OutFile $Path -TimeoutSec 900
    if ((Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -ne $Sha256) {
        throw "Checksum mismatch: $Path. The archive was not executed."
    }
}

function ConvertTo-PsdString([string]$Value) { return "'" + $Value.Replace("'", "''") + "'" }

function Write-SiteConfig([string]$InitialPassword) {
    $settings = [ordered]@{
        JAVA_HOME = $script:JavaDirectory
        DB_URL = 'jdbc:mysql://127.0.0.1:3306/warehouse_manager_v2?connectionTimeZone=Asia/Shanghai&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&sslMode=DISABLED'
        DB_USER = $script:DatabaseUser
        DB_PASSWORD = $script:DatabasePassword
        BOOTSTRAP_PASSWORD = $InitialPassword
        BACKEND_PORT = '9131'
        FRONTEND_PORT = '9132'
        DEPLOY_PORT = '9132'
        TEST_DB_URL = ''
        TEST_DB_USER = ''
        TEST_DB_PASSWORD = ''
    }
    $lines = @('@{')
    foreach ($entry in $settings.GetEnumerator()) {
        $lines += '    ' + $entry.Key + ' = ' + (ConvertTo-PsdString ([string]$entry.Value))
    }
    $lines += '}'
    Write-PrivateFile $script:ConfigPath ($lines -join [Environment]::NewLine)
}

function Invoke-AdminSql([string]$Sql) {
    $output = @($Sql | & $script:MySqlExe "--defaults-file=$script:AdminOptions" --batch --skip-column-names)
    Assert-Step 'MySQL setup'
    return $output
}

if ($env:COMPUTERNAME -ine $ExpectedComputerName) {
    throw "Wrong computer: $env:COMPUTERNAME. Expected $ExpectedComputerName. No deployment changes made."
}
if (-not [Environment]::Is64BitOperatingSystem) { throw 'Windows x64 is required.' }
$ProjectPath = (Resolve-Path -LiteralPath $ProjectPath).Path
foreach ($file in @('scripts/build.ps1', 'scripts/start-production.ps1', 'backend/pom.xml', 'frontend/package-lock.json')) {
    if (-not (Test-Path -LiteralPath (Join-Path $ProjectPath $file))) { throw "Missing project file: $file" }
}
$script:ConfigPath = Join-Path $ProjectPath '.local/config.psd1'
$script:MySqlExe = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
if (-not (Test-Path -LiteralPath $MySqlExe)) { throw "Missing MySQL client: $MySqlExe" }
if ((Get-Service MySQL80).Status -ne 'Running') { throw 'Start MySQL80 before deployment.' }
if (Test-Path -LiteralPath $ConfigPath) {
    throw 'Existing .local/config.psd1 found. This first-install script will not overwrite it. Use the existing start-production.ps1 or inspect the prior setup failure.'
}
if (Get-NetTCPConnection -State Listen -LocalPort 9132 -ErrorAction SilentlyContinue) {
    throw 'Port 9132 is in use. No existing process was stopped.'
}
if ($AllowLan) {
    $principal = [Security.Principal.WindowsPrincipal]::new([Security.Principal.WindowsIdentity]::GetCurrent())
    if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
        throw '-AllowLan requires an elevated PowerShell window.'
    }
    if (Get-NetFirewallRule -Name 'CEMWarehouseManager-LAN-9132' -ErrorAction SilentlyContinue) {
        throw 'A CEMWarehouseManager-LAN-9132 firewall rule already exists. Inspect it before changing network access.'
    }
}
if ($CheckOnly) {
    Write-Host 'Preflight passed. No downloads, file writes, database changes, firewall changes or application starts performed.'
    Write-Host "Target: $env:COMPUTERNAME / $ProjectPath / warehouse_manager_v2 / TCP 9132"
    return
}

$setupDirectory = Join-Path $ProjectPath '.runtime/server-setup'
$toolsDirectory = Join-Path $ProjectPath '.local/tools'
New-Item -ItemType Directory -Path $setupDirectory, $toolsDirectory -Force | Out-Null
$script:AdminOptions = Join-Path $setupDirectory ('mysql-admin-' + [guid]::NewGuid().ToString('N') + '.cnf')
$stage = 'check database'
$report = [ordered]@{ Computer = $env:COMPUTERNAME; Project = $ProjectPath; StartedAt = (Get-Date).ToString('o'); Status = 'running' }
try {
    # Root password is read interactively, never put in command-line arguments or the site config.
    $rootPassword = Read-Password 'Enter MySQL root password (hidden)'
    $escapedRoot = $rootPassword.Replace('\', '\\').Replace('"', '\"').Replace("`r", '\r').Replace("`n", '\n')
    $options = "[client]`r`nhost=127.0.0.1`r`nport=3306`r`nprotocol=tcp`r`nuser=root`r`npassword=`"$escapedRoot`"`r`n"
    Write-PrivateFile $AdminOptions $options
    $rootPassword = $null; $escapedRoot = $null; $options = $null
    $existing = Invoke-AdminSql "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='warehouse_manager_v2';"
    if (($existing -join '').Trim() -ne '0') {
        throw 'warehouse_manager_v2 already exists. No existing database will be adopted or migrated automatically.'
    }
    Remove-Item -LiteralPath $AdminOptions

    $stage = 'install project runtimes'
    Write-Host '[1/5] Installing project-local Java 21 and Node.js 24...'
    $javaAssets = @(Invoke-RestMethod -Uri 'https://api.adoptium.net/v3/assets/latest/21/hotspot?architecture=x64&image_type=jdk&os=windows&vendor=eclipse' -TimeoutSec 60)
    $javaAsset = @($javaAssets | Where-Object { $_.binary.package.name -like '*.zip' })
    if ($javaAsset.Count -ne 1) { throw 'Expected exactly one official Windows x64 JDK 21 ZIP.' }
    $javaPackage = $javaAsset[0].binary.package
    $javaZip = Join-Path $setupDirectory ([IO.Path]::GetFileName($javaPackage.name))
    Get-CheckedArchive $javaPackage.link $javaZip $javaPackage.checksum
    $javaExtract = Join-Path $toolsDirectory ('temurin-' + $javaPackage.checksum.Substring(0, 12))
    New-Item -ItemType Directory -Path $javaExtract -Force | Out-Null
    Expand-Archive -LiteralPath $javaZip -DestinationPath $javaExtract -Force
    $javaFolders = @(Get-ChildItem -LiteralPath $javaExtract -Directory | Where-Object { Test-Path -LiteralPath (Join-Path $_.FullName 'bin/javac.exe') })
    if ($javaFolders.Count -ne 1) { throw 'Cannot locate the extracted JDK.' }
    $script:JavaDirectory = $javaFolders[0].FullName

    $nodeHashes = (Invoke-WebRequest -UseBasicParsing -Uri 'https://nodejs.org/download/release/latest-v24.x/SHASUMS256.txt' -TimeoutSec 60).Content
    $nodeMatch = [regex]::Matches($nodeHashes, '(?m)^([a-fA-F0-9]{64})\s+(node-(v24\.\d+\.\d+)-win-x64\.zip)\s*$')
    if ($nodeMatch.Count -ne 1) { throw 'Cannot find the official Node.js 24 Windows x64 checksum.' }
    $nodeName = $nodeMatch[0].Groups[2].Value
    $nodeVersion = $nodeMatch[0].Groups[3].Value
    $nodeHash = $nodeMatch[0].Groups[1].Value
    $nodeUri = "https://nodejs.org/download/release/$nodeVersion/$nodeName"
    $nodeZip = Join-Path $setupDirectory $nodeName
    Get-CheckedArchive $nodeUri $nodeZip $nodeHash
    Expand-Archive -LiteralPath $nodeZip -DestinationPath $toolsDirectory -Force
    $nodeDirectory = Join-Path $toolsDirectory ([IO.Path]::GetFileNameWithoutExtension($nodeName))
    $env:JAVA_HOME = $JavaDirectory
    $env:Path = "$JavaDirectory\bin;$nodeDirectory;$env:Path"
    $javacVersion = & "$JavaDirectory/bin/javac.exe" -version
    Assert-Step 'JDK version check'
    if ($javacVersion -notmatch '^javac 21\.') { throw 'The downloaded JDK is not Java 21.' }
    $installedNode = & "$nodeDirectory/node.exe" --version
    Assert-Step 'Node version check'
    if ($installedNode -ne $nodeVersion) { throw 'Node.js version does not match the selected download.' }
    $report.Java = $javacVersion; $report.Node = $installedNode
    @{ JavaUrl = $javaPackage.link; JavaSha256 = $javaPackage.checksum; NodeUrl = $nodeUri; NodeSha256 = $nodeHash } |
        ConvertTo-Json | Set-Content -LiteralPath (Join-Path $setupDirectory 'runtimes.json') -Encoding UTF8

    $stage = 'build and tests'
    Write-Host '[2/5] Building and running checks (database integration tests are not configured)...'
    foreach ($key in @('TEST_DB_URL', 'TEST_DB_USER', 'TEST_DB_PASSWORD')) {
        [Environment]::SetEnvironmentVariable($key, $null, 'Process')
    }
    # Use a separate PowerShell process so the existing common.ps1 cannot change this script's variables.
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $ProjectPath 'scripts/build.ps1')
    Assert-Step 'Project build and tests'

    $stage = 'provision new database'
    Write-Host '[3/5] Creating the new database and a database-scoped application account...'
    $sitePassword = Read-Password 'Choose the website password for LinXiudeng (10+ characters, at most 72 UTF-8 bytes)'
    if ($sitePassword.Length -lt 10 -or [Text.Encoding]::UTF8.GetByteCount($sitePassword) -gt 72 -or $sitePassword -match '[\r\n]') {
        throw 'Website password must be at least 10 characters, at most 72 UTF-8 bytes, without newlines.'
    }
    $confirmation = Read-Password 'Repeat the website password'
    if ($sitePassword -cne $confirmation) { throw 'Website passwords do not match.' }
    $confirmation = $null
    $rootPassword = Read-Password 'Enter MySQL root password again to create the new database (hidden)'
    $escapedRoot = $rootPassword.Replace('\', '\\').Replace('"', '\"').Replace("`r", '\r').Replace("`n", '\n')
    Write-PrivateFile $AdminOptions "[client]`r`nhost=127.0.0.1`r`nport=3306`r`nprotocol=tcp`r`nuser=root`r`npassword=`"$escapedRoot`"`r`n"
    $rootPassword = $null; $escapedRoot = $null
    $existing = Invoke-AdminSql "SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='warehouse_manager_v2';"
    if (($existing -join '').Trim() -ne '0') { throw 'The target database was created during the build. Stopping without modifying it.' }
    # With partial_revokes disabled, underscores in database grants are wildcards.
    $partialRevokes = ((Invoke-AdminSql 'SELECT @@GLOBAL.partial_revokes;') -join '').Trim()
    $grantTarget = '`warehouse\_manager\_v2`'
    if ($partialRevokes -eq '1') { $grantTarget = '`warehouse_manager_v2`' }
    $script:DatabaseUser = 'cem_app_' + [guid]::NewGuid().ToString('N').Substring(0, 12)
    $random = New-Object byte[] 32
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($random) } finally { $rng.Dispose() }
    $script:DatabasePassword = 'Aa9!' + [Convert]::ToBase64String($random)
    # Persist recovery credentials before executing nontransactional MySQL DDL.
    Write-SiteConfig $sitePassword
    $sql = @"
CREATE DATABASE warehouse_manager_v2 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER '$DatabaseUser'@'localhost' IDENTIFIED BY '$DatabasePassword';
GRANT ALL PRIVILEGES ON $grantTarget.* TO '$DatabaseUser'@'localhost';
"@
    Invoke-AdminSql $sql | Out-Null
    $sql = $null
    Remove-Item -LiteralPath $AdminOptions

    $stage = 'start application'
    Write-Host '[4/5] Starting the application on TCP 9132...'
    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File (Join-Path $ProjectPath 'scripts/start-production.ps1') -Background
    Assert-Step 'Application launch'
    $baseUrl = 'http://127.0.0.1:9132'
    $deadline = (Get-Date).AddMinutes(3)
    $ready = $false
    do {
        try {
            $csrf = Invoke-RestMethod -Uri "$baseUrl/api/auth/csrf" -SessionVariable siteSession -TimeoutSec 5
            $ready = -not [string]::IsNullOrWhiteSpace($csrf.token)
        } catch { Start-Sleep -Seconds 2 }
    } until ($ready -or (Get-Date) -ge $deadline)
    if (-not $ready) { throw 'Startup timed out. Inspect .runtime/production.out.log and production.err.log.' }

    $stage = 'verify website'
    Write-Host '[5/5] Verifying real login, database reads, frontend assets and route refresh...'
    $headers = @{}; $headers[$csrf.headerName] = $csrf.token
    $login = Invoke-WebRequest -UseBasicParsing -Uri "$baseUrl/api/auth/login" -Method Post -WebSession $siteSession -Headers $headers -Body @{ username = 'LinXiudeng'; password = $sitePassword } -TimeoutSec 20
    if ($login.StatusCode -ne 204) { throw 'Website login did not succeed.' }
    $me = Invoke-RestMethod -Uri "$baseUrl/api/auth/me" -WebSession $siteSession -TimeoutSec 20
    if ($me.id -ne 'LinXiudeng') { throw 'Unexpected login identity.' }
    $catalog = Invoke-RestMethod -Uri "$baseUrl/api/catalog" -WebSession $siteSession -TimeoutSec 20
    $dashboard = Invoke-RestMethod -Uri "$baseUrl/api/dashboard" -WebSession $siteSession -TimeoutSec 20
    $page = Invoke-WebRequest -UseBasicParsing -Uri "$baseUrl/" -TimeoutSec 20
    $assetMatches = [regex]::Matches($page.Content, '(?:src|href)="(/assets/[^"?]+\.(?:js|css))"')
    if ($assetMatches.Count -eq 0) { throw 'Frontend bundle was not found in the homepage.' }
    foreach ($asset in $assetMatches) {
        $assetResponse = Invoke-WebRequest -UseBasicParsing -Uri ($baseUrl + $asset.Groups[1].Value) -TimeoutSec 20
        if ($assetResponse.StatusCode -ne 200 -or $assetResponse.Headers['Content-Type'] -match 'text/html') { throw 'A frontend asset failed to load.' }
    }
    $route = Invoke-WebRequest -UseBasicParsing -Uri "$baseUrl/equipment" -TimeoutSec 20
    if ($route.Content -ne $page.Content) { throw 'Frontend route refresh does not return the application page.' }
    $csrf = Invoke-RestMethod -Uri "$baseUrl/api/auth/csrf" -WebSession $siteSession -TimeoutSec 20
    $headers = @{}; $headers[$csrf.headerName] = $csrf.token
    $logout = Invoke-WebRequest -UseBasicParsing -Uri "$baseUrl/api/auth/logout" -Method Post -WebSession $siteSession -Headers $headers -TimeoutSec 20
    if ($logout.StatusCode -ne 204) { throw 'Logout failed.' }
    # The bootstrap password is no longer needed after successful first login.
    Write-SiteConfig ''
    $sitePassword = $null
    $report.LocalWebsiteChecks = 'passed'
    $report.Dashboard = $dashboard

    if ($AllowLan) {
        $stage = 'configure LAN access'
        New-NetFirewallRule -Name 'CEMWarehouseManager-LAN-9132' -DisplayName 'CEM Warehouse Manager LAN TCP 9132' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 9132 -RemoteAddress LocalSubnet -Profile Domain,Private -Program (Join-Path $JavaDirectory 'bin/java.exe') | Out-Null
        $report.Firewall = 'TCP 9132, LocalSubnet, Domain/Private profiles only'
    } else { $report.Firewall = 'unchanged' }
    $report.LanAcceptance = 'pending - verify from a different LAN device'
    $report.Autostart = 'not configured; start-production.ps1 -Background starts the site after a reboot'
    $report.Status = 'local checks passed'
    Write-Host 'PASS: local website login, database reads, assets, route refresh and logout.'
    Write-Host 'Website account: LinXiudeng. Password: the website password you entered.'
    Write-Host 'The new database contains no legacy equipment or loan records. No legacy data was imported.'
    Write-Host 'After reboot: powershell -ExecutionPolicy Bypass -File scripts/start-production.ps1 -Background'
    Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notmatch '^(127\.|169\.254\.)' } | ForEach-Object { Write-Host "Test from another LAN device: http://$($_.IPAddress):9132" }
} catch {
    $report.Status = 'failed'; $report.FailedStage = $stage
    Write-Host "FAILED during: $stage"
    Write-Host 'Do not delete the database or config to retry. Keep .local/config.psd1 if it exists; it contains the generated account credentials needed for recovery.'
    throw
} finally {
    if (Test-Path -LiteralPath $AdminOptions) { Remove-Item -LiteralPath $AdminOptions }
    $report.FinishedAt = (Get-Date).ToString('o')
    $report | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $setupDirectory 'result.json') -Encoding UTF8
}
