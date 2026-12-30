@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command ". '%~dp0scripts\junsun-common.ps1'; Assert-Junsun; Invoke-JunsunAdb shell am start -n com.altair571.tarmac.simulation/com.shilapi.xcertplay.JunsunSimulationActivity"
if errorlevel 1 pause
