@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

echo ==========================================
echo   Rafiqul Islam - APK Builder (Windows)
echo ==========================================
echo.

where java >nul 2>nul
if errorlevel 1 (
    echo [ERROR] Java (JDK 17 or 21) was not found in PATH.
    echo Please install JDK 17/21 or Android Studio, then run this script again.
    pause
    exit /b 1
)

if not exist "debug.keystore" (
    if exist "debug.keystore.base64" (
        echo Restoring debug.keystore from debug.keystore.base64...
        powershell -NoProfile -Command "$b = (Get-Content -Raw 'debug.keystore.base64') -replace '\s',''; [IO.File]::WriteAllBytes('debug.keystore', [Convert]::FromBase64String($b))"
        if errorlevel 1 (
            echo [WARN] PowerShell decode failed; Gradle build script will attempt restore.
        )
    )
)

if not exist ".env" (
    if exist ".env.example" (
        copy /Y ".env.example" ".env" >nul
    ) else (
        type nul > ".env"
    )
)

echo Building Debug APK... Please wait (first run downloads Gradle/dependencies).
echo.
call "%~dp0gradlew.bat" assembleDebug --stacktrace
if errorlevel 1 (
    echo.
    echo [ERROR] APK build failed. Check the messages above or open this folder in Android Studio.
    pause
    exit /b 1
)

set "APK_SRC=app\build\outputs\apk\debug\app-debug.apk"
if not exist "%APK_SRC%" (
    echo [ERROR] Build finished, but %APK_SRC% was not found.
    pause
    exit /b 1
)

if not exist "apk" mkdir "apk"
copy /Y "%APK_SRC%" "apk\Rafiqul-Islam.apk" >nul

echo.
echo ==========================================
echo   SUCCESS! APK is ready:
echo   1) %~dp0apk\Rafiqul-Islam.apk
echo   2) %~dp0%APK_SRC%
echo ==========================================
pause
