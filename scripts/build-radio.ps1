param([string]$AuthDir = (Join-Path (Split-Path (Split-Path $PSScriptRoot -Parent) -Parent) 'tarmac-auth'))
# Builds the car-test APK for the head unit (docs/BUILD.md, "Build a standalone car-test APK").
# The CarPlay identity is never in the repository: it is read from $AuthDir, outside Git.
. "$PSScriptRoot/junsun-common.ps1"
Add-Type -AssemblyName System.IO.Compression.FileSystem
$AuthDir = [IO.Path]::GetFullPath($AuthDir)
foreach ($file in @('offline-mfi/identity.pk8','offline-mfi/certificate.p7b')) {
    $path = Join-Path $AuthDir $file
    if (!(Test-Path $path -PathType Leaf) -or (Get-Item $path).Length -eq 0) {
        throw "Missing $path. Put the CarPlay identity files in $AuthDir\offline-mfi\ (see docs/BUILD.md)."
    }
}
if ($AuthDir.StartsWith($JunsunRoot, [StringComparison]::OrdinalIgnoreCase)) { throw 'Keep the identity folder outside the repository.' }
$env:DIPLAY_AUTH_ASSETS_DIR = $AuthDir
Push-Location $JunsunRoot
try {
    $previous = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    & ./gradlew.bat :mobile:assembleStandaloneDebug --console=plain
    $code = $LASTEXITCODE; $ErrorActionPreference = $previous
    if ($code -ne 0) { throw 'Build failed.' }
    $apk = 'mobile/build/outputs/apk/debug/mobile-debug.apk'
    $zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path $apk))
    try {
        $names = $zip.Entries | ForEach-Object FullName
        foreach ($entry in @('assets/offline-mfi/identity.pk8','assets/offline-mfi/certificate.p7b')) {
            if ($names -notcontains $entry) { throw "APK lacks $entry" }
        }
    } finally { $zip.Dispose() }
    $target = Join-Path $JunsunRoot 'dist/Tarmac-Junsun-radio.apk'
    Copy-Item $apk $target -Force
    $hash = (Get-FileHash $target -Algorithm SHA256).Hash
    Write-Output "APK: $target"
    Write-Output "SHA-256: $hash"
    Write-Output 'It contains the CarPlay identity: keep it to yourself, do not publish it.'
} finally { Pop-Location }
