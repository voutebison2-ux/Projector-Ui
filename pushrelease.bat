@echo off
setlocal EnableDelayedExpansion

cd /d "%~dp0"
set "ROOT_DIR=%~dp0"
set "NO_PAUSE="
if /I "%~1"=="--no-pause" (
    set "NO_PAUSE=1"
    shift
)

where git >nul 2>&1
if errorlevel 1 (
    echo [ERROR] git not found in PATH.
    if not defined NO_PAUSE pause
    exit /b 1
)

echo [1/4] Building compact RELEASE APK ^(no default passwords, no dev UI^)...
call "%ROOT_DIR%build.bat" --no-pause
if errorlevel 1 (
    echo [ERROR] Release build failed. Aborting publish.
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
if not defined VERSION (
    echo [ERROR] Could not read versionName from android\app\build.gradle.kts.
    if not defined NO_PAUSE pause
    exit /b 1
)
set "TAG=v!VERSION!"

set "RELEASE_NOTES="
if not "%~1"=="" (
    set "RELEASE_NOTES=%*"
) else (
    set /p "RELEASE_NOTES=Release notes for !TAG! (Enter for default): "
)
if "!RELEASE_NOTES!"=="" set "RELEASE_NOTES=Release PIC !TAG!"

set "BRANCH="
for /f "delims=" %%B in ('git rev-parse --abbrev-ref HEAD') do set "BRANCH=%%B"
if not defined BRANCH (
    echo [ERROR] Could not determine current Git branch.
    if not defined NO_PAUSE pause
    exit /b 1
)

echo.
echo [2/4] Committing and pushing source to origin/!BRANCH!...
git -c core.longpaths=true add -A
if errorlevel 1 (
    echo [ERROR] git add failed.
    if not defined NO_PAUSE pause
    exit /b 1
)
git diff --cached --quiet
if errorlevel 1 (
    git commit -m "release(!TAG!): !RELEASE_NOTES!"
    if errorlevel 1 (
        echo [ERROR] git commit failed.
        if not defined NO_PAUSE pause
        exit /b 1
    )
)

git pull --rebase origin "!BRANCH!"
if errorlevel 1 (
    echo [ERROR] git pull --rebase failed. Resolve conflicts and re-run pushrelease.bat.
    if not defined NO_PAUSE pause
    exit /b 1
)

git push -u origin "!BRANCH!"
if errorlevel 1 (
    echo [ERROR] git push failed.
    if not defined NO_PAUSE pause
    exit /b 1
)

echo.
echo [3/4] Tagging and pushing !TAG!...
git tag -fa "!TAG!" -m "PIC !TAG!"
if errorlevel 1 (
    echo [ERROR] Failed to create git tag !TAG!.
    if not defined NO_PAUSE pause
    exit /b 1
)
git push -f origin "!TAG!"
if errorlevel 1 (
    echo [ERROR] Failed to push tag !TAG!.
    if not defined NO_PAUSE pause
    exit /b 1
)

echo.
echo [4/4] Publishing GitHub Release !TAG! with PIC-!TAG!.apk...
powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT_DIR%tools\publish-release.ps1" -Version "!VERSION!" -Notes "!RELEASE_NOTES!"
if errorlevel 1 (
    echo [ERROR] GitHub Release upload failed.
    if not defined NO_PAUSE pause
    exit /b 1
)

echo.
echo Done^^! Projectors will now see update !TAG! when checking GitHub Releases.
if not defined NO_PAUSE pause
endlocal
exit /b 0
