<#
.SYNOPSIS
  Builds the RustPanel Android APK using portable JDK 17 and lightweight Android SDK in D:\DevTools.
#>
param(
    [switch]$Release,
    [string]$JdkDir = "D:\DevTools\jdk-17",
    [string]$SdkDir = "D:\DevTools\android-sdk",
    [string]$GradleHome = "D:\DevTools\gradle-home",
    [string]$AndroidUserHome = "D:\DevTools\android-user"
)

$ErrorActionPreference = "Stop"

if (-not (Test-Path (Join-Path $JdkDir "bin\java.exe"))) {
    throw "JDK 17 not found at $JdkDir. Run .\scripts\setup-android-sdk.ps1 first."
}
if (-not (Test-Path (Join-Path $SdkDir "platforms\android-35"))) {
    throw "Android SDK Platform 35 not found at $SdkDir. Run .\scripts\setup-android-sdk.ps1 first."
}

$env:JAVA_HOME = $JdkDir
$env:ANDROID_HOME = $SdkDir
$env:ANDROID_SDK_ROOT = $SdkDir
$env:GRADLE_USER_HOME = $GradleHome
$env:ANDROID_USER_HOME = $AndroidUserHome
$env:TEMP = "D:\DevTools\_tmp"
$env:TMP = "D:\DevTools\_tmp"
New-Item -ItemType Directory -Force $GradleHome, $AndroidUserHome, "D:\DevTools\_tmp" | Out-Null
$env:PATH = "$JdkDir\bin;$SdkDir\platform-tools;$env:PATH"

$repoRoot = Split-Path $PSScriptRoot -Parent
$androidDir = Join-Path $repoRoot "android"
$task = if ($Release) { "assembleRelease" } else { "assembleDebug" }

Push-Location $androidDir
try {
    & .\gradlew.bat $task --no-daemon
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE" }
} finally {
    Pop-Location
}

$apkDir = if ($Release) { "release" } else { "debug" }
$apk = Get-ChildItem (Join-Path $androidDir "app\build\outputs\apk\$apkDir\*.apk") | Select-Object -First 1
if ($apk) {
    $sizeMb = [math]::Round($apk.Length / 1MB, 2)
    Write-Host ""
    Write-Host "OK APK built: $($apk.FullName) ($sizeMb MB)" -ForegroundColor Green
    Write-Host "Install to connected USB phone:"
    Write-Host "  & `"$SdkDir\platform-tools\adb.exe`" install -r `"$($apk.FullName)`""
}
