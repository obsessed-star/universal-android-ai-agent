$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    & .\gradlew.bat assembleDebug testDebugUnitTest lintDebug --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build or validation failed' }
    New-Item -ItemType Directory -Force dist | Out-Null
    Copy-Item -LiteralPath 'app\build\outputs\apk\debug\app-debug.apk' -Destination 'dist\UniversalAndroidAgent-debug.apk'
    Get-FileHash -Algorithm SHA256 -LiteralPath 'dist\UniversalAndroidAgent-debug.apk'
} finally { Pop-Location }
