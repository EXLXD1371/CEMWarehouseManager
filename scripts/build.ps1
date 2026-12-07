. "$PSScriptRoot/common.ps1"
Push-Location (Join-Path $ProjectRoot 'frontend')
try {
    & npm.cmd ci
    Assert-Exit 'npm ci'
    & npm.cmd run lint
    Assert-Exit 'Frontend lint'
    & npm.cmd test
    Assert-Exit 'Frontend tests'
    & npm.cmd run build
    Assert-Exit 'Frontend build'
} finally { Pop-Location }
Push-Location (Join-Path $ProjectRoot 'backend')
try {
    & ./mvnw.cmd clean package
    Assert-Exit 'Backend package'
} finally { Pop-Location }
Write-Host 'Built backend/target/warehouse-manager-1.0.0-SNAPSHOT.jar (includes frontend).'
