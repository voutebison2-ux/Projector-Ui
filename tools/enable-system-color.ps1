# Applies PIC's color calibration to every app, not just the launcher. Needs a projector with root.
# Run again after each projector restart, unless the launcher gets root by itself.
[CmdletBinding()]
param(
    [string]$Serial,
    [switch]$Stop
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')
# adb prints progress on stderr, which 'Stop' would treat as a failure. Invoke-Adb checks exit codes.
$ErrorActionPreference = 'Continue'

$target = Resolve-AdbTarget -Serial $Serial
$helper = Join-Path (Split-Path -Parent $PSScriptRoot) 'android\app\src\main\assets\pic_color_helper.sh'
$remote = '/data/local/tmp/pic_color_helper.sh'
$filesDir = '/data/user/0/com.projector.launcher/files'

function Get-ShellText {
    param([string]$Command)
    # A missing su or a refused command is an expected answer here, not a script error.
    return (Invoke-Adb -Serial $target -AdbArgs @('shell', "$Command 2>/dev/null; true") | Out-String).Trim()
}

function Find-RootPrefix {
    if ((Get-ShellText 'id -u') -eq '0') { return 'sh -c' }
    if ((Get-ShellText 'su 0 id -u') -eq '0') { return 'su 0 sh -c' }
    if ((Get-ShellText "su -c 'id -u'") -eq '0') { return 'su -c' }
    return $null
}

$root = Find-RootPrefix
if (-not $root) {
    Write-Host 'Asking the projector for root (adb root)...' -ForegroundColor Cyan
    try { Invoke-Adb -Serial $target -AdbArgs @('root') | Out-Null } catch { Write-Verbose $_.Exception.Message }
    Start-Sleep -Seconds 2
    Invoke-Adb -Serial $target -AdbArgs @('wait-for-device') | Out-Null
    $root = Find-RootPrefix
}
if (-not $root) {
    Write-Host 'This projector does not allow root, so Android blocks color changes in other apps.' -ForegroundColor Yellow
    Write-Host 'The launcher itself stays calibrated. For other apps, enter the RGB values from'
    Write-Host 'Settings > Picture & Color into the projector''s own picture menu, if it has one.'
    exit 1
}

if ($Stop) {
    Invoke-Adb -Serial $target -AdbArgs @('shell', "$root 'rm -f $filesDir/color_owner $filesDir/color_status; service call SurfaceFlinger 1015 i32 0'") | Out-Null
    Write-Host 'System-wide color is off.' -ForegroundColor Green
    return
}

if ((Get-ShellText "$root 'ls -d $filesDir'") -ne $filesDir) {
    throw 'Open the launcher on the projector once, then run this again.'
}

Invoke-Adb -Serial $target -AdbArgs @('push', $helper, $remote) | Out-Null
Invoke-Adb -Serial $target -AdbArgs @('shell', "$root 'rm -f $filesDir/color_status; nohup setsid sh $remote $filesDir >/dev/null 2>&1 &'") | Out-Null

$status = ''
foreach ($i in 1..8) {
    Start-Sleep -Seconds 1
    $status = Get-ShellText "$root 'cat $filesDir/color_status'"
    if ($status -and $status -ne 'wait') { break }
}
if ($status -eq 'ok') {
    Write-Host 'Color calibration now applies to all apps.' -ForegroundColor Green
} else {
    throw "The projector did not accept the color change (status: '$status')."
}
