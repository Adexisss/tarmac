$ErrorActionPreference = 'Stop'
$script:JunsunRoot = Split-Path $PSScriptRoot -Parent
$script:Sdk = Join-Path $JunsunRoot '.android-sdk'
$env:ANDROID_HOME = $Sdk
$env:ANDROID_SDK_ROOT = $Sdk
$env:ANDROID_USER_HOME = Join-Path $JunsunRoot '.android-user'
$env:ANDROID_AVD_HOME = Join-Path $env:ANDROID_USER_HOME 'avd'
$env:GRADLE_USER_HOME = Join-Path $JunsunRoot '.gradle'
$env:JAVA_HOME = (Get-ChildItem (Join-Path $Sdk 'bootstrap/jdk25') -Directory | Select-Object -First 1).FullName
$env:JAVA_TOOL_OPTIONS = "-Duser.home=$($JunsunRoot.Replace('\','/')) -Dmaven.repo.local=$((Join-Path $Sdk 'bootstrap/m2').Replace('\','/'))"
$script:Adb = Join-Path $Sdk 'platform-tools/adb.exe'
$script:Emulator = Join-Path $Sdk 'emulator/emulator.exe'
$script:JunsunSerial = 'emulator-5580'
$script:JunsunName = 'Junsun_V1_Plus'
New-Item -ItemType Directory -Force $env:ANDROID_USER_HOME,$env:ANDROID_AVD_HOME,(Join-Path $JunsunRoot 'dist/logs') | Out-Null
function Invoke-JunsunAdb {
    # adb reports progress on stderr; in Windows PowerShell 5.1 that becomes a terminating
    # NativeCommandError under 'Stop'. Judge adb by its exit code only.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { & $Adb -s $JunsunSerial @args 2>&1 | ForEach-Object { "$_" } }
    finally { $ErrorActionPreference = $previous }
    if ($LASTEXITCODE -ne 0) { throw "adb failed ($LASTEXITCODE): $args" }
}
function Assert-Junsun {
    $name = & $Adb -s $JunsunSerial shell getprop ro.boot.qemu.avd_name 2>$null
    $isEmulator = & $Adb -s $JunsunSerial shell getprop ro.kernel.qemu 2>$null
    if ($LASTEXITCODE -ne 0 -or "$name".Trim() -ne $JunsunName -or "$isEmulator".Trim() -ne '1') {
        throw "Expected AVD $JunsunName at $JunsunSerial. Physical devices are never selected."
    }
}
