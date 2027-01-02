param(
    [ValidateSet("prompt", "fix", "release", "big", "keep", "custom")]
    [string]$Mode = "prompt",
    [string]$CustomVersion = "",
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $PSScriptRoot
$GradlePath = Join-Path $Root "android\app\build.gradle.kts"

if (-not (Test-Path $GradlePath)) {
    throw "Gradle file not found at '$GradlePath'."
}

$Content = [System.IO.File]::ReadAllText($GradlePath)

$CodeMatch = [regex]::Match($Content, '(?m)^(\s*versionCode\s*=\s*)(\d+)(\s*\r?)$')
$NameMatch = [regex]::Match($Content, '(?m)^(\s*versionName\s*=\s*")(\d+)\.(\d+)\.(\d+)("\s*\r?)$')

if (-not $CodeMatch.Success) {
    throw "Could not find numeric versionCode in '$GradlePath'."
}
if (-not $NameMatch.Success) {
    throw "Could not find Big.Release.Fix versionName in '$GradlePath'."
}

$CurCode = [int]$CodeMatch.Groups[2].Value
$Big = [int]$NameMatch.Groups[2].Value
$Rel = [int]$NameMatch.Groups[3].Value
$Fix = [int]$NameMatch.Groups[4].Value
$CurName = "$Big.$($Rel.ToString('00')).$($Fix.ToString('000'))"

$FixName = "$Big.$($Rel.ToString('00')).$(($Fix + 1).ToString('000'))"
$RelName = "$Big.$(($Rel + 1).ToString('00')).000"
$BigName = "$($Big + 1).00.000"
$NextCode = $CurCode + 1

$Selected = $Mode
if ($Selected -eq "prompt") {
    Write-Host "Current version: v$CurName (versionCode $CurCode)"
    Write-Host "  [1] Fix     -> v$FixName (versionCode $NextCode)  [default]"
    Write-Host "  [2] Release -> v$RelName (versionCode $NextCode)"
    Write-Host "  [3] Big     -> v$BigName (versionCode $NextCode)"
    Write-Host "  [4] Keep    -> v$CurName (versionCode $CurCode)  [overwrites existing release tag]"
    Write-Host "  [5] Custom  -> enter your own version (e.g. 2.02.000 or 2.2.1)"
    $choice = Read-Host "Choose bump [1-5, Enter=1]"
    switch ($choice.Trim()) {
        ""  { $Selected = "fix" }
        "1" { $Selected = "fix" }
        "2" { $Selected = "release" }
        "3" { $Selected = "big" }
        "4" { $Selected = "keep" }
        "5" { $Selected = "custom" }
        default { throw "Invalid choice '$choice'. Expected 1, 2, 3, 4, or 5." }
    }
}

switch ($Selected) {
    "fix"     { $NewName = $FixName; $NewCode = $NextCode }
    "release" { $NewName = $RelName; $NewCode = $NextCode }
    "big"     { $NewName = $BigName; $NewCode = $NextCode }
    "keep"    { $NewName = $CurName; $NewCode = $CurCode }
    "custom"  {
        $rawCustom = if ([string]::IsNullOrWhiteSpace($CustomVersion)) {
            Read-Host "Enter custom version (Big.Release.Fix, e.g. 2.02.000)"
        } else {
            $CustomVersion
        }
        $normalized = $rawCustom.Trim() -replace '^[vV]', ''
        $cm = [regex]::Match($normalized, '^(\d+)\.(\d+)(?:\.(\d+))?$')
        if (-not $cm.Success) {
            throw "Invalid custom version '$rawCustom'. Use Big.Release.Fix (e.g. 2.02.000 or 2.2.1)."
        }
        $cBig = [int]$cm.Groups[1].Value
        $cRel = [int]$cm.Groups[2].Value
        $cFix = if ($cm.Groups[3].Success) { [int]$cm.Groups[3].Value } else { 0 }
        $NewName = "$cBig.$($cRel.ToString('00')).$($cFix.ToString('000'))"
        $NewCode = if ($NewName -eq $CurName) { $CurCode } else { $NextCode }
    }
}

if ($DryRun) {
    Write-Output "=== DRY RUN (no file modified) ==="
    Write-Output "Mode    : $Selected"
    Write-Output "Current : v$CurName (versionCode $CurCode)"
    Write-Output "Next    : v$NewName (versionCode $NewCode)"
    exit 0
}

if ($Selected -eq "keep") {
    Write-Output "Keeping version v$CurName (versionCode $CurCode)."
    exit 0
}

$Updated = [regex]::Replace(
    $Content,
    '(?m)^(\s*versionCode\s*=\s*)(\d+)(\s*\r?)$',
    "`${1}$NewCode`${3}",
    1
)
$Updated = [regex]::Replace(
    $Updated,
    '(?m)^(\s*versionName\s*=\s*")(\d+)\.(\d+)\.(\d+)("\s*\r?)$',
    "`${1}$NewName`${5}",
    1
)

$Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllText($GradlePath, $Updated, $Utf8NoBom)

Write-Output "Bumped version: v$CurName (code $CurCode) -> v$NewName (code $NewCode)"
