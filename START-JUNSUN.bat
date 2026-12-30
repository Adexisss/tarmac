@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\start-junsun.ps1" -Deploy
if errorlevel 1 pause
