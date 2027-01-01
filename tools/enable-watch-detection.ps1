# Lets the launcher see when a movie or episode ends in another app, for projectors whose settings hide this.
[CmdletBinding()]
param(
    [string]$Serial,
    [switch]$Disable
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

$target = Resolve-AdbTarget -Serial $Serial
$action = if ($Disable) { 'disallow_listener' } else { 'allow_listener' }
$service = 'com.projector.launcher/com.projector.launcher.core.recs.WatchListenerService'
Invoke-Adb -Serial $target -AdbArgs @('shell', 'cmd', 'notification', $action, $service) | Out-Null

# Android saves the setting a moment after it answers.
$wanted = -not $Disable.IsPresent
foreach ($i in 1..10) {
    $enabled = (Invoke-Adb -Serial $target -AdbArgs @('shell', 'settings', 'get', 'secure', 'enabled_notification_listeners') | Out-String)
    $isOn = $enabled -match 'WatchListenerService'
    if ($isOn -eq $wanted) { break }
    Start-Sleep -Milliseconds 500
}
if ($isOn -ne $wanted) { throw 'The projector did not accept the change.' }
Write-Host "Watch detection is $(if ($isOn) { 'on' } else { 'off' })." -ForegroundColor Green
