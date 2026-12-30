. "$PSScriptRoot/junsun-common.ps1"
Assert-Junsun
Invoke-JunsunAdb shell reboot -p
