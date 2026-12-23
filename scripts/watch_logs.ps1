param(
    [string]$DeviceId = "",
    [switch]$Clear
)

$adb = "D:\Android\Sdk\platform-tools\adb.exe"
$devs = @(& $adb devices | Select-String -Pattern "^\S+\s+device$" | ForEach-Object { ($_ -split "\s+")[0] })

if ($DeviceId) {
    $target = $DeviceId
} elseif ($devs.Count -gt 0) {
    $usbDev = $devs | Where-Object { $_ -notmatch ":" } | Select-Object -First 1
    $target = if ($usbDev) { $usbDev } else { $devs[0] }
} else {
    Write-Host "Tidak ada HP yang terhubung di ADB. Hubungkan USB atau Wireless ADB dulu." -ForegroundColor Red
    exit 1
}

if ($Clear) {
    & $adb -s $target logcat -c
}

Write-Host "==========================================================" -ForegroundColor Green
Write-Host " Live Log Aktivitas RakLens ($target)" -ForegroundColor Green
Write-Host " Ketuk layar di HP atau scrcpy - log muncul real-time." -ForegroundColor DarkGray
Write-Host " Tekan Ctrl+C untuk berhenti." -ForegroundColor DarkGray
Write-Host "==========================================================" -ForegroundColor Green

& $adb -s $target logcat -v time `
    RakLensFlow:I `
    RakLensViewModel:D `
    RakLensCamera:D `
    InAppShelfCamera:D `
    ShelfScannerRepo:D `
    OnDeviceShelfMl:D `
    AndroidRuntime:E `
    *:S
