. "$PSScriptRoot/junsun-common.ps1"
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
Push-Location $JunsunRoot
try {
    $stage = Join-Path $JunsunRoot ('dist/emulator-review-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
    New-Item -ItemType Directory -Force $stage | Out-Null
    function Copy-ReviewFile([string]$source,[string]$relative) {
        $destination = Join-Path $stage $relative
        New-Item -ItemType Directory -Force (Split-Path $destination -Parent) | Out-Null
        Copy-Item -LiteralPath $source -Destination $destination
    }
    foreach ($name in @('JUNSUN_EMULATOR_SETUP.md','JUNSUN_SIMULATION.md','JUNSUN_EMULATOR_RESULTS.md')) { Copy-ReviewFile $name $name }
    Copy-ReviewFile 'mobile/build/outputs/apk/simulation/mobile-simulation.apk' 'apk/Tarmac-Junsun-simulation.apk'
    Copy-ReviewFile 'mobile/build/outputs/apk/debug/mobile-debug.apk' 'apk/Tarmac-Junsun-debug.apk'
    Copy-ReviewFile 'mobile/build/outputs/apk/androidTest/simulation/mobile-simulation-androidTest.apk' 'apk/Tarmac-Junsun-simulation-tests.apk'
    Get-ChildItem dist/screenshots -Filter '*.png' -File | ForEach-Object { Copy-ReviewFile $_.FullName ("screenshots/"+$_.Name) }
    foreach ($name in @('instrumentation.txt','apk-isolation.txt','validation-summary.json','logcat-crash.txt','logcat-simulation.txt','emulator-properties.txt')) {
        $path = Join-Path 'dist/logs' $name
        if (Test-Path $path) { Copy-ReviewFile $path ("evidence/"+$name) }
    }
    foreach ($name in @('junsun-emulator-baseline-build.log','junsun-emulator-final-ci.log','junsun-stress.log','junsun-simulation-final.log')) {
        $path=Join-Path '.android-sdk/bootstrap' $name
        if (Test-Path $path) { Copy-ReviewFile $path ("evidence/"+$name) }
    }
    $changed = @(& git -c "safe.directory=$($JunsunRoot.Replace('\','/'))" diff --name-only)
    $added = @(& git -c "safe.directory=$($JunsunRoot.Replace('\','/'))" ls-files --others --exclude-standard)
    if ($LASTEXITCODE -ne 0) { throw 'Unable to list review source.' }
    foreach ($path in ($changed+$added | Sort-Object -Unique)) {
        if ((Test-Path -LiteralPath $path -PathType Leaf) -and $path -notmatch '^(dist|\.android-sdk|\.gradle|local-auth)/') {
            Copy-ReviewFile $path ("source/"+$path)
        }
    }
    Copy-ReviewFile AGENTS.md source/AGENTS.md
    $base = & git -c "safe.directory=$($JunsunRoot.Replace('\','/'))" rev-parse HEAD
    [IO.File]::WriteAllText((Join-Path $stage 'source/BASE_COMMIT.txt'),($base -join "`n"))
    $patch = & git -c "safe.directory=$($JunsunRoot.Replace('\','/'))" diff --binary
    [IO.File]::WriteAllText((Join-Path $stage 'source/changes.patch'),(($patch -join "`n")+"`n"))
    foreach ($module in @('common','shared','androidauto','samples/home')) {
        foreach ($variant in @('testDebugUnitTest','testSimulationUnitTest')) {
            $folder=Join-Path $module "build/test-results/$variant"
            if (Test-Path $folder) { Get-ChildItem $folder -Filter '*.xml' -File | ForEach-Object { Copy-ReviewFile $_.FullName ("test-results/$module/$variant/"+$_.Name) } }
        }
    }
    Copy-ReviewFile '.android-user/avd/Junsun_V1_Plus.avd/config.ini' 'environment/avd-config.ini'
    $archive = Join-Path $JunsunRoot 'dist/Tarmac-Junsun-Emulator-Review.zip'
    $outStream = [IO.File]::Open($archive,[IO.FileMode]::Create)
    $zip = New-Object IO.Compression.ZipArchive($outStream,[IO.Compression.ZipArchiveMode]::Create)
    try {
        Get-ChildItem $stage -Recurse -File | ForEach-Object {
            $relative=$_.FullName.Substring($stage.Length+1).Replace('\','/')
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$_.FullName,$relative,[IO.Compression.CompressionLevel]::Optimal) | Out-Null
        }
    } finally { $zip.Dispose(); $outStream.Dispose() }
    Remove-Item -LiteralPath $stage -Recurse -Force
    Get-FileHash $archive -Algorithm SHA256
} finally { Pop-Location }
