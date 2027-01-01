@echo off
setlocal EnableDelayedExpansion

set "ROOT_DIR=%~dp0"
set "ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
set "EMULATOR_EXE=%LOCALAPPDATA%\Android\Sdk\emulator\emulator.exe"
set "AVD_NAME=Projector_TV"
set "FALLBACK_AVD=Medium_Phone_API_36.1"
set "RELEASE_FLAG="

if /I "%~1"=="release" set "RELEASE_FLAG=-Release"
if /I "%~1"=="--release" set "RELEASE_FLAG=-Release"

if not exist "%ADB_EXE%" (
    where adb >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] adb.exe not found at "%ADB_EXE%" or in PATH.
        pause
        exit /b 1
    )
    set "ADB_EXE=adb"
)

echo Checking for connected Android device or TV emulator...
set "HAS_DEVICE=0"
for /f "tokens=1,2" %%A in ('"%ADB_EXE%" devices') do (
    if "%%B"=="device" set "HAS_DEVICE=1"
)

if "!HAS_DEVICE!"=="0" (
    if not exist "%EMULATOR_EXE%" (
        echo [ERROR] No ADB device connected and emulator.exe not found at "%EMULATOR_EXE%".
        pause
        exit /b 1
    )
    set "SELECTED_AVD="
    for /f "delims=" %%V in ('"%EMULATOR_EXE%" -list-avds 2^>nul') do (
        if /I "%%V"=="%AVD_NAME%" set "SELECTED_AVD=%AVD_NAME%"
    )
    if not defined SELECTED_AVD (
        echo [WARN] AVD "%AVD_NAME%" not found; falling back to "%FALLBACK_AVD%".
        set "SELECTED_AVD=%FALLBACK_AVD%"
    )
    echo Starting Android TV emulator "!SELECTED_AVD!"...
    start "" /B "%EMULATOR_EXE%" -avd "!SELECTED_AVD!" -no-snapshot-load >nul 2>&1
    echo Waiting for emulator to appear on ADB...
    "%ADB_EXE%" wait-for-device
    if errorlevel 1 (
        echo [ERROR] Failed waiting for emulator device.
        pause
        exit /b 1
    )
    echo Waiting for Android boot to complete...
    :wait_boot
    set "BOOT_DONE="
    for /f "usebackq delims=" %%B in (`"%ADB_EXE%" shell getprop sys.boot_completed 2^>nul`) do set "BOOT_DONE=%%B"
    set "BOOT_DONE=!BOOT_DONE: =!"
    if not "!BOOT_DONE!"=="1" (
        timeout /t 2 /nobreak >nul
        goto wait_boot
    )
    echo Emulator booted.
) else (
    echo Authorized device detected.
)

if defined RELEASE_FLAG (
    echo Building compact RELEASE APK ^(R8 shrunk^), installing, and launching...
) else (
    echo Building DEBUG APK, installing, and launching... ^(Tip: run "test.bat release" for compact R8 APK^)
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT_DIR%tools\deploy-launcher.ps1" %RELEASE_FLAG%
if errorlevel 1 (
    echo [ERROR] Deploy failed.
    pause
    exit /b 1
)

if exist "%ROOT_DIR%Wallpapers" (
    echo Syncing Wallpapers\ to emulator/projector for real-time depth testing...
    powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT_DIR%tools\push-wallpaper.ps1" -Path "%ROOT_DIR%Wallpapers"
)

echo Done! PIC Projector Launcher is running.
endlocal
exit /b 0
