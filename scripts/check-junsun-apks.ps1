. "$PSScriptRoot/junsun-common.ps1"
Add-Type -AssemblyName System.IO.Compression.FileSystem
foreach ($variant in @('debug','simulation')) {
    $path = Join-Path $JunsunRoot "mobile/build/outputs/apk/$variant/mobile-$variant.apk"
    $zip = [IO.Compression.ZipFile]::OpenRead($path)
    try {
        $simulationFound = $false
        foreach ($entry in $zip.Entries) {
            if ($entry.FullName -match '^assets/(offline-mfi|android-auto)/') { throw "Credential asset present in $variant" }
            if ($entry.FullName -match '^classes[0-9]*\.dex$') {
                $stream = $entry.Open()
                $memory = New-Object IO.MemoryStream
                try { $stream.CopyTo($memory); $dex = [Text.Encoding]::ASCII.GetString($memory.ToArray()) }
                finally { $stream.Dispose(); $memory.Dispose() }
                if ($dex -match 'JunsunSimulationReceiver|SimulationRuntime|SimulatedController') { $simulationFound = $true }
            }
        }
        if ($simulationFound -ne ($variant -eq 'simulation')) { throw "Variant isolation failed for $variant" }
        Write-Output "$variant : simulationClasses=$simulationFound credentialAssets=false"
    } finally { $zip.Dispose() }
}
