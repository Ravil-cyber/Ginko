@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0.."
if not exist "gradlew.bat" (
    echo ERROR: Run from the Ginko repository.
    exit /b 1
)
where git >nul 2>&1
if errorlevel 1 (
    echo ERROR: Git is required to record the exact build revision.
    exit /b 1
)
set "BRANCH="
for /f "delims=" %%B in ('git branch --show-current') do set "BRANCH=%%B"
if not "%BRANCH%"=="feature/hyperos-widgets" (
    echo ERROR: Checkout feature/hyperos-widgets first.
    exit /b 1
)
for /f "delims=" %%S in ('git status --porcelain --untracked-files^=normal') do (
    echo ERROR: Working tree is not clean. Preserve your edits before running the checkpoint.
    exit /b 1
)
set "REV="
for /f "delims=" %%H in ('git rev-parse HEAD') do set "REV=%%H"
if not defined REV exit /b 1
set "OUT=build\g01-check\%REV%"
if not exist "%OUT%" mkdir "%OUT%"
if errorlevel 1 exit /b 1
set "LOG=%OUT%\gradle.log"
set "REPORT=%OUT%\result.txt"
> "%REPORT%" echo Revision: %REV%
>> "%REPORT%" echo Branch: %BRANCH%
>> "%REPORT%" echo Status: STARTED
echo Checking Gradle and Java. Android SDK 37.2 and JDK 21 must already be installed.
call gradlew.bat --version > "%LOG%" 2>&1
if errorlevel 1 goto failed
echo Running Spotless, lint, unit tests and debug APK build.
echo Log: %LOG%
call gradlew.bat spotlessCheck lintDebug testDebugUnitTest assembleDebug --console=plain >> "%LOG%" 2>&1
if errorlevel 1 goto failed
set "APK_FOUND="
for %%A in ("app\build\outputs\apk\debug\*.apk") do if exist "%%~fA" (
    set "APK_FOUND=1"
    >> "%REPORT%" echo APK: %%~nxA
    certutil -hashfile "%%~fA" SHA256 >> "%REPORT%"
    if errorlevel 1 goto failed
)
if not defined APK_FOUND goto failed
>> "%REPORT%" echo Status: PASS
echo PASS: %REPORT%
echo APK: app\build\outputs\apk\debug
echo Device acceptance is separate. No APK has been installed or published.
exit /b 0

:failed
>> "%REPORT%" echo Status: FAIL
echo FAIL: %LOG%
echo Review the log. No release or device acceptance is implied.
exit /b 1
