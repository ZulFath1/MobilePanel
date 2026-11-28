<#
.SYNOPSIS
  Installs portable JDK 17 + lightweight Android Command-Line Tools (no Android Studio) into D:\DevTools.
#>
param(
    [string]$JdkDir = "D:\DevTools\jdk-17",
    [string]$SdkDir = "D:\DevTools\android-sdk",
    [string]$AndroidUserHome = "D:\DevTools\android-user"
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"
$env:ANDROID_USER_HOME = $AndroidUserHome

function Download-Fast([string]$Url, [string]$OutFile) {
    $curl = Get-Command curl.exe -ErrorAction SilentlyContinue
    if ($curl) {
        & $curl.Source -fSL --retry 3 --connect-timeout 20 -o $OutFile $Url
        if ($LASTEXITCODE -ne 0) { throw "curl failed ($LASTEXITCODE) for $Url" }
    } else {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12
        Invoke-WebRequest -UseBasicParsing -Uri $Url -OutFile $OutFile
    }
}

function Extract-Fast([string]$ZipPath, [string]$DestDir) {
    New-Item -ItemType Directory -Force $DestDir | Out-Null
    $tar = Get-Command tar.exe -ErrorAction SilentlyContinue
    if ($tar) {
        & $tar.Source -xf $ZipPath -C $DestDir
        if ($LASTEXITCODE -ne 0) { throw "tar failed ($LASTEXITCODE) extracting $ZipPath" }
    } else {
        Expand-Archive -LiteralPath $ZipPath -DestinationPath $DestDir -Force
    }
}

$tempRoot = Join-Path (Split-Path $SdkDir -Parent) "_tmp"
$temp = Join-Path $tempRoot ("rustpanel-sdk-" + [guid]::NewGuid().ToString("N").Substring(0, 8))
New-Item -ItemType Directory -Force $temp | Out-Null

try {
    # 1. Portable Temurin JDK 17 (isolated in D:\DevTools\jdk-17; does not alter system Java)
    $javaExe = Join-Path $JdkDir "bin\java.exe"
    if (-not (Test-Path $javaExe)) {
        Write-Host "==> Downloading portable Eclipse Temurin JDK 17..." -ForegroundColor Cyan
        $jdkZip = Join-Path $temp "temurin-jdk17.zip"
        $jdkUrl = "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse?project=jdk"
        Download-Fast $jdkUrl $jdkZip
        Write-Host "==> Extracting JDK 17..." -ForegroundColor Cyan
        $jdkExtract = Join-Path $temp "jdk"
        Extract-Fast $jdkZip $jdkExtract
        $inner = Get-ChildItem $jdkExtract -Directory | Select-Object -First 1
        if (-not $inner) { throw "Unexpected JDK archive layout." }
        New-Item -ItemType Directory -Force (Split-Path $JdkDir -Parent) | Out-Null
        if (Test-Path $JdkDir) { Remove-Item $JdkDir -Recurse -Force }
        Move-Item -LiteralPath $inner.FullName -Destination $JdkDir
        Write-Host "    OK JDK 17 installed at $JdkDir" -ForegroundColor Green
    } else {
        Write-Host "    OK JDK 17 already present at $JdkDir" -ForegroundColor Green
    }

    # 2. Android Command-Line Tools (official Google download)
    $sdkManager = Join-Path $SdkDir "cmdline-tools\latest\bin\sdkmanager.bat"
    if (-not (Test-Path $sdkManager)) {
        Write-Host "==> Downloading Android SDK Command-Line Tools from Google..." -ForegroundColor Cyan
        $toolsZip = Join-Path $temp "cmdline-tools.zip"
        $toolsUrl = "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip"
        Write-Host "    Source: $toolsUrl"
        Download-Fast $toolsUrl $toolsZip
        Write-Host "==> Extracting Command-Line Tools..." -ForegroundColor Cyan
        $toolsExtract = Join-Path $temp "cmdline"
        Extract-Fast $toolsZip $toolsExtract
        $srcDir = Join-Path $toolsExtract "cmdline-tools"
        if (-not (Test-Path $srcDir)) { throw "Unexpected commandlinetools archive layout." }
        $destParent = Join-Path $SdkDir "cmdline-tools"
        $destLatest = Join-Path $destParent "latest"
        New-Item -ItemType Directory -Force $destParent | Out-Null
        if (Test-Path $destLatest) { Remove-Item $destLatest -Recurse -Force }
        Move-Item -LiteralPath $srcDir -Destination $destLatest
        Write-Host "    OK Command-line tools installed at $destLatest" -ForegroundColor Green
    } else {
        Write-Host "    OK Command-line tools already present at $SdkDir" -ForegroundColor Green
    }

    # 3. Install minimal SDK packages (platform-tools/adb, android-35, build-tools 35.0.0)
    $env:JAVA_HOME = $JdkDir
    $env:ANDROID_HOME = $SdkDir
    $env:ANDROID_SDK_ROOT = $SdkDir
    $env:PATH = "$JdkDir\bin;$SdkDir\cmdline-tools\latest\bin;$SdkDir\platform-tools;$env:PATH"

    Write-Host "==> Accepting Android SDK licenses..." -ForegroundColor Cyan
    $yesFile = Join-Path $temp "yes.txt"
    Set-Content -LiteralPath $yesFile -Value (("y" * 1 + "`n") * 30) -Encoding ASCII
    cmd /c "`"$sdkManager`" --sdk_root=`"$SdkDir`" --licenses < `"$yesFile`"" | Out-Null

    Write-Host "==> Installing platform-tools (adb), platforms;android-35, build-tools;35.0.0..." -ForegroundColor Cyan
    & $sdkManager --sdk_root="$SdkDir" "platform-tools" "platforms;android-35" "build-tools;35.0.0"
    if ($LASTEXITCODE -ne 0) { throw "sdkmanager failed with exit code $LASTEXITCODE" }

    # 4. Write android/local.properties
    $repoRoot = Split-Path $PSScriptRoot -Parent
    $localProps = Join-Path $repoRoot "android\local.properties"
    $escapedSdk = $SdkDir.Replace("\", "\\").Replace(":", "\:")
    Set-Content -LiteralPath $localProps -Value "sdk.dir=$escapedSdk" -Encoding ASCII
    Write-Host "    OK Wrote $localProps" -ForegroundColor Green

    $adb = Join-Path $SdkDir "platform-tools\adb.exe"
    Write-Host "==> Done! adb is at: $adb" -ForegroundColor Green
} finally {
    Remove-Item $temp -Recurse -Force -ErrorAction SilentlyContinue
}
