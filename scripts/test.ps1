param([switch]$WithDatabase, [switch]$WithBrowser)
. "$PSScriptRoot/common.ps1"
if ($WithDatabase) {
    if (-not $env:TEST_DB_URL -or $env:TEST_DB_URL -notmatch '/[A-Za-z0-9_]+_test(\?|$)') { throw 'Configure a separate TEST_DB_URL ending in _test.' }
} else { $env:TEST_DB_URL = '' }
Push-Location (Join-Path $ProjectRoot 'backend')
try { & ./mvnw.cmd test; Assert-Exit 'Backend tests' } finally { Pop-Location }
Push-Location (Join-Path $ProjectRoot 'frontend')
try {
    & npm.cmd run lint; Assert-Exit 'Lint'
    & npm.cmd test; Assert-Exit 'Frontend tests'
    & npm.cmd run build; Assert-Exit 'Frontend build'
    if ($WithBrowser) { & npm.cmd run test:e2e; Assert-Exit 'Browser tests' }
} finally { Pop-Location }
