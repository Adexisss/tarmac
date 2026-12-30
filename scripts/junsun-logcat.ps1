param([switch]$Dump)
. "$PSScriptRoot/junsun-common.ps1"
Assert-Junsun
if ($Dump) { Invoke-JunsunAdb logcat -d -v threadtime } else { Invoke-JunsunAdb logcat -v threadtime }
