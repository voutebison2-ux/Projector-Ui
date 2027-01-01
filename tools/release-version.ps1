[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('Fix', 'Release', 'Big')]
    [string]$Bump,
    [switch]$OwnerConfirmBig,
    [switch]$PublishGitHub
)

$ErrorActionPreference = 'Stop'

# Owner-only guard for Big updates (Big.Release.Fix)
if ($Bump -eq 'Big' -and -not $OwnerConfirmBig) {
    throw "Big updates are restricted to the repository owner. Re-run with -OwnerConfirmBig to confirm a Big version bump."
}

$repoRoot = Split-Path -Parent $PSScriptRoot
$gradleFile = Join-Path $repoRoot 'android\app\build.gradle.kts'
$content = Get-Content -Path $gradleFile -Raw

if ($content -notmatch 'versionCode\s*=\s*(\d+)') {
    throw "Could not find versionCode in '$gradleFile'."
}
$code = [int]$Matches[1]

if ($content -notmatch 'versionName\s*=\s*"(\d+)\.(\d+)\.(\d+)"') {
    throw "Could not parse Big.Release.Fix versionName in '$gradleFile'."
}
$big = [int]$Matches[1]
$rel = [int]$Matches[2]
$fix = [int]$Matches[3]

switch ($Bump) {
    'Big'     { $big += 1; $rel = 0; $fix = 0 }
    'Release' { $rel += 1; $fix = 0 }
    'Fix'     { $fix += 1 }
}

$newCode = $code + 1
$newVersion = ('{0}.{1:D2}.{2:D3}' -f $big, $rel, $fix)
$tag = "v$newVersion"

Write-Host "Bumping version: $($Matches[1]).$($Matches[2]).$($Matches[3]) (code $code) -> $newVersion (code $newCode)" -ForegroundColor Cyan

$updated = $content -replace 'versionCode\s*=\s*\d+', "versionCode = $newCode"
$updated = $updated -replace 'versionName\s*=\s*"\d+\.\d+\.\d+"', "versionName = `"$newVersion`""
Set-Content -Path $gradleFile -Value $updated -Encoding UTF8 -NoNewline

# Build compact release APK
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
& (Join-Path $repoRoot 'android\gradlew.bat') -p (Join-Path $repoRoot 'android') :app:assembleRelease
if ($LASTEXITCODE -ne 0) {
    throw "Release build failed with exit code $LASTEXITCODE."
}

$apkPath = Join-Path $repoRoot 'android\app\build\outputs\apk\release\app-release.apk'
$sha = (Get-FileHash -Path $apkPath -Algorithm SHA256).Hash.ToLowerInvariant()
Write-Host "Built $tag -> $apkPath" -ForegroundColor Green
Write-Host "SHA256: $sha" -ForegroundColor DarkGray

if ($PublishGitHub) {
    $gh = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $gh) {
        throw "GitHub CLI ('gh') not found in PATH. Install gh or upload '$apkPath' manually under tag '$tag' with 'sha256: $sha' in notes."
    }

    $notes = "PIC Projector Launcher $tag`nsha256: $sha`n`nVersioning: Big.Release.Fix (keeps current + last 2 rollback versions)."
    & $gh.Source release create $tag $apkPath --title "PIC $tag" --notes $notes
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to create GitHub release '$tag'."
    }

    # Prune releases so strictly current + last 2 versions (3 total) remain on GitHub.
    $raw = & $gh.Source release list --limit 20 --json tagName,createdAt
    $releases = $raw | ConvertFrom-Json
    if ($releases.Count -gt 3) {
        $toDelete = $releases | Select-Object -Skip 3
        foreach ($old in $toDelete) {
            Write-Host "Pruning old release beyond 2-version rollback window: $($old.tagName)" -ForegroundColor Yellow
            & $gh.Source release delete $old.tagName --yes --cleanup-tag
        }
    }
    Write-Host "Published $tag and pruned GitHub to current + last 2 rollback versions." -ForegroundColor Green
} else {
    Write-Host "Dry publish complete. Pass -PublishGitHub to upload to GitHub and prune older releases (keeps current + last 2)." -ForegroundColor Cyan
}
