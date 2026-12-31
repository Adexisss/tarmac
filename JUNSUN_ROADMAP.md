# Tarmac dla Junsun V1 Plus — analiza i plan rozwoju

Aktualizacja 31.12.2026: dane sprzętowe ze zdjęć właściciela są zapisane w
[profilu urządzenia](docs/JUNSUN_DEVICE_PROFILE.md). Poniższa analiza jest historyczna;
MTK/ABI/ekran i raportowane API systemu nie są już wyłącznie hipotezami.

Data analizy: 29 grudnia 2026 r. Baza: commit `49e4b6ecb96ee3cc5b781b86b01001eff32cd852`, gałąź `junsun-v1-plus`, wersja aplikacji w kodzie `0.5.0` (versionCode 45).

## 1. Cel i potwierdzony zakres

Celem jest stabilny, wyłącznie bezprzewodowy Apple CarPlay z iPhone'a na radiu Junsun V1 Plus w Kia Sorento XM 2011. ZLink sporadycznie traci sesję lub nie łączy automatycznie po uruchomieniu auta. Nie ma jeszcze logów wskazujących przyczynę tych zdarzeń.

**Korekta właściciela: zestaw nie ma CANBUS.** Wcześniejsze oznaczenie HY-SS-04A było pomyłką. Przyciski kierownicy obsługuje już samo radio Junsun przez swoje połączenie z autem. Zachowanie tej obsługi jest wymaganiem; budowa własnej obsługi CAN ani zastępowanie działającej konfiguracji przycisków nie są celami projektu.

MT8768 / MT6765 pozostają hipotezami. Nie potwierdzono SoC, MCU, rzeczywistego API Androida, ABI systemu, chipsetu Wi-Fi/BT, firmware ani wersji iOS. Nazwa handlowa radia nie dowodzi zgodności z adapterami TEYES/FYT.

W tym etapie nie zmieniono kodu funkcjonalnego, nie usunięto funkcji, nie instalowano APK na urządzeniu i nie wykonano `git push`. Przygotowanie narzędzi, testy i kompilacja dotyczą oryginalnego kodu. Android Auto i USB pozostają w źródłach, mimo że nie są docelowym sposobem użytkowania.

## 2. Materiały i wiarygodność ustaleń

Podstawą są `AGENTS.md`, `README.md`, `SECURITY.md`, pliki Gradle, manifesty i implementacje modułów oraz dokumenty `docs/BUILD.md`, `INSTALL.md`, `CONNECTION_SETUP.md`, `COMPATIBILITY.md`, `CONNECTION_RELIABILITY.md`, `WIRELESS_DIAGNOSTICS.md`, `ANDROID9_WIFI_DIRECT.md`, `EXISTING_WIFI.md`, `SMOOTH_WIRELESS.md`, `WHEEL_KEY_MAPPING.md`, `TESTING.md`, `BUFFERED_AUDIO.md` i opisy platform TEYES/FYT. Dokumentacja pozostałych funkcji pokazuje zakres integracji BYD, Geely, ekranów dodatkowych, danych auta i eksperymentów Ultra; nie jest dowodem działania na Junsunie.

Rozbieżności dokumentacji z bieżącym kodem:

- `AGENTS.md` i część dokumentacji wskazują `TarmacActivity.kt`. W tej rewizji klasyfikacja ustawień i UI znajdują się w `common/.../DiPlayActivity.kt`; pliku `TarmacActivity.kt` nie ma.
- `docs/BUILD.md` podaje stare applicationId `com.shihab.diplay`. Bieżące `mobile/build.gradle.kts` określa release `com.altair571.tarmac`, debug `com.altair571.tarmac.hudtest`. Nie należy mylić applicationId z namespace `com.shilapi.xcertplay`.
- Część instrukcji i wyników walidacji dotyczy wersji 0.2.x; nie stanowi bieżącego wyniku testów 0.5.0.
- Kod nadal zawiera backend `LocalOnlyHotspotManager`, mimo że `INSTALL.md` opisuje usunięcie tej opcji z konfiguracji użytkownika i migrację do hotspotu radia.
- `SECURITY.md` opisuje brak automatycznego importu zasobów, natomiast aktualny skrypt `mobile` rozpoznaje kompletną lokalną tożsamość w ignorowanym `local-auth/`. Przy ocenie konkretnego APK rozstrzyga rzeczywisty build i zawartość artefaktu.
- `WIRELESS_DIAGNOSTICS.md` opisuje zwalnianie Bluetooth także w awaryjnym handoff. Bieżący `handleWirelessHandoffTimeout()` zachowuje bootstrap BT jako jedyny kanał iAP2, dopóki tunel go nie zastąpi. Raport poniżej opiera się na tej implementacji.

## 3. Architektura repozytorium

