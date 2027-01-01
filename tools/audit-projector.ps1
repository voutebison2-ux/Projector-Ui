[CmdletBinding()]
param(
    [string]$Serial
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

$target = Resolve-AdbTarget -Serial $Serial
Write-Host "Auditing projector '$target' (read-only)..." -ForegroundColor Cyan

function Get-Prop {
    param([string]$Name)
    $val = Invoke-Adb -Serial $target -AdbArgs @('shell', 'getprop', $Name)
    return ($val | Out-String).Trim()
}

$props = [ordered]@{
    serial       = $target
    timestamp    = (Get-Date).ToString('o')
    manufacturer = Get-Prop 'ro.product.manufacturer'
    brand        = Get-Prop 'ro.product.brand'
    model        = Get-Prop 'ro.product.model'
    platform     = Get-Prop 'ro.board.platform'
    android      = Get-Prop 'ro.build.version.release'
    sdk          = Get-Prop 'ro.build.version.sdk'
}

$memInfo = (Invoke-Adb -Serial $target -AdbArgs @('shell', 'free', '-m') | Out-String).Trim()
$diskInfo = (Invoke-Adb -Serial $target -AdbArgs @('shell', 'df', '-h', '/data') | Out-String).Trim()
$homeInfo = (Invoke-Adb -Serial $target -AdbArgs @('shell', 'cmd', 'package', 'resolve-activity', '--brief', '-c', 'android.intent.category.HOME', '-a', 'android.intent.action.MAIN') | Out-String).Trim()
$rawPackages = Invoke-Adb -Serial $target -AdbArgs @('shell', 'pm', 'list', 'packages', '-f')

$packages = @()
foreach ($line in $rawPackages) {
    $text = ($line | Out-String).Trim()
    if ($text -match '^package:(.*)=([^=]+)$') {
        $packages += [PSCustomObject]@{
            package = $Matches[2]
            apk     = $Matches[1]
        }
    }
}
$packages = $packages | Sort-Object package

$classified = [ordered]@{
    hdmi              = @()
    mirroring_airplay = @()
    keystone_display  = @()
    launchers         = @()
    bloat_candidates  = @()
}

foreach ($entry in $packages) {
    $p = $entry.package.ToLowerInvariant()
    if ($p -match 'hdmi|tvinput|atv|source') {
        $classified.hdmi += $entry.package
    }
    if ($p -match 'airplay|airscreen|airpin|eshare|transcreen|miracast|wfd|castreceiver|happycast|lebo') {
        $classified.mirroring_airplay += $entry.package
    }
    if ($p -match 'keystone|projector|trapezoid|focus|calibration|display') {
        $classified.keystone_display += $entry.package
    }
    if ($p -match 'launcher|home|tvlauncher') {
        $classified.launchers += $entry.package
    }
    if ($p -match 'adservice|ads|analytics|telemetry|promo|recommend|feedback|bugreport|printspooler|screensaver|dream|demo|retail|ota') {
        $classified.bloat_candidates += $entry.package
    }
}

$outputDir = Join-Path $PSScriptRoot 'audit-output'
if (-not (Test-Path $outputDir)) {
    New-Item -ItemType Directory -Path $outputDir | Out-Null
}

$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$jsonPath = Join-Path $outputDir "audit-$stamp.json"
$txtPath = Join-Path $outputDir "audit-$stamp.txt"

$report = [ordered]@{
    device     = $props
    home       = $homeInfo
    memory     = $memInfo
    storage    = $diskInfo
    classified = $classified
    packages   = $packages
}
$report | ConvertTo-Json -Depth 5 | Set-Content -Path $jsonPath -Encoding UTF8

$txtLines = @(
    "Projector Audit Report ($($props.timestamp))",
    "=========================================",
    "Serial       : $($props.serial)",
    "Brand / Mfr  : $($props.brand) / $($props.manufacturer)",
    "Model        : $($props.model)",
    "Platform     : $($props.platform)",
    "Android / SDK: $($props.android) (API $($props.sdk))",
    "",
    "Default Home Activity:",
    $homeInfo,
    "",
    "Memory (free -m):",
    $memInfo,
    "",
    "Storage (df -h /data):",
    $diskInfo,
    "",
    "HDMI Packages ($($classified.hdmi.Count)):",
    ($classified.hdmi -join "`n"),
    "",
    "Mirroring / AirPlay Packages ($($classified.mirroring_airplay.Count)):",
    ($classified.mirroring_airplay -join "`n"),
    "",
    "Keystone / Display Packages ($($classified.keystone_display.Count)):",
    ($classified.keystone_display -join "`n"),
    "",
    "Launcher Packages ($($classified.launchers.Count)):",
    ($classified.launchers -join "`n"),
    "",
    "Bloat Candidates ($($classified.bloat_candidates.Count)):",
    ($classified.bloat_candidates -join "`n"),
    "",
    "Total Installed Packages: $($packages.Count)"
)
$txtLines | Set-Content -Path $txtPath -Encoding UTF8

Write-Host ""
Write-Host "Device: $($props.brand) $($props.model) (platform: $($props.platform), Android $($props.android) / API $($props.sdk))" -ForegroundColor Green
Write-Host "Packages found: $($packages.Count)"
Write-Host "  HDMI candidates       : $($classified.hdmi.Count)"
Write-Host "  AirPlay/Mirror        : $($classified.mirroring_airplay.Count)"
Write-Host "  Keystone/Display      : $($classified.keystone_display.Count)"
Write-Host "  Launchers             : $($classified.launchers.Count)"
Write-Host "  Bloat candidates      : $($classified.bloat_candidates.Count)"
Write-Host "Saved report:"
Write-Host "  $txtPath"
Write-Host "  $jsonPath"
