# Tarmac Junsun Edition 0.1.1 — wyniki końcowe

Gałąź `junsun-v1-plus`, baza `49e4b6ecb96ee3cc5b781b86b01001eff32cd852`. Porównanie dotyczy lokalnej implementacji 0.1 zachowanej przed poprawkami, nie opublikowanego wydania ani osobnego commitu. Nie wykonano push.

## CI i porównanie

Uruchomiono pełną komendę z AGENTS.md i `.github/workflows/android.yml` z dodatkowym `--continue`, aby otrzymać także wyniki lint i kompilacji po znanym błędzie testów:

```powershell
.\gradlew.bat :shared:testDebugUnitTest :androidauto:testDebugUnitTest :common:testDebugUnitTest :home:testDebugUnitTest :androidauto:lintDebug :mobile:lintDebug :home:lintDebug :maphost:lintDebug :mobile:assembleDebug :home:assembleDebug :maphost:assembleDebug --continue --stacktrace
```

| Moduł | 0.1 wszystkie | 0.1 PASS | 0.1.1 wszystkie | 0.1.1 PASS | FAIL (obie) | SKIP (obie) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| shared | 1868 | 1863 | 1869 | 1864 | 3 | 2 |
| androidauto | 77 | 77 | 77 | 77 | 0 | 0 |
| common | 1911 | 1911 | 1937 | 1937 | 0 | 0 |
| samples/home | 11 | 11 | 11 | 11 | 0 | 0 |
| **Razem** | **3867** | **3862** | **3894** | **3889** | **3** | **2** |

**Pełne CI nie jest zielone:** pozostają te same trzy błędy testów dowiązań symbolicznych Windows w `AmbientWorkerOwnerLockSymlinkTest`. Wyjątki powstają w `Files.createSymbolicLink` — środowisko nie ma SeCreateSymbolicLinkPrivilege (WinError 1314). Nie zmieniano ani nie pomijano tych testów. Dwa pominięcia w `BydCarPlayCallQuotingTest` wynikają z warunku istnienia `/bin/sh`. Wyniku nie można zastąpić deklaracją PASS; wymagane pozostaje uruchomienie w środowisku obsługującym te przypadki, np. Linux CI.

**Lint: zero błędów.** androidauto: 10 ostrzeżeń; mobile: 20 ostrzeżeń; samples/home: 10 ostrzeżeń; samples/maphost: 2 ostrzeżeń. Wszystkie trzy zadania assembleDebug zakończyły się powodzeniem. `scripts/check_public_tree.py` i `git diff --check` przeszły. Nowa implementacja nie dodaje błędów testów względem 0.1; ograniczenie środowiska pozostaje takie samo.

Log końcowy: `evidence/junsun-0.1.1-final-ci.log` w paczce review. Sumy wszystkich raportów JUnit i liczby lint: `evidence/junsun-0.1.1-ci-summary.json`. Dołączono końcowe XML JUnit i raporty lint. Wyniki 0.1 są zachowane jako osobny log i JSON, żeby nie mylić obu przebiegów.

## Testy stabilizacji

Łącznie **56/56 PASS** w dedykowanej grupie Junsun i pomiarów (0.1: 29/29). Przyrost: **27** testów.

- `JunsunRecoveryRegressionTest`: **44/44 PASS**.
- `JunsunRecoverySettingsTest`: **4/4 PASS**.
- `JunsunStartGateTest`: **5/5 PASS**.
- `RecoveryTimingTest`: **2/2 PASS**.
- `RecoveryAttemptTimingTest`: **1/1 PASS**.

Dziesięć początkowych testów review uruchomionych na kodzie 0.1: **10 nieudanych asercji / 10**, bez błędów kompilacji. Po poprawkach przechodzą. Pełna lista problemów, nazwy testów i kolejność RED → poprawka → PASS znajdują się w [JUNSUN_REVIEW_FIXES.md](JUNSUN_REVIEW_FIXES.md). Dodatkowe testy znalezione podczas stabilizacji mają własne logi RED w paczce. Testy nowego rejestru startów są dodatkowym pokryciem jego kontraktu, nie dowodem, że to API istniało w 0.1.

Porównanie OFF/ON obejmuje oryginalne dopuszczanie automatycznych żądań w OFF, opcjonalne scalanie ich w ON, adopcję ACTIVE, zachowanie budżetu przy zmianie ownera, odrzucanie starych callbacków, trzy warm resume, serię krótkich sesji, ręczny Disconnect, pending auto start, zgodę uprawnień, opóźniony callback P2P, trwały BLOCKED i prawidłowe ControlEnded. OFF pozostawia oryginalne zachowanie — nie przeniesiono poprawki scalania startów na pozostałe platformy.

