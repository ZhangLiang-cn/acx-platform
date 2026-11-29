@echo off
setlocal
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0install.ps1"
if errorlevel 1 (
  echo.
  echo ACX installation failed. Review the error above.
) else (
  echo.
  echo ACX installation completed.
)
pause
