[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Path,
    [string]$Serial
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

if (-not (Test-Path $Path)) {
    throw "Media path not found: '$Path'"
}

$target = Resolve-AdbTarget -Serial $Serial
$remoteDir = '/sdcard/Android/data/com.projector.launcher/files/wallpapers'
$extensions = @('.jpg', '.jpeg', '.png', '.webp', '.gif', '.mp4', '.webm', '.mkv')

$item = Get-Item $Path
$files = if ($item.PSIsContainer) {
    @(Get-ChildItem -Path $item.FullName -File | Where-Object { $extensions -contains $_.Extension.ToLowerInvariant() } | Sort-Object Name)
} else {
    if ($extensions -notcontains $item.Extension.ToLowerInvariant()) {
        throw "Unsupported media format '$($item.Extension)'. Use .jpg, .jpeg, .png, .webp, .gif, .mp4, .webm, or .mkv."
    }
    @($item)
}

if ($files.Count -eq 0) {
    throw "No supported wallpaper files found at '$Path'."
}

Invoke-Adb -Serial $target -AdbArgs @('shell', 'mkdir', '-p', $remoteDir) | Out-Null

# When syncing a folder, clear previously pushed files so deleted wallpapers don't linger on device.
if ($item.PSIsContainer) {
    Invoke-Adb -Serial $target -AdbArgs @('shell', "rm -f $remoteDir/*") | Out-Null
}

$lastFileName = $null
$pushedCount = 0
foreach ($file in $files) {
    $remotePath = "$remoteDir/$($file.Name)"
    Write-Host "Pushing [$($pushedCount + 1)/$($files.Count)] $($file.Name) -> $remotePath" -ForegroundColor Cyan
    Invoke-Adb -Serial $target -AdbArgs @('push', $file.FullName, $remotePath) | Out-Null
    $lastFileName = $file.Name
    $pushedCount++
}

# Quote filename safely inside remote shell command so spaces (e.g. "Wallpaper 4k.jpeg") survive intact.
$escapedName = $lastFileName -replace "'", "'\\''"
Write-Host "Notifying Projector Launcher ($pushedCount file(s) synced; latest: '$lastFileName')..." -ForegroundColor Cyan
Invoke-Adb -Serial $target -AdbArgs @(
    'shell',
    "am broadcast -a com.projector.launcher.ACTION_WALLPAPER_UPDATED --es filename '$escapedName' -p com.projector.launcher"
) | Out-Null

Write-Host "Done! Synced $pushedCount wallpaper(s) to $remoteDir." -ForegroundColor Green
