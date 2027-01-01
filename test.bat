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

echo Checking for connected physical projector or %AVD_NAME% emulator...
set "TARGET_SERIAL="
for /f "usebackq delims=" %%T in (`powershell -NoProfile -Command "$adb='%ADB_EXE%'; $want='%AVD_NAME%'; $lines=& $adb devices; $devs=$lines | ForEach-Object { if ($_ -match '^(\S+)\s+device$') { $Matches[1] } }; $phys=$devs | Where-Object { $_ -notlike 'emulator-*' } | Select-Object -First 1; if ($phys) { $phys } else { $match=$devs | Where-Object { $_ -like 'emulator-*' } | Where-Object { $n=((& $adb -s $_ emu avd name 2>$null | Select-Object -First 1) + '').Trim(); $n -ieq $want } | Select-Object -First 1; if ($match) { $match } }"`) do set "TARGET_SERIAL=%%T"

REM 3. Start visible GUI %AVD_NAME% emulator on port 5554 if no target is running.
if not defined TARGET_SERIAL (
    if not exist "%EMULATOR_EXE%" (
        echo [ERROR] No projector or %AVD_NAME% emulator running, and emulator.exe not found at "%EMULATOR_EXE%".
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
    set "TARGET_SERIAL=emulator-5554"
    echo Starting visible Android TV emulator "!SELECTED_AVD!" on !TARGET_SERIAL!...
    start "" "%EMULATOR_EXE%" -avd "!SELECTED_AVD!" -port 5554 -no-snapshot-load
    echo Waiting for !TARGET_SERIAL! to appear on ADB...
    "%ADB_EXE%" -s !TARGET_SERIAL! wait-for-device
    if errorlevel 1 (
        echo [ERROR] Failed waiting for !TARGET_SERIAL!.
        pause
        exit /b 1
    )
    echo Waiting for Android boot to complete on !TARGET_SERIAL!...
    :wait_boot
    set "BOOT_DONE="
    for /f "usebackq tokens=1" %%B in (`"%ADB_EXE%" -s !TARGET_SERIAL! shell getprop sys.boot_completed 2^>nul`) do set "BOOT_DONE=%%B"
    set "BOOT_DONE=!BOOT_DONE: =!"
    if not "!BOOT_DONE!"=="1" (
        timeout /t 2 /nobreak >nul
        goto wait_boot
    )
    echo Emulator !TARGET_SERIAL! booted.
) else (
    echo Using target device: !TARGET_SERIAL!
)

if defined RELEASE_FLAG (
    echo Building compact RELEASE APK ^(R8 shrunk^), installing, and launching on !TARGET_SERIAL!...
) else (
    echo Building DEBUG APK, installing, and launching on !TARGET_SERIAL!... ^(Tip: run "test.bat release" for compact R8 APK^)
)
powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT_DIR%tools\deploy-launcher.ps1" -Serial !TARGET_SERIAL! %RELEASE_FLAG%
if errorlevel 1 (
    echo [ERROR] Deploy failed.
    pause
    exit /b 1
)

if exist "%ROOT_DIR%Wallpapers" (
    echo Syncing Wallpapers\ to !TARGET_SERIAL! for real-time depth testing...
    powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT_DIR%tools\push-wallpaper.ps1" -Serial !TARGET_SERIAL! -Path "%ROOT_DIR%Wallpapers"
)

echo Done! PIC Projector Launcher is running on !TARGET_SERIAL!.
endlocal
exit /b 0