Test utraty stanu procesu symuluje zniknięcie rezerwacji z pamięci przy zachowanych SharedPreferences. To dowód logiki blokady, nie rzeczywistego ubicia i odtworzenia procesu przez firmware. Pomiary BT/Wi-Fi dotyczą istniejących operacji oczekiwania; testy z kontrolowanym zegarem nie są pomiarami radia.

## Artefakty

Plik: `C:\Users\Adria\tarmac\dist\Tarmac-Junsun-0.1.1-debug.apk`.

- Rozmiar: **26,911,221 bajtów** (25.66 MiB).
- SHA-256: `8b4027adebf67ca7a01cc40183a69a036fe9a493ff9a72d905d2be8604876b00`.
- [Debug APK](dist/Tarmac-Junsun-0.1.1-debug.apk).
- [Paczka GPT review](dist/Tarmac-Junsun-0.1.1-GPT-review.zip).


APK zweryfikowano przez `apksigner verify --verbose`: jeden podpisujący, APK Signature Scheme v2. Metadane bazowe pozostają: applicationId `com.altair571.tarmac.hudtest`, versionCode `45`, versionName `0.5.0-hud-test`. Nazwa 0.1.1 oznacza tę edycję i artefakt. Sprawdzono zgodność sum pliku dist i wyniku mobile assemble. APK nie zawiera `assets/offline-mfi/` ani `assets/android-auto/`; nie dołączano tożsamości runtime i nie zmieniano uwierzytelniania.

Paczka `dist/Tarmac-Junsun-0.1.1-GPT-review.zip` powstała **po zakończeniu końcowego CI**, także przy zachowaniu jawnego wyniku FAILED z przyczyn środowiskowych. Zawiera zmienione źródła i testy, dokumentację, patch upstream → 0.1.1 i 0.1 → 0.1.1, dowody RED, końcowe wyniki CI oraz manifest SHA-256. APK jest udostępniony osobno. ZIP nie zawiera SDK, cache Gradle, keystore, poświadczeń ani zasobów uwierzytelniania.

## Granice weryfikacji

Nie instalowano APK na widocznym przez ADB telefonie ani na radiu. Brak sprzętowego testu Junsun V1 Plus i iPhone'a, zapłonu, długiej jazdy, mikrofonu, kamery MCU, pamięci procesu po wybudzeniu i współpracy z firmware. Nie ingerowano w ZLink, audio/wideo, klawisze, CANBUS ani uwierzytelnianie. Nie dodano WakeLock, WifiLock ani zdarzeń ACC producenta. Auto nie ma deklarowanego wcześniej adaptera CANBUS; przyciski obsługuje radio.

Bez działającego, istniejącego dostawcy uwierzytelniania oraz dostępnego RFCOMM/P2P ten debug APK sam nie zapewni połączenia CarPlay. Przejście testów programowych nie stanowi potwierdzenia stabilności na tym radiu.

Poniżej zachowano historyczne wyniki 0.1; odnoszą się do wcześniejszego APK i wcześniejszej liczby testów.

---


# Tarmac Junsun Edition 0.1 — wyniki testów

Gałąź `junsun-v1-plus`, baza `49e4b6ecb96ee3cc5b781b86b01001eff32cd852`, 29 grudnia 2026 r. Kod i ustawienia opisuje [JUNSUN_CHANGELOG.md](JUNSUN_CHANGELOG.md).

## 1. Odtworzenie na kodzie bazowym

Przed implementacją uruchomiono siedem nowych deterministycznych testów `JunsunRecoveryRegressionTest` na niezmienionym kodzie funkcjonalnym. **Sześć oczekiwań poprawionego zachowania nie przeszło; siódme przeszło.** Błędy były asercjami, nie błędami kompilacji lub transportu. Zachowano lokalnie log `.android-sdk/bootstrap/junsun-baseline.log` i XML `.android-sdk/bootstrap/junsun-baseline-results.xml`.

