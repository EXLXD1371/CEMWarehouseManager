param([ValidateSet('Backend', 'Frontend')][string]$Component)
. "$PSScriptRoot/common.ps1"
if ($Component -eq 'Backend') {
    Assert-DatabaseConfig
    $env:SERVER_PORT = $env:BACKEND_PORT
    $env:SERVER_ADDRESS = '127.0.0.1'
    Set-Location (Join-Path $ProjectRoot 'backend')
    & ./mvnw.cmd spring-boot:run
    Assert-Exit 'Backend'
} else {
    $env:API_TARGET = "http://127.0.0.1:$env:BACKEND_PORT"
    Set-Location (Join-Path $ProjectRoot 'frontend')
    & npm.cmd run dev
    Assert-Exit 'Frontend'
}
