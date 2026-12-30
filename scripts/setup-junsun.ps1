. "$PSScriptRoot/junsun-common.ps1"
$env:JAVA_TOOL_OPTIONS = "$env:JAVA_TOOL_OPTIONS -Duser.home=$($JunsunRoot.Replace('\','/'))".Trim()
$manager = Join-Path $Sdk 'cmdline-tools/latest/bin/sdkmanager.bat'
$avdManager = Join-Path $Sdk 'cmdline-tools/latest/bin/avdmanager.bat'
& $manager "--sdk_root=$Sdk" 'emulator' 'system-images;android-31;google_apis;x86_64'
if ($LASTEXITCODE -ne 0) { throw 'SDK installation failed.' }
$config = Join-Path $env:ANDROID_AVD_HOME 'Junsun_V1_Plus.avd/config.ini'
if (!(Test-Path $config)) {
    'no' | & $avdManager create avd --name $JunsunName --package 'system-images;android-31;google_apis;x86_64' --device medium_tablet
    if ($LASTEXITCODE -ne 0) { throw 'AVD creation failed.' }
    $cfg = Get-Content $config
    $settings = @{
        'AvdId'=$JunsunName; 'avd.ini.displayname'=$JunsunName
        'hw.lcd.width'='1280'; 'hw.lcd.height'='720'; 'hw.lcd.density'='160'
        'hw.ramSize'='4096'; 'hw.cpu.ncore'='4'; 'disk.dataPartition.size'='16G'
        'hw.gpu.enabled'='yes'; 'hw.gpu.mode'='auto'; 'hw.initialOrientation'='landscape'
        'showDeviceFrame'='no'; 'hw.keyboard'='yes'; 'skin.name'='1280x720'; 'skin.path'='1280x720'
    }
    foreach ($key in $settings.Keys) {
        $cfg = @($cfg | Where-Object { $_ -notmatch ('^'+[regex]::Escape($key)+'=') })
        $cfg += "$key=$($settings[$key])"
    }
    [IO.File]::WriteAllLines($config,$cfg)
}
& $Emulator -accel-check
if ($LASTEXITCODE -ne 0) { throw 'See manual virtualization instructions in JUNSUN_EMULATOR_SETUP.md.' }
