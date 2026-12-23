param(
    [string]$DeviceId = "",
    [switch]$Online,
    [switch]$WithTests
)

$ErrorActionPreference = "Stop"
$env:JAVA_HOME = "D:\AndroidStudio\jbr"
$gradle = "D:\Android\gradle-9.3.1\bin\gradle.bat"
$adb = "D:\Android\Sdk\platform-tools\adb.exe"

$sw = [System.Diagnostics.Stopwatch]::StartNew()

$gradleArgs = @()
if ($WithTests) {
    $gradleArgs += ":app:testDebugUnitTest"
}
$gradleArgs += ":app:assembleDebug"
$gradleArgs += "-PdevAbi=arm64-v8a"

if (-not $Online) {
    Write-Host "[RakLens FastDeploy] Building debug APK (arm64-v8a, offline cache)..." -ForegroundColor Green
    & $gradle @gradleArgs "--offline"
    if ($LASTEXITCODE -ne 0) {
        Write-Host "[RakLens FastDeploy] Offline cache miss, retrying online..." -ForegroundColor Yellow
        & $gradle @gradleArgs
    }
} else {
    Write-Host "[RakLens FastDeploy] Building debug APK (arm64-v8a, online)..." -ForegroundColor Green
    & $gradle @gradleArgs
}

if ($LASTEXITCODE -ne 0) {
    exit $LASTEXITCODE
}

$apkPath = Join-Path $PSScriptRoot "..\app\build\outputs\apk\debug\app-debug.apk"
if (-not (Test-Path $apkPath)) {
    Write-Error "APK not found at $apkPath"
    exit 1
}

$targets = @()
if ($DeviceId) {
    $targets = @($DeviceId)
} else {
    $targets = @(& $adb devices | Select-String -Pattern "^\S+\s+device$" | ForEach-Object { ($_ -split "\s+")[0] })
}

if ($targets.Count -eq 0) {
    Write-Host "[RakLens FastDeploy] Build succeeded in $([math]::Round($sw.Elapsed.TotalSeconds, 1))s (no ADB device connected)." -ForegroundColor Yellow
    exit 0
}

foreach ($d in $targets) {
    Write-Host "[RakLens FastDeploy] Installing & launching on $d..." -ForegroundColor Cyan
    & $adb -s $d install -r $apkPath
    & $adb -s $d shell am force-stop "com.aistudio.raklens.xqvmkp"
    & $adb -s $d shell am start -n "com.aistudio.raklens.xqvmkp/com.example.MainActivity" | Out-Null
}

$sw.Stop()
Write-Host "[RakLens FastDeploy] Done in $([math]::Round($sw.Elapsed.TotalSeconds, 1))s!" -ForegroundColor Green
