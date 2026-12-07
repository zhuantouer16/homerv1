# Run from PowerShell: powershell -ExecutionPolicy Bypass -File .\tools\build-apk-windows.ps1
# Requires Android Studio with Android SDK Platform 35 + internet for Gradle/ML Kit dependencies.
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
if (-not (Test-Path (Join-Path $sdk 'platforms\android-35\android.jar'))) { throw 'Missing Android SDK Platform 35. Install it in Android Studio > SDK Manager.' }
$env:ANDROID_HOME = $sdk
if (-not $env:JAVA_HOME) {
    $jbr = Join-Path $env:ProgramFiles 'Android\Android Studio\jbr'
    if (Test-Path (Join-Path $jbr 'bin\java.exe')) { $env:JAVA_HOME = $jbr }
}
$gradleDir=Join-Path $root '.gradle-downloaded'
$exe=Join-Path $gradleDir 'gradle-8.10.2\bin\gradle.bat'
if(-not (Test-Path $exe)) {
    New-Item -ItemType Directory -Force -Path $gradleDir | Out-Null
    $zip=Join-Path $gradleDir 'gradle-8.10.2-bin.zip'
    Write-Host 'Downloading Gradle 8.10.2...' -ForegroundColor Cyan
    Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-8.10.2-bin.zip' -OutFile $zip
    Expand-Archive -Path $zip -DestinationPath $gradleDir -Force
    Remove-Item $zip
}
Push-Location $root
try { & $exe --no-daemon ':app:assembleDebug'; if ($LASTEXITCODE -ne 0) { throw "Gradle exit code $LASTEXITCODE" } }
finally { Pop-Location }
Write-Host "APK: $root\app\build\outputs\apk\debug\app-debug.apk" -ForegroundColor Green
