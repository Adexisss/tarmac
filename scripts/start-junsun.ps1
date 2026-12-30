param([ValidateSet('1024x600','1280x720','1280x800','1920x1080')][string]$Resolution='1280x720', [ValidateSet('auto','host','software','swiftshader')][string]$Gpu='auto', [switch]$Deploy)
. "$PSScriptRoot/junsun-common.ps1"
if (!(Test-Path $Emulator)) { throw 'Android Emulator missing. Install SDK emulator and API 31 image first.' }
$devices = & $Adb devices
if ($devices -match "$JunsunSerial\s") { Assert-Junsun } else {
    & $Emulator -accel-check
    if ($LASTEXITCODE -ne 0) { throw 'Hardware acceleration unavailable. See JUNSUN_EMULATOR_SETUP.md.' }
    Start-Process -FilePath $Emulator -ArgumentList @('-avd',$JunsunName,'-port','5580','-gpu',$Gpu,'-timezone','Europe/Warsaw','-prop','persist.sys.locale=pl-PL','-no-snapshot-load') -RedirectStandardOutput (Join-Path $JunsunRoot 'dist/logs/emulator.stdout.log') -RedirectStandardError (Join-Path $JunsunRoot 'dist/logs/emulator.stderr.log') | Out-Null
}
$deadline = (Get-Date).AddMinutes(5)
$ready = 0
do {
    Start-Sleep -Seconds 2
    if ((Get-Date) -gt $deadline) { throw 'Android boot timed out; inspect dist/logs/emulator.*.log' }
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        # An emulator that is still starting shows up as "offline"; only a "device" answering boot_completed counts.
        $state = (& $Adb -s $JunsunSerial get-state 2>$null | Out-String).Trim()
        $boot = if ($state -eq 'device') { (& $Adb -s $JunsunSerial shell getprop sys.boot_completed 2>$null | Out-String).Trim() } else { '' }
    } finally { $ErrorActionPreference = $previous }
    # Two answers in a row: adb can drop the device once more right after the first.
    if ($boot -eq '1') { $ready++ } else { $ready = 0 }
} until ($ready -ge 2)
Assert-Junsun
Invoke-JunsunAdb shell wm size $Resolution
Invoke-JunsunAdb shell wm density 160
Invoke-JunsunAdb shell settings put system accelerometer_rotation 0
Invoke-JunsunAdb shell settings put system user_rotation 0
Invoke-JunsunAdb shell input keyevent 82
if ($Deploy) { & "$PSScriptRoot/deploy-junsun.ps1" } 
