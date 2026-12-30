param([string]$Name='main')
. "$PSScriptRoot/junsun-common.ps1"
Assert-Junsun
if ($Name -notmatch '^[a-zA-Z0-9_-]+$') { throw 'Use a simple screenshot name.' }
$folder = Join-Path $JunsunRoot 'dist/screenshots'
New-Item -ItemType Directory -Force $folder | Out-Null
Invoke-JunsunAdb shell screencap -p /sdcard/junsun-screen.png
Invoke-JunsunAdb pull /sdcard/junsun-screen.png (Join-Path $folder "$Name.png")
Invoke-JunsunAdb shell rm /sdcard/junsun-screen.png
