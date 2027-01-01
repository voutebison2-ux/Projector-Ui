[CmdletBinding()]
param(
    [string]$Serial,
    [switch]$Apply,
    [switch]$EnableWifiAdb,
    [switch]$SetLauncher,
    [double]$AnimationScale = 0.5,
    [string[]]$DisablePackages = @(),
    [string[]]$RestorePackages = @()
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

$target = Resolve-AdbTarget -Serial $Serial
$modeLabel = if ($Apply) { 'APPLY' } else { 'DRY-RUN' }
Write-Host "Optimize Projector [$modeLabel] on '$target'" -ForegroundColor Cyan

$scaleText = $AnimationScale.ToString([System.Globalization.CultureInfo]::InvariantCulture)
$commands = @()

$commands += ,@{ Desc = "Set window_animation_scale = $scaleText"; Args = @('shell', 'settings', 'put', 'global', 'window_animation_scale', $scaleText) }
$commands += ,@{ Desc = "Set transition_animation_scale = $scaleText"; Args = @('shell', 'settings', 'put', 'global', 'transition_animation_scale', $scaleText) }
$commands += ,@{ Desc = "Set animator_duration_scale = $scaleText"; Args = @('shell', 'settings', 'put', 'global', 'animator_duration_scale', $scaleText) }

foreach ($pkg in $DisablePackages) {
    if (-not [string]::IsNullOrWhiteSpace($pkg)) {
        $commands += ,@{ Desc = "Disable package (reversible): $pkg"; Args = @('shell', 'pm', 'disable-user', '--user', '0', $pkg) }
    }
}

foreach ($pkg in $RestorePackages) {
    if (-not [string]::IsNullOrWhiteSpace($pkg)) {
        $commands += ,@{ Desc = "Restore package: $pkg"; Args = @('shell', 'pm', 'enable', $pkg) }
    }
}

if ($SetLauncher) {
    $commands += ,@{ Desc = 'Set Projector Launcher as default Home'; Args = @('shell', 'cmd', 'package', 'set-home-activity', 'com.projector.launcher/.ui.MainActivity') }
}

foreach ($item in $commands) {
    $adbLine = "adb -s $target $($item.Args -join ' ')"
    if ($Apply) {
        Write-Host "[RUN] $($item.Desc)" -ForegroundColor Yellow
        $out = Invoke-Adb -Serial $target -AdbArgs $item.Args
        if ($out) {
            Write-Host "      $($out -join ' ')"
        }
    } else {
        Write-Host "[DRY] $($item.Desc)"
        Write-Host "      $adbLine" -ForegroundColor DarkGray
    }
}

if ($EnableWifiAdb) {
    if ($Apply) {
        Write-Host '[RUN] Enable ADB over Wi-Fi (tcpip 5555)' -ForegroundColor Yellow
        Invoke-Adb -Serial $target -AdbArgs @('tcpip', '5555') | Out-Null
        $ipOut = (Invoke-Adb -Serial $target -AdbArgs @('shell', 'ip', '-f', 'inet', 'addr', 'show', 'wlan0') | Out-String)
        if ($ipOut -match 'inet\s+(\d+\.\d+\.\d+\.\d+)/') {
            $ip = $Matches[1]
            Write-Host "Wi-Fi ADB ready. Unplug USB (to use your mouse) and run:" -ForegroundColor Green
            Write-Host "  adb connect ${ip}:5555" -ForegroundColor Green
        } else {
            Write-Host "tcpip 5555 enabled, but could not detect wlan0 IPv4 address. Check projector Wi-Fi settings." -ForegroundColor Yellow
        }
    } else {
        Write-Host '[DRY] Enable ADB over Wi-Fi (tcpip 5555)'
        Write-Host "      adb -s $target tcpip 5555" -ForegroundColor DarkGray
        Write-Host "      adb -s $target shell ip -f inet addr show wlan0" -ForegroundColor DarkGray
    }
}

if (-not $Apply) {
    Write-Host ""
    Write-Host "Dry-run complete. Re-run with -Apply to execute these changes." -ForegroundColor Cyan
}