| Moduł / obszar | Odpowiedzialność | Znaczenie dla Junsuna |
| --- | --- | --- |
| `mobile` | Główna aplikacja, manifest, warianty, zasoby uwierzytelniania i podpis APK | Docelowy instalator `mobile-debug.apk`; minSdk 24, target/compile SDK 37 |
| `common` | UI, ustawienia, cykl życia ekranu CarPlay, serwis sesji, autostart, diagnostyka, integracje producentów | Większość przyszłej adaptacji zachowania startu/wybudzania |
| `shared` | Kontroler sesji, iAP2, Bluetooth RFCOMM, sieć, AirPlay, multimedia, MFi, ADB, integracje samochodowe | Rdzeń bezprzewodowego CarPlay |
| `androidauto` | Odrębny protokół AAP, USB/wireless AA, TLS, multimedia i serwis | Poza celem użytkowym, nadal zależność `common` i część CI |
| `automotive` | Osobna aplikacja Android Automotive odziedziczona po xcertplay | Nie jest aplikacją do zwykłego radia Junsun; minSdk 28 |
| `samples/home` (`:home`) | Opcjonalny launcher Tarmac Home | Nie jest wymagany; minSdk 30 |
| `samples/maphost` (`:maphost`) | Przykładowy odbiornik mapy z Tarmaca | Nie jest wymagany; minSdk 30 |
| `shared/src/main/jni` | JNI I2C, diagnostyka radia hotspotu, SpeexDSP do echa | NDK 28.2; ABI arm64-v8a, armeabi-v7a, x86, x86_64 |
| `scripts`, `.github`, `docs`, `site` | Narzędzia pomocnicze, CI, dokumentacja, strona | Kontrola drzewa publicznego i odtwarzalna walidacja |

Zależności: `mobile → common → shared`; `common → androidauto → shared`. `automotive` używa `common/shared`. Sample komunikują się z funkcjami udostępniania mapy przez Android IPC. UI jest w dużej części budowane programowo z widoków Androida; obecność zależności Compose nie oznacza, że cała aplikacja jest napisana w Compose. Protokół i polityki są oddzielone od renderera oraz części integracji producenta, lecz `CarPlayController`, `CarPlayHostActivity` i `DiPlayActivity` są dużymi punktami integracyjnymi wymagającymi ostrożności przy przyszłych zmianach.

Przepływ bezprzewodowy:

```text
Uruchomienie / wybrany iPhone / Bluetooth ACL
  → DiPlayActivity i CarPlayHostActivity
  → CarPlayController + dostępny dostawca uwierzytelniania
  → przygotowanie sieci: hotspot radia / Wi-Fi Direct / istniejący LAN
  → Bluetooth RFCOMM + iAP2: identyfikacja, uwierzytelnianie, przekazanie sieci
  → Bonjour/mDNS + punkt TCP AirPlay
  → sesja AirPlay i tunel iAP2 przez Wi-Fi
  → AndroidMediaSink: obraz, audio, dotyk i mikrofon
```

Bluetooth jest potrzebny do zestawienia połączenia, nawet jeśli właściwe multimedia płyną przez Wi-Fi. Samo działanie rozmów lub muzyki w aplikacji Bluetooth radia nie dowodzi dostępności RFCOMM dla Tarmaca. `CarPlayVpnService` obsługuje także lokalny bezprzewodowy listener; tunel VPN/NCM i zgoda VPN dotyczą ścieżki przewodowej, a nie serwera VPN w internecie.

## 4. Mapa odpowiedzialnych plików

Ścieżki w tabeli są względne do repozytorium. Skróty: `C = common/src/main/java/com/shilapi/xcertplay`, `S = shared/src/main/java/com/shilapi/xcertplay`.

