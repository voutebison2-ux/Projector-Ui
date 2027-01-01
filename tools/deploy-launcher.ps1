[CmdletBinding()]
param(
    [string]$Serial,
    [switch]$Release,
    [switch]$BuildOnly
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

$repoRoot = Split-Path -Parent $PSScriptRoot
$androidDir = Join-Path $repoRoot 'android'
$gradlew = Join-Path $androidDir 'gradlew.bat'

if ($Release) {
    $gradleTask = ':app:assembleRelease'
    $apkPath = Join-Path $androidDir 'app\build\outputs\apk\release\app-release.apk'
    $variant = 'RELEASE (R8 compact)'
} else {
    $gradleTask = ':app:assembleDebug'
    $apkPath = Join-Path $androidDir 'app\build\outputs\apk\debug\app-debug.apk'
    $variant = 'DEBUG'
}

if (-not (Test-Path $gradlew)) {
    throw "Gradle wrapper not found at '$gradlew'."
}

$env:JAVA_HOME = Get-ProjectorJavaHome
Write-Host "Using JAVA_HOME: $env:JAVA_HOME" -ForegroundColor DarkGray
Write-Host "Building $variant APK ($gradleTask)..." -ForegroundColor Cyan

& $gradlew -p $androidDir $gradleTask
if ($LASTEXITCODE -ne 0) {
    throw "Gradle build failed with exit code $LASTEXITCODE."
}

if (-not (Test-Path $apkPath)) {
    throw "Build succeeded, but APK not found at '$apkPath'."
}

$apkSizeKb = [math]::Round((Get-Item $apkPath).Length / 1KB, 1)
Write-Host "Built APK: $apkPath ($apkSizeKb KB)" -ForegroundColor Green

if ($BuildOnly) {
    Write-Host "Build-only mode complete."
    return
}

$target = Resolve-AdbTarget -Serial $Serial
Write-Host "Installing APK onto '$target'..." -ForegroundColor Cyan
Invoke-Adb -Serial $target -AdbArgs @('install', '-r', $apkPath) | Write-Host

Write-Host "Setting PIC as direct-boot default Home launcher..." -ForegroundColor Cyan
try {
    Invoke-Adb -Serial $target -AdbArgs @('shell', 'settings', 'put', 'global', 'device_provisioned', '1') | Out-Null
    Invoke-Adb -Serial $target -AdbArgs @('shell', 'settings', 'put', 'secure', 'user_setup_complete', '1') | Out-Null
    Invoke-Adb -Serial $target -AdbArgs @('shell', 'settings', 'put', 'secure', 'tv_user_setup_complete', '1') | Out-Null
    Invoke-Adb -Serial $target -AdbArgs @('shell', 'cmd', 'package', 'set-home-activity', 'com.projector.launcher/.ui.MainActivity') | Write-Host
} catch {
    Write-Host "[WARN] Could not auto-set default launcher via cmd package; set manually in Settings -> Display & Lock." -ForegroundColor Yellow
}

foreach ($stockLauncher in @('com.google.android.tvlauncher', 'com.google.android.apps.tv.launcherx', 'com.android.tv.launcher')) {
    try {
        Invoke-Adb -Serial $target -AdbArgs @('shell', 'pm', 'disable-user', '--user', '0', $stockLauncher) | Out-Null
        Write-Host "Disabled stock launcher (reversible): $stockLauncher" -ForegroundColor DarkGray
    } catch {
        # Not installed on this device/emulator.
    }
}

Write-Host "Launching com.projector.launcher/.ui.MainActivity..." -ForegroundColor Cyan
Invoke-Adb -Serial $target -AdbArgs @('shell', 'am', 'start', '-S', '-n', 'com.projector.launcher/.ui.MainActivity') | Write-Host
Write-Host "Deploy complete." -ForegroundColor Green
