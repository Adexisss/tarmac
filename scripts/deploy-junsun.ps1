param([ValidateSet('Debug','Simulation')][string]$Variant='Simulation')
. "$PSScriptRoot/junsun-common.ps1"
Assert-Junsun
Push-Location $JunsunRoot
try {
    & ./gradlew.bat ":mobile:assemble$Variant" --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Build failed; APK was not installed.' }
    $apk = "mobile/build/outputs/apk/$($Variant.ToLower())/mobile-$($Variant.ToLower()).apk"
    if ($Variant -eq 'Simulation') { Invoke-JunsunAdb install -r -g $apk }
    else { Invoke-JunsunAdb install -r $apk }
    $package = if ($Variant -eq 'Simulation') { 'com.altair571.tarmac.simulation' } else { 'com.altair571.tarmac.hudtest' }
    Invoke-JunsunAdb shell am start -n "$package/com.shilapi.xcertplay.DiPlayActivity"
} finally { Pop-Location }
