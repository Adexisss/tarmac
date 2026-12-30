# Tarmac Junsun — wyniki na emulatorze

Emulator `Junsun_V1_Plus` (`emulator-5580`): Android 12 / API 31, x86_64, 1280×720, 160 dpi, `pl-PL`, `Europe/Warsaw`. Konfiguracja: [JUNSUN_EMULATOR_SETUP.md](JUNSUN_EMULATOR_SETUP.md). Opis trybu symulacji: [JUNSUN_SIMULATION.md](JUNSUN_SIMULATION.md). To zwykły Android Tablet, nie firmware radia; wyniki nie potwierdzają działania na Junsun V1 Plus ani z iPhone'em.

## Podsumowanie

| Kontrola | Wynik |
| --- | --- |
| Stress test symulacji (`JunsunSimulationStressTest`, A–J × OFF/ON, 1400 cykli) | **20/20 PASS** |
| Instrumentacja na emulatorze (`SimulationInstrumentation`) | **6/6 PASS** (`junsun.failures=0`) |
| Pełne CI z AGENTS.md + `:mobile:assembleSimulation` | **FAILED** — wyłącznie 3 znane testy symlinków Windows (poniżej) |
| Lint | 0 błędów (androidauto 10, mobile 20, samples/home 10, samples/maphost 2 ostrzeżeń) |
| Izolacja APK | debug: brak klas symulatora; simulation: klasy obecne; oba bez zasobów tożsamości |
| Crash buffer logcat po całej sesji | pusty |

## CI

| Moduł | Testy | PASS | FAIL | SKIP |
| --- | ---: | ---: | ---: | ---: |
| shared | 1869 | 1864 | 3 | 2 |
| androidauto | 77 | 77 | 0 | 0 |
| common | 1937 | 1937 | 0 | 0 |
| samples/home | 11 | 11 | 0 | 0 |

Trzy błędy to `AmbientWorkerOwnerLockSymlinkTest` — `Files.createSymbolicLink` bez uprawnienia SeCreateSymbolicLinkPrivilege (WinError 1314). Te same błędy występują na niezmienionym kodzie bazowym; dwa pominięcia `BydCarPlayCallQuotingTest` wymagają `/bin/sh`. Nie są oznaczane jako zaliczone. Potrzebny jest przebieg na Linux CI. Log: `.android-sdk/bootstrap/junsun-emulator-final-ci.log`.

## Instrumentacja

`realHostStart`, `realActivityRecreation`, `pendingRetryAndManualCancel` — każdy dla profilu OFF i ON. Rzeczywisty czas Androida, rzeczywiste `Activity.recreate()`. Log: `dist/logs/instrumentation.txt` (UTF-16).

## Poprawki w tej sesji (dokończenie pracy GPT)

1. **Zrzuty ekranu pokazywały zły ekran.** `main.png`, `advanced.png`, `junsun-profile.png` i `diagnostics.png` przedstawiały panel symulatora zamiast Home i ustawień Tarmac. Przyczyna: panel uruchamiany w trybie `standard` w tym samym zadaniu co Home — każde otwarcie dokładało instancję (było ich 10 nad Home), a `am start` Home tylko wyciągał zadanie na wierzch, z panelem na górze.
   - `common/src/simulation/AndroidManifest.xml`: panel `singleTask` z własnym `taskAffinity`.
   - `JunsunSimulationActivity`: „Ekran aplikacji / ustawienia” przywraca istniejące Home (`NEW_TASK | CLEAR_TOP | SINGLE_TOP`).
   - `scripts/capture-junsun-review.ps1`: `am start -f 0x34000000`, więc strona trafia do `onNewIntent`.
2. **Trwały błąd startu pokazywał „Connection interrupted. Retrying…”.** Symulator wysyłał własny tekst („SIMULATED permanent failure”), którego ekran hosta nie rozpoznawał, więc wybierał ogólny nagłówek mimo stanu BLOCKED. Teraz `PERMANENT_STARTUP_FAILURE` i `TEMPORARY_STARTUP_FAILURE` niosą treść, którą zgłasza produkcyjny kod (`BluetoothLinkCheck.NO_SOCKETS_MARK`, „No AirPlay TCP after CarPlay StartSession”) z dopiskiem `(simulated)`. Ekran przechodzi rzeczywistą ścieżkę błędu (`connection-lost.png`). Kod produkcyjny bez zmian.
3. **`Invoke-JunsunAdb` w Windows PowerShell 5.1** przerywał skrypt, gdy adb pisał postęp na stderr (`NativeCommandError` w `screenshot-capture.txt`). Wynik adb jest teraz oceniany wyłącznie po kodzie wyjścia.
4. Dodano dowody: `dist/logs/logcat-simulation.txt`, `logcat-crash.txt`, `emulator-properties.txt`; odświeżono `apk-isolation.txt` i wszystkie zrzuty.

## Zrzuty (`dist/screenshots/`)

Obejrzane wizualnie: `main` (Home), `advanced` / `junsun-profile` (karta Junsun w Advanced, ON), `diagnostics`, `simulator`, `reconnect` (ekran ponownego łączenia), `connection-lost` (trwały błąd), `simulator-blocked` (stan BLOCKED), cztery rozdzielczości panelu, `simulator-full-font150` i `simulator-compact-font150` (720×1280, 320 dpi). `baseline.png`, `settings-overview.png` i `simulation-initial.png` pochodzą z wcześniejszej sesji.

## Granice

Symulacja wstrzykuje callbacki aplikacji: brak MFi/uwierzytelniania, RFCOMM, Wi-Fi Direct, dekodowania wideo, audio, kamery MCU, ACC producenta i ZLinka. Przed użyciem w aucie nadal obowiązuje lista z [JUNSUN_TEST_RESULTS.md](JUNSUN_TEST_RESULTS.md) (test na radiu, na postoju).
