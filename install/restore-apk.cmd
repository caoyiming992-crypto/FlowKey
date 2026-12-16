@echo off
setlocal
pushd "%~dp0" || exit /b 1
set "apk=FlowKey-0.4-arm64.apk"
set "part=%apk%.tmp.%RANDOM%.%RANDOM%"
if exist "%apk%" goto existing
for %%i in (001 002 003) do if not exist "%apk%.%%i" goto fail
copy /B /Y "%apk%.001"+"%apk%.002"+"%apk%.003" "%part%" >nul
if errorlevel 1 goto fail
call :verify "%part%"
if errorlevel 1 goto fail
ren "%part%" "%apk%"
if errorlevel 1 goto fail
goto success

:existing
call :verify "%apk%"
if errorlevel 1 (
    echo Existing APK has a different checksum. Rename it first.
    goto fail
)
:success
echo SHA-256 OK. Your APK is ready:
echo "%CD%\%apk%"
popd
pause
exit /b 0

:verify
powershell.exe -NoProfile -NonInteractive -Command "$ErrorActionPreference='Stop'; $expected=((Get-Content -LiteralPath 'SHA256SUMS.txt' -TotalCount 1) -split '\s+')[0]; if ((Get-FileHash -LiteralPath '%~1' -Algorithm SHA256).Hash -ne $expected) {exit 1}"
exit /b %errorlevel%

:fail
if exist "%part%" del "%part%"
echo Failed. Extract the entire ZIP first. Check all 3 parts, SHA256SUMS.txt and free space.
popd
pause
exit /b 1
