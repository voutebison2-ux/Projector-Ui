@echo off
setlocal EnableDelayedExpansion

set "ROOT_DIR=%~dp0"
set "NO_PAUSE="
if /I "%~1"=="--no-pause" set "NO_PAUSE=1"

set "JDK_DIR=C:\Program Files\Android\Android Studio\jbr"
if exist "%JDK_DIR%\bin\java.exe" (
    set "JAVA_HOME=%JDK_DIR%"
) else if not defined JAVA_HOME (
    echo [ERROR] No compatible JDK found. Install Android Studio or set JAVA_HOME.
    if not defined NO_PAUSE pause
    exit /b 1
) else if not exist "%JAVA_HOME%\bin\java.exe" (
    echo [ERROR] JAVA_HOME is set to "%JAVA_HOME%", but bin\java.exe was not found.
    if not defined NO_PAUSE pause
    exit /b 1
)

echo Using JAVA_HOME: %JAVA_HOME%
echo Building compact RELEASE APK ^(R8 shrunk^)...

attrib -R "%ROOT_DIR%android\app\build\*" /S /D >nul 2>&1

pushd "%ROOT_DIR%android"
call "%ROOT_DIR%android\gradlew.bat" --no-daemon :app:assembleRelease
set "BUILD_ERR=%ERRORLEVEL%"
popd

if not "%BUILD_ERR%"=="0" (
    echo [ERROR] Release build failed with exit code %BUILD_ERR%.
    if not defined NO_PAUSE pause
    exit /b %BUILD_ERR%
)

set "SRC_APK=%ROOT_DIR%android\app\build\outputs\apk\release\app-release.apk"
if not exist "%SRC_APK%" (
    echo [ERROR] Release APK not found at "%SRC_APK%".
    if not defined NO_PAUSE pause
    exit /b 1
)

set "VERSION="
for /f "tokens=2 delims==" %%V in ('findstr /C:"versionName" "%ROOT_DIR%android\app\build.gradle.kts"') do (
    set "RAW_VER=%%V"
)
if defined RAW_VER (
    set "RAW_VER=!RAW_VER:"=!"
    set "RAW_VER=!RAW_VER: =!"
    set "VERSION=!RAW_VER!"
)
if not defined VERSION set "VERSION=release"

set "OUT_DIR=%ROOT_DIR%releases"
if not exist "%OUT_DIR%" mkdir "%OUT_DIR%"
set "OUT_APK=%OUT_DIR%\PIC-v!VERSION!.apk"

copy /Y "%SRC_APK%" "%OUT_APK%" >nul
if errorlevel 1 (
    echo [ERROR] Failed to copy APK to "%OUT_APK%".
    if not defined NO_PAUSE pause
    exit /b 1
)

for %%F in ("%OUT_APK%") do set "APK_BYTES=%%~zF"
set /a "APK_KB=(APK_BYTES + 512) / 1024"

echo.
echo ============================================================
echo   Release APK ready for USB sideloading!
echo   File: !OUT_APK!
echo   Size: !APK_BYTES! bytes ^(~!APK_KB! KB^)
echo ============================================================
echo.

if not defined NO_PAUSE pause
endlocal
exit /b 0