| Funkcja | Główne pliki / klasy | Rola |
| --- | --- | --- |
| Wireless CarPlay | `S/orchestration/CarPlayController.kt`, `CarPlayRuntimeConfig.kt`, `WirelessConnectionProof.kt`; `S/transport/Iap2WirelessControlClient.kt`, `Iap2LinkEngine.kt`; `S/airplay/AirPlaySession.kt` | Orkiestracja, identyfikacja, przejście BT→Wi-Fi, sesja multimedialna |
| Bluetooth | `S/transport/BluetoothRfcommDuplexStream.kt`, `BluetoothRadioCheck.kt`, `BluetoothLinkCheck.kt`; `S/BluetoothDiagnosticSnapshot.kt`; `C/DiPlayBluetooth.kt`, `PhoneBluetoothReceiver.kt`, `WirelessPermissions.kt` | Gniazda RFCOMM, kontrola radia i atrap transportu, wybór iPhone'a, uprawnienia i zdarzenia ACL |
| Wi-Fi Direct | `S/network/WifiP2pGroupManager.kt`, `WifiP2pChannels.kt`, `WifiP2pLegacyChannels.kt`, `P2pConfigBuildDiagnostics.kt` | Grupa P2P, dobór kanału, ścieżki starego Androida, własność i sprzątanie grup |
| Hotspot | `S/network/WirelessHotspotManager.kt`, `ManualHotspotManager.kt`, `ManualHotspotReadiness.kt`, `ManualHotspotInterfaces.kt`, `CarHotspotTethering.kt`, `CarHotspotSettings.kt`, `CarHotspotStatus.kt`, `CarHotspotAdbFallback.kt`; `C/CarHotspotSetup.kt` | Podłączenie do AP radia, stabilność interfejsu/adresu, opcjonalne uruchamianie hotspotu |
| Inne sieci i discovery | `S/network/ExistingWifiManager.kt`, `LocalOnlyHotspotManager.kt`, `CarPlayBonjour.kt`, `CarPlayVpnService.kt`, `HotspotAddressRecovery.kt` | Same LAN, istniejący backend LOHS, mDNS i TCP związane z właściwym interfejsem/adresem |
| Autoconnect | `C/DiPlayBootstrap.kt` (`DiPlayPreferences`), `DiPlayActivity.kt`, `PhoneBluetoothReceiver.kt`, `CarStartLaunch.kt`, `CarPlayScreen.kt` | Oddzielne preferencje startu aplikacji, łączenia po otwarciu, domyślnego transportu i zdarzenia wybranego telefonu |
| Reconnect | `C/CarPlayHostActivity.kt`, `WirelessStartupRetryBudget.kt`, `PendingReconnect.kt`; `S/network/WirelessStartupPolicy.kt`; `S/orchestration/CarPlayController.kt` | Backoff, limity błędów startu, przebudowa stosu, odrzucanie spóźnionych callbacków |
| Boot Androida | `C/BootReceiver.kt`, `StartupDiagnosticSnapshot.kt`, `CarStartLaunch.kt`; manifesty `common` i `mobile` | `BOOT_COMPLETED`, zapis próby startu; receiver aktywowany w aplikacji `mobile` |
| Wybudzanie / utrzymanie | `C/headunit/HeadUnitSignalMonitor.kt` (`AccWakePolicy`), `HeadUnitPlatform.kt`, `SpdTeyesPlatform.kt`, `FytSyuPlatform.kt`; `C/DiPlaySessionService.kt`; `CarPlayBackgroundSession` w `CarPlayHostActivity.kt` | ACC na znanych platformach, foreground service, przejęcie istniejącej sesji przez ekran |
| Audio | `S/media/AndroidMediaSink.kt`, `MediaAudioBuffer.kt`, `NavigationPlayback.kt`, `NavigationPromptFocus.kt`, `LegacyAudioFallback.kt`; `S/airplay/AudioStream.kt`, `BufferedAudioStream.kt`; `S/telecom/PhoneAudioRoute.kt` | AudioTrack, focus, bufory, nawigacja, rozmowy i powrót muzyki |
| Mikrofon | `S/media/MicrophoneUplink.kt`, `MicrophoneCaptureStats.kt`, `MicrophoneOpusEncoder.kt`, `SoftwareOpusEncoder.kt`, `SpeexEchoCanceller.kt`, `VoiceFilter.kt`; `S/airplay/MicrophoneStart.kt`, `MicrophonePacketizer.kt` | AudioRecord, kodowanie uplink, diagnostyka ciszy i opcjonalna obróbka rozmów |
| Wideo / MTK | `S/media/AndroidMediaSink.kt`, `MediaCodecSupport.kt`, `MediaCodecStartup.kt`, `MtkDecoderTuning.kt`, `VideoBacklogRecovery.kt`; `C/CarPlayVideoSurface.kt` | MediaCodec, Surface/Texture, możliwości dekodera i istniejące strojenie MTK |
| Diagnostyka | `C/DiPlayActivity.kt` (`diagnosticReportText`), `DiagnosticExportStore.kt`, `DiagnosticReportProvider.kt`, `DiagnosticRedactor.kt`, `AsyncDiagnosticLog.kt`, `SessionLogFile.kt`, `ProcessExitDiagnostics.kt`; `S/network/WirelessStartupDiagnostics.kt`, `WirelessReceiveDiagnostics.kt`; `S/orchestration/ConnectionIoDiagnostics.kt`, `ConnectionFailureCause.kt` | Raport TXT, etapy startu, błędy transportu, klatki/audio, śmierć procesu, redakcja danych |
| Przyciski kierownicy | `C/WheelKeyService.kt`, `WheelKeyMap.kt`, `WheelKeyLog.kt`, `CarPlayMediaKeys.kt`, `CarPlayRemoteKeys.kt`, `CarPlayHostActivity.kt` (`dispatchKeyEvent`), `C/headunit/HeadUnitWheelKeys.kt` | Istniejące wejścia klawiszy i opcjonalne uczenie; dla tego auta najpierw zachować obsługę radia |
| Uwierzytelnianie | `S/mfi/*`, `S/orchestration/CarPlayRuntimeConfig.kt`, `C/DiPlayBootstrap.kt`, `C/headunit/HeadUnitMfiChip.kt`, `mobile/build.gradle.kts` | Wybór dostawcy, ładowanie lokalnej tożsamości lub komunikacja z koprocesorem; niezależne od podpisu APK |

## 5. Istniejące mechanizmy odporności i reconnect

### Start połączenia

`WirelessStartupPolicy` definiuje gotowość hotspotu do 15 s, próbkowanie co 250 ms i trzy zgodne próbki interfejsu/adresu. Watchdog pierwszego TCP ma 30 s i jest powiązany z wysłaniem StartSession oraz tożsamością listenera. Nie należy traktować tych czasów jako całkowitego czasu uruchomienia CarPlay.

`WirelessStartupRetryBudget` dopuszcza pięć ponowień błędów sklasyfikowanych jako przejściowe, z opóźnieniami 2, 4, 8, 16 i 30 s. Po wyczerpaniu pokazuje Retry. Błąd konfiguracji hotspotu, Bluetooth niedostępny dla aplikacji i odmowa wyłączenia hotspotu kolidującego z P2P zatrzymują takie ponawianie. Ręczne Retry zeruje budżet. Pierwsza wyświetlona klatka rozpoczyna pomiar stabilności; budżet resetuje się po 60 s stabilnej sesji.