| Scenariusz | Kod bazowy / OFF | Profil ON |
| --- | --- | --- |
| Wyczerpany budżet, zachowany slot, powrót wybranego iPhone'a | Brak zaplanowanej próby — ACL ignorowany przez hasSession | Jeden request do istniejącego ownera, bez nowego budżetu; duplikaty odrzucone |
| Warm resume istniejącego Home bez sesji | Brak ponownego autoconnect | Jednorazowe wejście przy włączonym connect-on-open, Wireless, wybranym telefonie i braku ręcznej blokady |
| Nowa aktywność przejmuje zatrzymaną sesję | Budżet nowego hosta 0, brak zachowanego startupRetryStopped | Ten sam budżet (5), stan zatrzymania i owner sesji |
| Callback starej aktywności po adopcji | Może wyzerować globalne active mimo nowego ownera | Odrzucony, stan nowego ownera bez zmian |
| Krótkie active→ended | Każde active resetuje ogólny backoff | Trzy krótkie cykle zachowują 2/4/8 s; reset dopiero po stabilności |
| Ręczne Disconnect, potem ACL | Może ponownie otworzyć aplikację | Nie uruchamia automatycznej sesji; jawne Connect odblokowuje |
| ControlEnded po poprawnym bootstrapie przy działającej sesji | PASS: brak pełnego restartu | PASS: zachowane zachowanie |

Są to reprodukcje logiki aplikacji z mockowanym kontrolerem i kontrolowanymi callbackami. Nie są przechwyceniem błędu ZLinka ani dowodem, że radio emituje konkretne zdarzenia. Fixture warm-resume doprecyzowano po pierwszym uruchomieniu, wybierając Wi-Fi Direct, aby dialog niekompletnego manualnego hotspotu nie przesłaniał oczekiwanego startu.

Po dopracowaniu fixture powtórzono siedem scenariuszy w izolowanej kopii źródeł z `git archive HEAD`, bez zmiany gałęzi i bez plików implementacji Junsuna. `OriginalJunsunRegressionTest` ponownie dał **7 przypadków, 6 nieudanych asercji, 1 zaliczony**; przebieg trwał 50 s. Log: `.android-sdk/bootstrap/junsun-original-confirmation.log`; XML: `.android-sdk/bootstrap/original-regression/common/build/test-results/testDebugUnitTest/TEST-com.shilapi.xcertplay.OriginalJunsunRegressionTest.xml`. Potwierdza to reprodukcję także na ostatecznych danych tych siedmiu scenariuszy.

## 2. Końcowy zestaw deterministyczny

**29/29 nowych przypadków zaliczonych w końcowym zestawie celowanym**, zero pominięć. Razem z nimi przeszedł istniejący `HomeLastConnectionProblemTest`, który chroni kolejność pierwszych linii raportu. Log: `.android-sdk/bootstrap/junsun-final-focused.log` (`BUILD SUCCESSFUL`, 24 s).

- `JunsunRecoveryRegressionTest`: 23. Obejmuje siedem scenariuszy, porównanie OFF/ON, trzy krótkie cykle, duplikaty ACL i limit pojedynczej próby, aktywną sesję, trwałą blokadę, przeniesienie oczekującego terminu, anulowanie po ręcznym STOP, zmianę profilu na następnym kontrolerze, timer stabilności po adopcji, późny replay RunningWireless oraz rozróżnienie stanów pending/teardown/łączenie.
- `JunsunRecoverySettingsTest`: 4. Domyślne OFF i wyłączne Advanced, zapis bez reconnect, oznaczenie istniejącego kontrolera przez PendingReconnect bez zmiany aktywnego profilu, bezpieczne pola diagnostyczne oraz trzy układy screenshotów.
- `RecoveryTimingTest`: 2. Sztuczny czas monotoniczny; sumowanie oczekiwań, jedna pierwsza klatka, pomiar przy wyjątku i `unknown` dla nieosiągniętych etapów.

Testy recovery używają `LooperMode.PAUSED`, przesuwania zegara Robolectric, `PausedExecutorService` i mocków `CarPlayController`. Nie czekają rzeczywistych 2/30/60 s i nie otwierają połączenia z telefonem. Nie zmieniono mechanizmu uwierzytelniania ani istniejących testów symlinków.

Dodatkowo przed pełnym CI przeszedł zestaw istniejących testów `WirelessStartupRecoveryTest`, `SmoothVideoHostLifecycleTest`, `PhoneBluetoothReceiverTest`, `SettingsLayoutPolicyTest` i `SettingsTranslationsTest`.

## 3. Pełne CI

Pełny przebieg jest w trakcie przygotowywania końcowego raportu. Wynik będzie uzupełniony po zakończeniu polecenia:

