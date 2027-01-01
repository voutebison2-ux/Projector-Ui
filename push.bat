@echo off
setlocal EnableDelayedExpansion

cd /d "%~dp0"

where git >nul 2>&1
if errorlevel 1 (
    echo [ERROR] git not found in PATH.
    pause
    exit /b 1
)

git rev-parse --is-inside-work-tree >nul 2>&1
if errorlevel 1 (
    echo [ERROR] This directory is not a Git repository.
    pause
    exit /b 1
)

set "BRANCH="
for /f "delims=" %%B in ('git rev-parse --abbrev-ref HEAD') do set "BRANCH=%%B"
if not defined BRANCH (
    echo [ERROR] Could not determine current Git branch.
    pause
    exit /b 1
)
if /i "!BRANCH!"=="HEAD" (
    echo [ERROR] Detached HEAD detected. Checkout a branch before pushing.
    pause
    exit /b 1
)

echo Staging all changes...
git -c core.longpaths=true add -A
if errorlevel 1 (
    echo [ERROR] git add failed.
    pause
    exit /b 1
)

git diff --cached --quiet
if errorlevel 1 (
    set "COMMIT_MSG="
    if not "%~1"=="" (
        if "%~2"=="" (
            set "COMMIT_MSG=%~1"
        ) else (
            set "COMMIT_MSG=%*"
        )
    ) else (
        set /p "COMMIT_MSG=Commit message (Enter for auto): "
    )

    if "!COMMIT_MSG!"=="" (
        for /f "delims=" %%T in ('powershell -NoProfile -Command "Get-Date -Format 'yyyy-MM-dd HH:mm:ss'"') do set "COMMIT_MSG=Update %%T"
    )

    echo Committing with message: "!COMMIT_MSG!"
    git commit -m "!COMMIT_MSG!"
    if errorlevel 1 (
        echo [ERROR] git commit failed.
        pause
        exit /b 1
    )
) else (
    echo No new changes to commit. Pushing any unpushed commits...
)

echo Syncing with origin/!BRANCH!...
git pull --rebase origin "!BRANCH!"
if errorlevel 1 (
    echo [ERROR] git pull --rebase failed. Resolve conflicts and re-run push.bat.
    pause
    exit /b 1
)

echo Pushing to origin/!BRANCH!...
git push -u origin "!BRANCH!"
if errorlevel 1 (
    echo [ERROR] git push failed.
    pause
    exit /b 1
)

echo Done^^! Everything pushed to origin/!BRANCH!.
pause
endlocal
exit /b 0