### Utrata działającej sesji

`CarPlayHostActivity.reconnectAfterLoss()` ma osobny licznik i backoff od 2 s do 30 s. Dla błędu tunelu AirPlay iAP opóźnienie wynosi 15 s. Limit pięciu prób nie obejmuje automatycznie wszystkich rodzajów utraty sesji. Zdarzenie włączenia Bluetooth może przyspieszyć oczekującą próbę, jeśli powodem był wyłączony adapter.

`restartCarPlay()` zamyka kontroler i renderer poza wątkiem UI, czeka do 4 s na teardown kontrolera i uruchamia aktualną konfigurację. Znaczniki generacji, właściciel sesji i flagi zamykania ograniczają wyścigi. Otwarty panel ustawień odracza recovery; zakończenie tego panelu może wznowić próbę. Powrót tej samej próby do działania może anulować zbędną przebudowę.

`CarPlayController.restartWireless()` pozwala przebudować część bezprzewodową. Zmiana sieci/adresu w `ExistingWifiManager` uruchamia tę ścieżkę. `FirstTcpWatchdog` oraz `HotspotAddressRecovery` obsługują brak TCP i dobór rodziny adresów; samo utworzenie AP nie jest sukcesem CarPlay.

### Przejście Bluetooth → Wi-Fi

Watchdog handoff ma 45 s. Zwykła ścieżka czeka na gotowy tunel iAP2 i zwalnia transport bootstrap Bluetooth. Wariant awaryjny wymaga wyrenderowanej klatki, zanim zachowa sesję bez gotowego tunelu; jest osobno oznaczony jako fallback i pozostawia Bluetooth dla sterowania iAP2. Nie zapisuje takiej sesji jako pełnego potwierdzenia konfiguracji kanału. Sam fakt otwarcia TCP albo utworzenia AirPlaySession nie dowodzi działającego obrazu.

### Ochrona cyklu życia i radia

`CarPlayBackgroundSession` zachowuje kontroler i sink w procesie przy zmianie ekranu. `DiPlaySessionService` utrzymuje powiadomienie foreground, ale zwraca `START_NOT_STICKY`; nie odtwarza samodzielnie całej sesji po zabiciu procesu. Ekran CarPlay ustawia `FLAG_KEEP_SCREEN_ON`. Wyszukiwanie w analizowanych źródłach nie wykazało osobnego mechanizmu WakeLock/WifiLock utrzymującego sesję. Nie jest to dowód, że należy taki lock dodać: najpierw trzeba zmierzyć zachowanie Junsuna przy ACC off i pobór energii.

`PhoneBluetoothReceiver` uruchamia łączenie tylko dla wybranego iPhone'a, bez już istniejącej sesji; tłumi serię zdarzeń przez 15 s. Android 10+ może blokować otwieranie aktywności z tła; kod dodaje powiadomienie, gdy aplikacja nie ma zgody na nakładki. `BootReceiver` obsługuje pełny boot. `AccWakePolicy` rozpoznaje zmianę ACC off→on i czeka na koniec cofania, ale otrzymuje sygnały tylko z rozpoznanej platformy i działającego procesu. Obecna lista adapterów to TEYES SPD i FYT/SYU; brak adaptera Junsun.

`WifiScanPause` może wstrzymać automatyczne szukanie sieci przy P2P przez wcześniej zatwierdzone lokalne ADB. Ma współdzielone dzierżawy, trwały znacznik odzyskiwania i ponawianie przywracania. Nie jest potrzebny dla ręcznego AP/Same LAN i nie dowodzi usunięcia zakłóceń na Junsunie. `WifiP2pGroupManager` nie powinien usuwać cudzych grup ani profili. Zapamiętywanie kanału wymaga dowodu rzeczywistej sesji, nie samego hotspotu.

## 6. Uwierzytelnianie własnej kompilacji

Zwykły debug APK można zbudować bez tożsamości akcesorium, ale taka kompilacja samodzielnie nie ukończy uwierzytelniania CarPlay. Podpis Android APK i tożsamość akcesorium Apple to dwa różne wymagania. Własny keystore podpisujący aplikację nie zastępuje MFi; syntetyczne tożsamości testowe też nie stanowią dowodu akceptacji przez iPhone'a.

Projekt przewiduje dostawców lokalnego, CH341 USB + koprocesor, I2C oraz zdalnego. Główna aplikacja ma bootstrap lokalnych plików `offline-mfi/identity.pk8` i `certificate.p7b`; skrypt budowania potrafi włączyć jawnie dostarczone zasoby przez `DIPLAY_AUTH_ASSETS_DIR` albo kompletny `local-auth/`. Zadanie `:mobile:assembleStandaloneDebug` sprawdza ich obecność. To opis istniejącej integracji; w tej analizie nie pobierano ani nie pozyskiwano tożsamości z firmware, ZLinka lub cudzych APK.