```powershell
$env:JAVA_HOME = (Get-ChildItem .android-sdk/bootstrap/jdk25 -Directory | Select-Object -First 1).FullName
$env:ANDROID_HOME = "$PWD/.android-sdk"
$env:GRADLE_USER_HOME = "$PWD/.gradle"
.\gradlew.bat :shared:testDebugUnitTest :androidauto:testDebugUnitTest :common:testDebugUnitTest :home:testDebugUnitTest :androidauto:lintDebug :mobile:lintDebug :home:lintDebug :maphost:lintDebug :mobile:assembleDebug :home:assembleDebug :maphost:assembleDebug --continue --stacktrace
```

`--continue` pozwala wykonać lint i assemble mimo znanego błędu hosta Windows; nie wyłącza testów ani nie zmienia wyniku nieudanego zadania. Log: `.android-sdk/bootstrap/junsun-ci.log`.

Środowisko: Windows 11 Pro, Temurin JDK 25.0.5.1+2, Gradle wrapper 9.5.0, AGP 9.3.0, Android SDK 37.0, Build Tools 36.0.0, NDK 28.2.13676358. Szczegóły przygotowania są w roadmapie.

Poprzedni pełny przebieg bazowy miał trzy błędy `AmbientWorkerOwnerLockSymlinkTest` — brak uprawnienia Windows SeCreateSymbolicLinkPrivilege/WinError 1314 — i dwa pominięcia `BydCarPlayCallQuotingTest` wymagające `/bin/sh`. Nie oznaczamy ich jako zaliczone i nie ukrywamy filtrem. Nie zmieniano globalnej polityki Windows ani nie instalowano WSL.

## 4. Screenshoty i UI

Wygenerowano w `common/build/reports/junsun-recovery-ui/`:

- `compact-en.png` — 360 dp, 320 dpi, font scale 1,5.
- `full-en.png` — 960 dp, 160 dpi, font scale 1,5.
- `compact-ar-rtl.png` — 360 dp, 320 dpi, font scale 1,5, język arabski.

To widoki nowego przełącznika z istniejącego helpera ustawień, nie zrzuty radia. Sprawdzono ograniczenia zakresu: brak nowego Overview quick setting, karta w Advanced, zachowana obsługa radia i brak własnych tokenów wizualnych. Tekst i opis są dostępne bez ellipsize na kontrolowanych rozmiarach. Wszystkie trzy zrzuty obejrzano wizualnie.

## 5. APK

Artefakt docelowy: `C:\Users\Adria\tarmac\dist\Tarmac-Junsun-0.1-debug.apk`.

Plik skopiowano z `mobile/build/outputs/apk/debug/mobile-debug.apk` po zakończeniu zadania assemble finalnego kodu:

- Rozmiar: **29 735 862 bajty** (około 28,36 MiB).
- SHA-256: `fb3254c6f724ea83cacf13b311ec1730e72dce89af42d7e79cb34dee24782b07`.
- Weryfikacja `apksigner verify --verbose`: **Verifies**, jeden podpisujący, APK Signature Scheme v2.
- ApplicationId: `com.altair571.tarmac.hudtest`; versionCode 45; versionName `0.5.0-hud-test`.
- Brak wpisów `assets/offline-mfi/` i `assets/android-auto/` w ZIP APK.

Nazwa edycji 0.1 nie zmienia bazowego versionCode/applicationId. Zasoby uwierzytelniania nie są dodawane w tym zadaniu. Po zakończeniu całego CI zostanie jeszcze potwierdzona zgodność sum źródłowego i docelowego APK.

## 6. Pozostałe granice

Brak testu na Junsun V1 Plus, brak pomiaru rzeczywistych zdarzeń zapłonu i brak pełnego testu iPhone'a. Nie instalowano APK na widocznym przez ADB telefonie. Nie testowano długiej jazdy, mikrofonu, kamery MCU ani współpracy z fabryczną obsługą przycisków. Nie ingerowano w ZLink, CANBUS, uwierzytelnianie ani parametry audio/wideo.

Przed użyciem w aucie: potwierdzić dostępność RFCOMM i istniejącego dostawcy uwierzytelniania, sprawdzić OFF/ON na tym samym telefonie i firmware, ręczny Disconnect, powrót telefonu, kamerę i trzy kolejne krótkie utraty sesji. Obsługę aplikacji i kontrolowane awarie wykonywać na postoju. Samo przejście nowych testów nie stanowi potwierdzenia stabilności sprzętowej.
