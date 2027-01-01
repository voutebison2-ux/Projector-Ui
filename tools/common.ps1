# Shared ADB helper functions for Projector toolkit (PowerShell 5.1 compatible)

function Get-AdbPath {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }
    $sdkAdb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
    if (Test-Path $sdkAdb) {
        return $sdkAdb
    }
    throw "adb.exe not found in PATH or at '$sdkAdb'. Install Android SDK Platform-Tools first."
}

function Get-ProjectorJavaHome {
    $candidates = @(
        'C:\Program Files\Android\Android Studio\jbr',
        $env:JAVA_HOME
    )
    foreach ($candidate in $candidates) {
        if (-not [string]::IsNullOrWhiteSpace($candidate)) {
            $javaExe = Join-Path $candidate 'bin\java.exe'
            if (Test-Path $javaExe) {
                return $candidate
            }
        }
    }
    throw "No compatible JDK found (expected Android Studio JBR at 'C:\Program Files\Android\Android Studio\jbr' or valid JAVA_HOME)."
}

function Resolve-AdbTarget {
    param(
        [string]$Serial
    )

    $adb = Get-AdbPath
    $lines = & $adb devices -l 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to run 'adb devices -l': $($lines -join ' ')"
    }

    $devices = @()
    foreach ($line in $lines) {
        if ($line -match '^(\S+)\s+(device|unauthorized|offline|recovery|sideload)\b') {
            $devices += [PSCustomObject]@{
                Serial = $Matches[1]
                State  = $Matches[2]
                Raw    = $line.Trim()
            }
        }
    }

    if (-not [string]::IsNullOrWhiteSpace($Serial)) {
        $match = $devices | Where-Object { $_.Serial -eq $Serial } | Select-Object -First 1
        if (-not $match) {
            throw "Requested ADB device '$Serial' is not connected."
        }
        if ($match.State -eq 'unauthorized') {
            throw "Device '$Serial' is unauthorized. Accept the 'Allow USB debugging?' prompt on the projector screen first."
        }
        if ($match.State -ne 'device') {
            throw "Device '$Serial' is in state '$($match.State)', expected 'device'."
        }
        return $match.Serial
    }

    $authorized = @($devices | Where-Object { $_.State -eq 'device' })
    if ($authorized.Count -eq 1) {
        return $authorized[0].Serial
    }
    if ($authorized.Count -gt 1) {
        $list = ($authorized | ForEach-Object { $_.Serial }) -join ', '
        throw "Multiple authorized ADB devices found ($list). Re-run with -Serial <id>."
    }

    $unauthorized = @($devices | Where-Object { $_.State -eq 'unauthorized' })
    if ($unauthorized.Count -gt 0) {
        $list = ($unauthorized | ForEach-Object { $_.Serial }) -join ', '
        throw "Connected ADB device(s) are unauthorized ($list). Accept the 'Allow USB debugging?' prompt on the projector screen first."
    }

    throw "No authorized ADB devices connected. Connect the projector over USB (or 'adb connect <ip>:5555') and retry."
}

function Invoke-Adb {
    param(
        [Parameter(Mandatory = $true)]
        [string[]]$AdbArgs,
        [string]$Serial
    )

    $adb = Get-AdbPath
    $fullArgs = @()
    if (-not [string]::IsNullOrWhiteSpace($Serial)) {
        $fullArgs += @('-s', $Serial)
    }
    $fullArgs += $AdbArgs

    $prevEap = $ErrorActionPreference
    try {
        $ErrorActionPreference = 'Continue'
        $rawOutput = & $adb @fullArgs 2>&1
    } finally {
        $ErrorActionPreference = $prevEap
    }
    $output = @($rawOutput | ForEach-Object { $_.ToString() })
    if ($LASTEXITCODE -ne 0) {
        $cmdText = ($fullArgs -join ' ')
        throw "adb $cmdText failed (exit $LASTEXITCODE): $($output -join [Environment]::NewLine)"
    }
    return $output
}
