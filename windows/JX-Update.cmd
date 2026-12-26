@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1
set "apk=JX-SMS-Inbox-0.20.apk"
set "adb=platform-tools\adb.exe"
set "out=%TEMP%\jx-%RANDOM%-%RANDOM%.txt"
set "result=APK_MISSING - Extract all ZIP files into one folder."
if not exist "%apk%" goto failed
set "result=APK_CHECK_FAILED - Download and extract the complete ZIP again."
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; if ((Get-FileHash -LiteralPath 'JX-SMS-Inbox-0.20.apk' -Algorithm SHA256).Hash -ne 'da12998b1584d00080d1f1875cad360b44c2194468c47ee331d7702b0b99ce9e') { exit 1 }"
if errorlevel 1 goto failed
if exist "%adb%" goto connect
echo Downloading Android Platform Tools from Google...
set "result=TOOLS_DOWNLOAD_FAILED - Check internet access or copy your previous platform-tools folder here."
powershell.exe -NoProfile -Command "$ErrorActionPreference='Stop'; [Net.ServicePointManager]::SecurityProtocol=[Net.SecurityProtocolType]::Tls12; Invoke-WebRequest -UseBasicParsing -Uri 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip' -OutFile 'google-tools.zip'; Expand-Archive -LiteralPath 'google-tools.zip' -DestinationPath . -Force"
if errorlevel 1 goto failed
if not exist "%adb%" goto failed
:connect
echo Connect one unlocked phone with USB debugging enabled.
set "result=ADB_START_FAILED - Check Platform Tools and restart the computer."
"%adb%" start-server
if errorlevel 1 goto failed
"%adb%" devices >nul
echo Accept the USB debugging prompt on your phone, then press a key here.
pause >nul
"%adb%" -d get-state >"%out%" 2>&1
if not errorlevel 1 goto install
set "result=NO_USB_DEVICE - Check the cable, USB debugging and Windows USB driver."
findstr /i "offline" "%out%" >nul && set "result=OFFLINE - Disconnect and reconnect the USB cable."
findstr /i "unauthorized" "%out%" >nul && set "result=UNAUTHORIZED - Unlock the phone and approve USB debugging."
findstr /i /c:"more than one" "%out%" >nul && set "result=MULTIPLE_DEVICES - Connect only one phone."
goto failed
:install
echo Installing JX SMS Inbox 0.20. Check your phone for a prompt...
"%adb%" -d install -r "%apk%" >"%out%" 2>&1
set "code=%errorlevel%"
type "%out%"
if not "%code%"=="0" goto install_error
findstr /x /c:"Success" "%out%" >nul || goto install_error
"%adb%" -d shell pm path org.jxconnect.inbox >"%out%" 2>&1
set "result=VERIFY_FAILED - Check Settings - Apps for JX SMS Inbox."
findstr /b /c:"package:" "%out%" >nul || goto failed
set "result=SUCCESS - JX SMS Inbox 0.20 installed and verified."
set "exitcode=0"
goto finish
:install_error
set "result=ADB_INSTALL_ERROR_%code% - See the ADB output above."
powershell.exe -NoProfile -Command "if ((Get-Content -Raw -LiteralPath $env:out) -match '(INSTALL_[A-Z0-9_]+)') { Set-Content -LiteralPath $env:out -Value $Matches[1] -Encoding Ascii; exit 0 }; exit 1"
if not errorlevel 1 set /p "result="<"%out%"
:failed
set "exitcode=1"
set "result=CHECK - %result%"
:finish
if exist "%out%" del /q "%out%"
echo.
echo Disconnect the cable and switch USB debugging off when done.
echo RESULT: %result%
>JX-result.txt echo RESULT: %result%
pause
popd
exit /b %exitcode%
