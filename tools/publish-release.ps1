param(
    [Parameter(Mandatory = $true)]
    [string]$Version,
    [string]$Notes = "",
    [string]$Owner = "voutebison2-ux",
    [string]$Repo = "Projector-Ui",
    [int]$KeepReleases = 0,
    [switch]$DryRun
)

$ErrorActionPreference = "Stop"

$Root = Split-Path -Parent $PSScriptRoot
$Tag = "v$Version"
$ApkName = "PIC-$Tag.apk"
$ApkPath = Join-Path $Root "releases\$ApkName"

if (-not (Test-Path $ApkPath)) {
    throw "Release APK not found at '$ApkPath'. Run build.bat first."
}

$ApkInfo = Get-Item $ApkPath
$Sha256 = (Get-FileHash -Path $ApkPath -Algorithm SHA256).Hash.ToLowerInvariant()
$CleanNotes = if ([string]::IsNullOrWhiteSpace($Notes)) { "PIC $Tag release" } else { $Notes.Trim() }
$Body = "$CleanNotes`n`nSHA-256: $Sha256"
$ApiBase = "https://api.github.com/repos/$Owner/$Repo"

if ($DryRun) {
    Write-Output "=== DRY RUN (no network calls made) ==="
    Write-Output "Repository : $Owner/$Repo"
    Write-Output "Tag        : $Tag"
    Write-Output "Asset      : $ApkName ($($ApkInfo.Length) bytes)"
    Write-Output "SHA-256    : $Sha256"
    Write-Output "Keep Last  : $(if ($KeepReleases -le 0) { 'Unlimited (all releases kept)' } else { "$KeepReleases published releases" })"
    Write-Output "Endpoint   : $ApiBase/releases"
    Write-Output "Notes      : $CleanNotes"
    exit 0
}

function Get-GitHubToken {
    if (-not [string]::IsNullOrWhiteSpace($env:GITHUB_TOKEN)) {
        return $env:GITHUB_TOKEN.Trim()
    }
    try {
        $credInput = "protocol=https`nhost=github.com`n`n"
        $out = $credInput | git credential fill 2>$null
        foreach ($line in $out) {
            if ($line -match '^password=(.+)$') {
                $pw = $Matches[1].Trim()
                if (-not [string]::IsNullOrWhiteSpace($pw)) {
                    return $pw
                }
            }
        }
    } catch {
        # Fall through to prompt
    }
    $sec = Read-Host "Enter GitHub Personal Access Token (repo scope)" -AsSecureString
    $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($sec)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringAuto($ptr)
    } finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)
    }
}

$Token = Get-GitHubToken
if ([string]::IsNullOrWhiteSpace($Token)) {
    throw "No GitHub token provided."
}

$Headers = @{
    Authorization = "Bearer $Token"
    Accept        = "application/vnd.github+json"
    "User-Agent"  = "PIC-Release-Publisher"
}

[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12

$Existing = $null
try {
    $Existing = Invoke-RestMethod -Method GET -Uri "$ApiBase/releases/tags/$Tag" -Headers $Headers
} catch {
    $code = $_.Exception.Response.StatusCode.value__
    if ($code -ne 404) {
        throw
    }
}

$Payload = @{
    tag_name   = $Tag
    name       = "PIC $Tag"
    body       = $Body
    draft      = $false
    prerelease = $false
} | ConvertTo-Json -Compress

if ($Existing) {
    Write-Output "Updating existing GitHub release $Tag..."
    $Release = Invoke-RestMethod -Method PATCH -Uri "$ApiBase/releases/$($Existing.id)" -Headers $Headers -ContentType "application/json; charset=utf-8" -Body $Payload
} else {
    Write-Output "Creating GitHub release $Tag..."
    $Release = Invoke-RestMethod -Method POST -Uri "$ApiBase/releases" -Headers $Headers -ContentType "application/json; charset=utf-8" -Body $Payload
}

# Remove any previous asset with the same filename so we can replace cleanly
foreach ($asset in @($Release.assets)) {
    if ($asset.name -eq $ApkName) {
        Write-Output "Replacing existing asset $ApkName..."
        Invoke-RestMethod -Method DELETE -Uri "$ApiBase/releases/assets/$($asset.id)" -Headers $Headers | Out-Null
    }
}

$UploadBase = ($Release.upload_url -replace '\{\?.*\}$', '')
$UploadUri = "${UploadBase}?name=$([Uri]::EscapeDataString($ApkName))"
Write-Output "Uploading $ApkName ($($ApkInfo.Length) bytes)..."
$Uploaded = Invoke-RestMethod -Method POST -Uri $UploadUri -Headers $Headers -ContentType "application/vnd.android.package-archive" -InFile $ApkPath

# Optionally prune older published releases when $KeepReleases > 0 (0 = keep unlimited)
if ($KeepReleases -gt 0) {
    try {
        $AllReleases = @(Invoke-RestMethod -Method GET -Uri "$ApiBase/releases?per_page=20" -Headers $Headers)
        $Published = @($AllReleases | Where-Object { -not $_.draft -and -not $_.prerelease })
        if ($Published.Count -gt $KeepReleases) {
            $ToDelete = $Published | Select-Object -Skip $KeepReleases
            foreach ($old in $ToDelete) {
                Write-Output "Pruning old release $($old.tag_name) (keeping last $KeepReleases)..."
                Invoke-RestMethod -Method DELETE -Uri "$ApiBase/releases/$($old.id)" -Headers $Headers | Out-Null
            }
        }
    } catch {
        Write-Warning "Could not prune older releases: $($_.Exception.Message)"
    }
}

Write-Output ""
Write-Output "============================================================"
Write-Output "  Published GitHub Release: $($Release.html_url)"
Write-Output "  APK Asset : $($Uploaded.name)"
Write-Output "  SHA-256   : $Sha256"
Write-Output "============================================================"