Dokumentacja projektu deklaruje eksperymentalną tożsamość w publicznych release APK oraz brak certyfikacji Apple. Dostępność release nie oznacza, że tożsamość jest w publicznych źródłach albo będzie akceptowana przez przyszły iOS. Lokalny dostawca sprawdza spójność materiału, nie zaufanie iPhone'a. Zasoby w APK mogą zostać wyodrębnione przez odbiorcę; repozytorium i raporty nie powinny zawierać kluczy ani pairing records.

Apple wymienia CarPlay, iAP2 i koprocesory uwierzytelniające jako technologie programu MFi, obejmującego specyfikacje, komponenty i proces certyfikacji: [Apple — How the Program Works](https://mfi.apple.com/en/how-it-works). Docelowy wybór autoryzowanego dostawcy/tożsamości jest warunkiem testu połączenia własnego APK.

Nie ma dowodu, że Junsun udostępnia aplikacjom swój koprocesor. Istniejące ścieżki TEYES/FYT z uprawnieniami root/I2C nie potwierdzają tego dla MediaTeka. Działający ZLink nie dowodzi dostępu Tarmaca do jego dostawcy. Nie planować modyfikacji zabezpieczeń, wydobywania kluczy ani zmiany SELinux w celu uruchomienia testu.

## 7. Kompatybilność i możliwe przyczyny problemów

| Ryzyko | Co wiadomo | Jak rozstrzygnąć |
| --- | --- | --- |
| Producentowy Bluetooth poza stosem Androida | Projekt wykrywa firmware z pozornie działającymi gniazdami lub brakiem socket managera; potwierdzono to na innych radiach | Diagnostyka adaptera, sparowanych urządzeń i rzeczywistej wymiany iAP2. Działanie HFP/A2DP nie wystarcza |
| Brak RFCOMM | Może uniemożliwić bezprzewodowy Tarmac niezależnie od reconnect | To warunek stop/go. Ponieważ właściciel wymaga wyłącznie wireless, USB do iPhone'a nie spełnia celu |
| Konflikt ZLink / Tarmac | Dwa odbiorniki mogą przejmować telefon i zasoby audio/BT/Wi-Fi | Porównanie pojedynczych aktywnych aplikacji, bez kasowania danych i konfiguracji ZLinka |
| Boot różny od wznowienia ACC | Radio może usypiać Androida zamiast go restartować | Osobne logi zimnego bootu i wznowienia, stan procesu i interfejsów, polityka autostartu Junsuna |
| Jedno radio Wi-Fi, skanowanie, współbieżność AP/STA/P2P | W innych autach powoduje przerwy; brak pomiaru Junsuna | Porównać AP i P2P, kanał/frequency, RSSI jeśli dostępne, straty pakietów i okresowość przerw |
| Obsługa 5 GHz | Klient 5 GHz nie gwarantuje AP/P2P 5 GHz | Odczytać rzeczywistą częstotliwość, porównać do żądanej; nie zakładać kanału na podstawie SoC |
| Automatyczne dołączenie iPhone'a do AP | SSID/hasło to nie wszystkie warunki firmware/AP | Oddzielić uwierzytelnianie BT, dołączenie sieci, Bonjour, TCP, SETUP i pierwszą klatkę |
| Dekoder MTK | Istnieje `MtkDecoderTuning`, z fallbackiem trybów legacy OMX i doborem Codec2 low latency | Porównać ustawienie wyłączone/włączone po bazowym teście, zapisać nazwę dekodera, czasy i klatki |
| Mikrofon zarezerwowany dla usług producenta | Nie potwierdzono routingu AudioRecord ani dostępu do zewnętrznego mikrofonu | Test Siri, rozmowy i powrotu muzyki; źródło nagrywania, RMS/cisza, focus i echo |
| Przyciski obsługiwane przez radio | Potwierdzone przez właściciela; brak CANBUS | Test regresji istniejących przycisków, bez przejmowania ich przez accessibility na początek |
| Nieznana architektura systemu / API | 64-bitowy SoC może mieć 32-bitowy Android | `ro.product.cpu.abilist`, `ro.build.version.sdk`, fingerprint; `home/maphost` wymagają API 30, główna aplikacja API 24 |
| Zasilanie, termika, presja pamięci | Brak danych z auta; możliwe źródła utraty procesu/radia | Skorelować czas awarii z exit reason, temperaturą dostępną z systemu i wznowieniem zasilania |

Brak CANBUS nie blokuje podstawowego wireless CarPlay. Ogranicza założenia o odczycie danych samochodu; nie należy oferować fikcyjnych danych auta, sygnału ACC przez CAN, HUD ani sterowania klimatem. Wybudzanie może pochodzić z samego firmware/MCU radia i wymaga osobnego rozpoznania.

## 8. Środowisko i odtwarzalna walidacja

Host: Windows 11 Pro 10.0.26300, AMD Ryzen 5 7600, 6 rdzeni / 12 wątków, około 30,9 GiB RAM (około 15,1 GiB wolne w chwili odczytu), około 187,7 GiB wolnego miejsca na C:. Zasoby wystarczają do kompilacji i testów hosta. Początkowy odczyt CIM był blokowany w sandboxie; pomiar wykonano po zatwierdzeniu dostępu narzędzia.

Na początku `java`, `adb`, `sdkmanager` nie były w PATH i `JAVA_HOME` / `ANDROID_HOME` nie były ustawione. Znaleziono inne środowisko w `C:/Users/Adria/tv-home`: JDK 17.0.21.1+2, cmdline-tools 12.0, platforma i build-tools 34. Nie spełniało ono wymagań Tarmaca. Nie modyfikowano tamtych plików.

Przygotowano izolowane, ignorowane środowisko w `.android-sdk/` oraz cache Gradle w `.gradle/`. JDK Temurin 25.0.5.1+2 pobrano z oficjalnego API Adoptium, a Gradle 9.5.0 przez wrapper z kontrolą SHA-256 określoną w repozytorium. Skopiowano lokalne cmdline-tools i przez `sdkmanager` zainstalowano `platforms;android-37.0`, `build-tools;36.0.0`, `ndk;28.2.13676358`, `platform-tools`. Utworzono ignorowany `local.properties` ze ścieżką SDK. Nie zmieniano globalnego PATH ani domyślnej Javy innych projektów.

Wersje projektu: AGP 9.3.0, plugin Compose Kotlin 2.2.10, Java źródłowa/bytecode 11, JDK uruchamiający Gradle 25. Wbudowany Kotlin Gradle 2.3.20 to osobna wersja od pluginu aplikacji. Platform-tools: ADB 1.0.41 / 37.0.3-16887417. Narzędzia SDK: [Android Developers](https://developer.android.com/studio); dystrybucje JDK: [Adoptium](https://adoptium.net/temurin/releases/?os=windows).

ADB wykrył Samsung SM-J530F; nie wykrył radia Junsun. Nie wykonywano instalacji ani komend zmieniających konfigurację telefonu. Testy hosta i build nie weryfikują działania w aucie.

Odtworzenie środowiska w PowerShell z katalogu repozytorium:

```powershell
$env:JAVA_HOME = (Get-ChildItem .android-sdk/bootstrap/jdk25 -Directory | Select-Object -First 1).FullName
$env:ANDROID_HOME = "$PWD/.android-sdk"
$env:GRADLE_USER_HOME = "$PWD/.gradle"
.\gradlew.bat --version
.\gradlew.bat :shared:testDebugUnitTest :androidauto:testDebugUnitTest :common:testDebugUnitTest :home:testDebugUnitTest :androidauto:lintDebug :mobile:lintDebug :home:lintDebug :maphost:lintDebug :mobile:assembleDebug :home:assembleDebug :maphost:assembleDebug --stacktrace
```

Początkowa próba bez konfiguracji zakończyła się błędem braku JAVA_HOME/Javy; to problem środowiska, nie wynik testów. Po przygotowaniu narzędzi wykonano pełne polecenie CI z AGENTS: zakończyło się `BUILD FAILED` po 13 min 9 s, wyłącznie z powodu trzech testów symlinków w `shared`. Następnie osobno dokończono cały zestaw lint i assemble z tego polecenia: `BUILD SUCCESSFUL` w 6 s. Żaden test nie był wyłączany. Łącznie: **3838 przypadków, 3833 zaliczone, 3 błędy środowiska, 2 pominięcia**. Pełne CI nie jest zielone.

| Kontrola | Wynik bieżącej analizy |
| --- | --- |
| `scripts/check_public_tree.py` | PASS — brak kontenerów poświadczeń i bloków kluczy w publicznym drzewie |
| `:shared:testDebugUnitTest` | 1866 przypadków: 1861 zaliczonych, 3 błędy środowiska, 2 pominięte |
| `:androidauto:testDebugUnitTest` | 77/77 zaliczonych |
| `:home:testDebugUnitTest` | 11/11 zaliczonych |
| `:common:testDebugUnitTest` | 1884/1884 zaliczonych |
| `:androidauto:lintDebug` | PASS, 0 błędów, 10 ostrzeżeń |
| `:mobile:lintDebug` | PASS, 0 błędów, 20 ostrzeżeń |
| `:home:lintDebug` | PASS, 0 błędów, 10 ostrzeżeń |
| `:maphost:lintDebug` | PASS, 0 błędów, 2 ostrzeżenia |
| `:mobile:assembleDebug`, `:home:assembleDebug`, `:maphost:assembleDebug` | PASS, trzy debug APK |
| `git diff --check` | PASS |

Trzy błędy `AmbientWorkerOwnerLockSymlinkTest` następują w `Files.createSymbolicLink()`, przed weryfikacją logiki blokady. XML zawiera komunikat „Klient nie ma wymaganych uprawnień”. Niezależna lokalna próba potwierdziła `WinError 1314`, a token procesu nie zawiera `SeCreateSymbolicLinkPrivilege`. Nie modyfikowano testów ani nie pomijano tej klasy. Nie zmieniano globalnej polityki uprawnień Windows. WSL nie jest zainstalowany. Dokończenie pełnego zielonego przebiegu wymaga uruchomienia tych testów w środowisku ze zgodą na symlinki, np. na przewidzianym przez CI hoście Linux albo w odpowiednio uprawnionej sesji Windows. Prawo tworzenia symlinków opisuje [Microsoft Learn](https://learn.microsoft.com/en-us/previous-versions/windows/it-pro/windows-10/security/threat-protection/security-policy-settings/create-symbolic-links).

Dwa pominięcia w `shared` należą do `BydCarPlayCallQuotingTest`: kod ma warunek `assumeTrue(File("/bin/sh").exists())`, niespełniony na tym Windows. Obecność Git `sh.exe` nie zmienia tego warunku; obsługa `DIPLAY_TEST_SHELL` opisana w TESTING nie obejmuje tej klasy. Pominięcia nie oznaczają zaliczenia testów.

Główne APK: `mobile/build/outputs/apk/debug/mobile-debug.apk`, 26 888 825 bajtów, SHA-256 `a18fa49514dda0d8a815d2b7cb85fb991703193b116b7b436e6f5b2e628c2245`. Metadane potwierdzają `com.altair571.tarmac.hudtest`, versionCode 45, `0.5.0-hud-test`, minSdk 24. Inspekcja nazw wpisów ZIP potwierdziła brak `assets/offline-mfi/` i `assets/android-auto/`. To APK źródłowe bez tożsamości runtime, nie samodzielny instalator gotowy do połączenia CarPlay. Szczegółowe lokalne logi są w `.android-sdk/bootstrap/ci.log` i `build-lint.log`; raporty HTML/XML znajdują się w katalogach `build/reports` i `build/test-results` odpowiednich modułów. Wyniki nie trafiają do Git.

Szczegółową analizę dziewięciu scenariuszy cyklu życia i projekt opcjonalnego, domyślnie wyłączonego profilu opisuje [JUNSUN_RECOVERY_ANALYSIS.md](JUNSUN_RECOVERY_ANALYSIS.md). Profil pozostaje projektem; nie wdrożono zmian funkcjonalnych ani zmian uwierzytelniania.

## 9. Plan wdrożenia według priorytetu

### P0 — potwierdzić wykonalność wireless

1. Zebrać odczyty z radia: model/board, fingerprint, SDK, ABI, SoC, wersja MCU, lista producentowych usług BT i ustawienia startu. Dane identyfikujące urządzenie zachować lokalnie; nie potrzeba roota ani modyfikacji MCU do pierwszej diagnozy.
2. Sprawdzić dostęp do prawdziwego RFCOMM i ukończenie bootstrap iAP2. Jeżeli firmware nie udostępnia tego aplikacjom, odnotować blokadę wireless i przerwać projektowanie pętli ponawiania jako rozwiązania tego problemu.
3. Ustalić dostępny autoryzowany sposób uwierzytelniania własnego APK; build source-only jest testem kompilacji, nie gotowym zamiennikiem ZLinka.
4. Zachować obecną konfigurację ZLink i przycisków. W próbie Tarmaca uruchamiać jedną aplikację projekcji. Nie odinstalowywać ani nie czyścić danych aplikacji fabrycznej.

Kryterium przejścia: własne APK przechodzi uwierzytelnianie, renderuje obraz, odtwarza audio i ma działający mikrofon w co najmniej jednej konfiguracji wireless na tym konkretnym radiu.

### P1 — zmierzyć awarie i dobrać transport

1. Ustawić jawnie domyślny transport Wireless i wybrać jeden iPhone. Osobno sprawdzić Connect on open, Open after boot i Connect on phone Bluetooth. Nie włączać eksperymentów BYD/FYT/Ultra.
2. Zacząć od hotspotu radia, jeżeli jest dostępny i stabilny; preferencję pasma oprzeć na rzeczywistym pomiarze. Porównać z P2P, a w kontrolowanym teście z Same LAN. Nie zakładać, że automatyczne sterowanie hotspotem BYD zadziała na Junsunie.
3. Zapisywać oś czasu: start procesu → BT → gotowość interfejsu → uwierzytelnianie → StartSession → TCP → tunel → pierwsza klatka/audio. Dodać do przyszłej diagnostyki przyczynę i numer retry, źródło uruchomienia oraz monotoniczne czasy od wybudzenia, jeśli obecne raporty nie wystarczą.
4. Dla ZLinka i Tarmaca zbierać oddzielne obserwacje. Zgodny objaw nie oznacza wspólnego błędu implementacji. Raport po awarii eksportować przed kolejnymi zmianami ustawień.

Kryterium przejścia: da się wskazać etap zatrzymania i odtworzyć typowy błąd lub udokumentować stabilny przebieg z logiem.

### P2 — start i powrót po uśpieniu Junsuna

1. Potwierdzić, czy radio wysyła BOOT_COMPLETED, czy tylko wznawia proces. Sprawdzić fabryczne zezwolenie na autostart i uruchamianie aplikacji po ACC.
2. Dopiero po zebraniu rzeczywistych sygnałów firmware zaprojektować adapter Junsun zgodny z `HeadUnitPlatform`, jeśli istniejące ogólne wejścia i ustawienia radia nie wystarczą. Nie zgadywać nazw broadcastów i nie utożsamiać Junsuna z FYT/TEYES.
3. Oczekiwanie na gotowość BT/AP powinno reagować na stan, mieć termin zakończenia i dawać jeden koordynowany start. Zachować anulowanie starych generacji i ręczne Disconnect; nie nakładać drugiego harmonogramu na istniejący reconnect.
4. Rozważyć przeniesienie koordynacji odzyskiwania z aktywności do komponentu sesji tylko wtedy, gdy test wykaże utratę recovery po zmianie cyklu życia. Obecny foreground service nie jest trwałą maszyną odtwarzania sesji.

Kryterium przejścia: po pełnym starcie i po uśpieniu działa jeden przebieg autoconnect, bez ręcznego otwierania aplikacji, o ile iPhone jest dostępny i firmware na to pozwala.

### P3 — stabilność audio, mikrofonu i obrazu

1. Baza pomiarowa: H.264, 30 fps, rozdzielczość dopasowana do rzeczywistego ekranu, bez supersamplingu i obrotu. To propozycja konfiguracji testu, nie wykonana zmiana domyślnych ustawień.
2. Porównać straty pakietów i czasy dekodowania, zanim zwiększy się bufory. Większy bufor nie odbuduje utraconych danych i zwiększa opóźnienie.
3. Sprawdzić istniejące MTK tuning i jego fallback, zamiast dodawać drugi zestaw vendor keys. HEVC, Smooth video, buffered music i obróbkę echa testować pojedynczo dopiero po stabilnej bazie.
4. Sprawdzić media/navigation/voice routing, Siri, połączenie przychodzące i wychodzące, koniec rozmowy, odzyskanie focus i muzyki, mikrofon w tle oraz po wznowieniu.
5. Zmierzyć rzeczywistą pamięć, CPU, backlog klatek i termikę. Ograniczać koszt na podstawie danych; nie usuwać funkcji spoza scenariusza wireless.

### P4 — regresja i utrzymanie

Zachować natywną obsługę przycisków radia. Sprawdzić głośność, następny/poprzedni utwór, play/pause, rozmowy i Siri, jeśli przyciski mają takie role. Dopiero brakująca funkcja uzasadnia opcjonalne mapowanie Tarmaca. Nie przechwytywać drugi raz działających klawiszy ani wymagać CANBUS.

Każda przyszła zmiana wymaga pełnego CI z `AGENTS.md` i testu odpowiedniej granicy: retry/cancel, spóźniony callback, zmiana adresu, sleep/wake, audio route. Nowe ustawienia muszą przestrzegać kategorii, tłumaczeń, zgody na reconnect i zasad wyglądu; zmiany layoutu wymagają zrzutów określonych w AGENTS. Nie są potrzebne w bieżącym etapie dokumentacyjnym.

## 10. Macierz odbioru na docelowym radiu

Wszystkie pozycje sprzętowe mają obecnie status **NIE TESTOWANO**. Obsługę aplikacji i wymuszanie awarii wykonywać na postoju. Przy zwykłej jeździe zbierać wyłącznie pasywne obserwacje.

| Próba | Proponowana liczba / czas | Warunek zaliczenia |
| --- | --- | --- |
| Pierwsza konfiguracja | Jedna zachowana instalacja i osobno świeża, jeśli potrzebna | Uwierzytelnienie, obraz, dotyk, dźwięk, Siri |
| Zimny boot | 10 startów | Autoconnect bez ręcznej ingerencji; zapis mediany i p95 czasu do obrazu |
| Wznowienie ACC | 20 cykli po krótkim i dłuższym uśpieniu | Jedna sesja, brak zawieszonego BT/AP i brak przejęcia przez ZLink |
| Telefon nieobecny → powrót | 10 cykli | Ograniczone próby podczas nieobecności, późniejsze automatyczne wznowienie zgodnie z polityką |
| Kontrolowana utrata Wi-Fi | 10 cykli na postoju | Recovery bez restartu Androida, bez starego renderera i duplikatów prób |
| Zmiana aplikacji / kamera cofania | 10 cykli, jeżeli kamera występuje | Zachowanie audio/sesji i poprawny powrót obrazu |
| Rozmowy + Siri + muzyka + nawigacja | Wszystkie przejścia | Działający mikrofon, brak trwałej ciszy/echo, powrót muzyki |
| Istniejące przyciski Junsuna | Każdy dostępny przycisk | Zachowanie obecnej obsługi, brak podwójnych działań |
| Obciążenie długotrwałe | 2 h testu, później kilka zwykłych przejazdów | Brak niezamierzonych rozłączeń, raport zasobów i liczników transportu |
| Porównanie AP/P2P | Ten sam telefon, ekran i scenariusz | Dane pozwalają wybrać stabilniejszy wariant, bez wnioskowania z samej nazwy pasma |

Dla każdego przebiegu zapisać commit, SHA-256 APK, applicationId, ścieżkę podpisu/aktualizacji, firmware radia i MCU, API/ABI, iPhone/iOS, transport, rzeczywistą częstotliwość, ustawienia i czas błędu. Raport TXT sprawdzić przed udostępnieniem. Kompilacja ani przejście testów jednostkowych nie zaliczają tej macierzy.

## 11. Decyzja na obecnym etapie

Repozytorium ma znaczną część mechanizmów potrzebnych do stabilnego wireless CarPlay: gotowość sieci, watchdog TCP/handoff, reconnect z backoff, kontrolę własności zasobów i bogatą diagnostykę. Największe niewiadome dotyczą dostępu Junsuna do Bluetooth dla aplikacji, autoryzowanego uwierzytelniania własnego APK i wznowienia po ACC. Najpierw należy potwierdzić te trzy warunki. Samo dodanie agresywniejszego reconnect nie rozwiąże braku transportu ani tożsamości akcesorium.
