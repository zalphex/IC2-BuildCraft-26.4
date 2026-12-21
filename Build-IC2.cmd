@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0"
if not exist "builder\runtime\python.exe" goto fallback
"builder\runtime\python.exe" -I -B -X utf8 "build_ic2.py" %*
goto finish
:fallback
python -I -B -X utf8 "build_ic2.py" %*
:finish
set "result=%errorlevel%"
echo.
pause
exit /b %result%
