@echo off
setlocal
set PKG=com.elsayad.textlogger
set ADB=adb

if exist "C:\platform-tools\adb.exe" (
    set ADB="C:\platform-tools\adb.exe"
)

echo ==================================================
echo Samsung One UI - Keep Service Alive via ADB
echo Package: %PKG%
echo ==================================================
echo.
echo [1/3] Checking connected device...
%ADB% devices
echo.
echo [2/3] Adding %PKG% to Android Doze Whitelist...
%ADB% shell dumpsys deviceidle whitelist +%PKG%
echo.
echo [3/3] Checking active background services...
%ADB% shell dumpsys activity services | findstr /i "elsayad BackgroundService"
echo.
echo Done! If you see "Added: %PKG%" and a "ServiceRecord" line above,
echo the app is whitelisted and running in the background.
pause
