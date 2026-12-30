param([switch]$Instrumented,[switch]$StressOnly)
. "$PSScriptRoot/junsun-common.ps1"
Push-Location $JunsunRoot
try {
    if ($Instrumented) {
        Assert-Junsun
        & ./gradlew.bat :mobile:assembleSimulation :mobile:assembleSimulationAndroidTest --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Instrumentation build failed.' }
        Invoke-JunsunAdb install -r -g mobile/build/outputs/apk/simulation/mobile-simulation.apk
        Invoke-JunsunAdb install -r mobile/build/outputs/apk/androidTest/simulation/mobile-simulation-androidTest.apk
        $result = Invoke-JunsunAdb shell am instrument -w -r com.altair571.tarmac.simulation.test/com.shilapi.xcertplay.simulationtest.SimulationInstrumentation
        $result | Tee-Object -FilePath dist/logs/instrumentation.txt
        if (($result -join "`n") -notmatch 'junsun.failures=0') { throw 'Instrumentation failed or did not complete.' }
    } else {
        & ./gradlew.bat :common:testSimulationUnitTest --tests '*JunsunSimulationStressTest*' --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Simulation stress tests failed.' }
        if (!$StressOnly) {
            & ./gradlew.bat :shared:testDebugUnitTest :androidauto:testDebugUnitTest :common:testDebugUnitTest :home:testDebugUnitTest :androidauto:lintDebug :mobile:lintDebug :home:lintDebug :maphost:lintDebug :mobile:assembleDebug :home:assembleDebug :maphost:assembleDebug --continue --console=plain
        }
    }
    if ($LASTEXITCODE -ne 0) { throw 'Tests/checks failed. See Gradle reports.' }
} finally { Pop-Location }
