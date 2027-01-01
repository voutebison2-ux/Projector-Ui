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

Write-Host "Setting PIC as default Home launcher..." -ForegroundColor Cyan
try {
    Invoke-Adb -Serial $target -AdbArgs @('shell', 'cmd', 'package', 'set-home-activity', 'com.projector.launcher/.ui.MainActivity') | Write-Host
} catch {
    Write-Host "[WARN] Could not auto-set default launcher via cmd package; set manually in Settings -> Display & Lock." -ForegroundColor Yellow
}

Write-Host "Launching com.projector.launcher/.ui.MainActivity..." -ForegroundColor Cyan
Invoke-Adb -Serial $target -AdbArgs @('shell', 'am', 'start', '-n', 'com.projector.launcher/.ui.MainActivity') | Write-Host
Write-Host "Deploy complete." -ForegroundColor Green
