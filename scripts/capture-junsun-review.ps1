. "$PSScriptRoot/junsun-common.ps1"
Assert-Junsun
$package = 'com.altair571.tarmac.simulation'
function Send-Event([string]$Event) {
    Invoke-JunsunAdb shell am broadcast -a "$package.EVENT" -n "$package/com.shilapi.xcertplay.JunsunSimulationReceiver" --es event $Event | Out-Null
}
function Open-Screen([string]$Activity,[string]$Page='') {
    # NEW_TASK | CLEAR_TOP | SINGLE_TOP: bring the existing screen forward and deliver the page via onNewIntent.
    if ($Page) { Invoke-JunsunAdb shell am start -W -f 0x34000000 -n "$package/com.shilapi.xcertplay.$Activity" --es page $Page | Out-Null }
    else { Invoke-JunsunAdb shell am start -W -f 0x34000000 -n "$package/com.shilapi.xcertplay.$Activity" | Out-Null }
    Start-Sleep -Milliseconds 600
}
function Capture([string]$Name) { & "$PSScriptRoot/junsun-screenshot.ps1" -Name $Name }
Invoke-JunsunAdb shell wm size 1280x720
Invoke-JunsunAdb shell wm density 160
Invoke-JunsunAdb shell settings put system font_scale 1.0
Open-Screen DiPlayActivity home
Capture main
Open-Screen DiPlayActivity settings
Invoke-JunsunAdb shell input tap 145 586
Start-Sleep -Milliseconds 600
Capture advanced
Capture junsun-profile
Invoke-JunsunAdb shell input tap 140 530
Start-Sleep -Milliseconds 600
Capture diagnostics
Send-Event PROFILE_ON
Send-Event CONNECT
Start-Sleep -Milliseconds 800
Send-Event BLUETOOTH_CONNECTED
Send-Event WIFI_READY
Send-Event SESSION_ACTIVE
Send-Event FIRST_VIDEO_FRAME_RENDERED
Open-Screen JunsunSimulationActivity
Capture simulator
Open-Screen CarPlayHostActivity
Send-Event SESSION_ENDED
Capture reconnect
Start-Sleep -Seconds 3
Send-Event PERMANENT_STARTUP_FAILURE
Capture connection-lost
Open-Screen JunsunSimulationActivity
Capture simulator-blocked
foreach ($resolution in @('1024x600','1280x720','1280x800','1920x1080')) {
    Invoke-JunsunAdb shell wm size $resolution
    Start-Sleep -Milliseconds 600
    Open-Screen JunsunSimulationActivity
    Capture "resolution-$resolution"
}
Invoke-JunsunAdb shell wm size 1280x720
Invoke-JunsunAdb shell settings put system font_scale 1.5
Open-Screen JunsunSimulationActivity
Capture simulator-full-font150
Invoke-JunsunAdb shell wm size 720x1280
Invoke-JunsunAdb shell wm density 320
Open-Screen JunsunSimulationActivity
Capture simulator-compact-font150
Invoke-JunsunAdb shell wm size 1280x720
Invoke-JunsunAdb shell wm density 160
Invoke-JunsunAdb shell settings put system font_scale 1.0
Open-Screen JunsunSimulationActivity
