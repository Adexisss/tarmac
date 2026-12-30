# Junsun Simulation Mode

## Zakres

Wariant `simulation`, applicationId `com.altair571.tarmac.simulation`, jest oddzielną aplikacją debug obok zwykłego `com.altair571.tarmac.hudtest`. Korzysta ze zwykłego Androida 12 Tablet. Nie implementuje firmware Junsuna, MFi, CANBUS, kamery MCU ani ZLinka. Stan `SESSION_ACTIVE` i zdarzenie pierwszej klatki są wyłącznie wstrzyknięciami callbacków aplikacji; nie potwierdzają uwierzytelnienia, dekodowania obrazu ani zgodności iPhone'a.

Cały symulator, panel, manifest Application, odbiornik ADB i kontroler testowy znajdują się w `common/src/simulation/`. Zwykłe źródła zawierają jedynie ogólną granicę dependency injection `HostControllerFactoryOwner` / `HostControllerInput`, otwarte metody kontrolera potrzebne do podstawienia zależności oraz monotoniczny termin istniejącego retry. Nie dodano drugiego algorytmu ani schedulera reconnect.

`JunsunSimulationApplication` podstawia `SimulatedController`. Jego `start()` nie uruchamia produkcyjnego transportu. Zdarzenia wywołują oryginalne `AirPlaySessionListener` / reporter hosta. Decyzje podejmują istniejące `JunsunRecoveryPolicy`, `WirelessStartupRetryBudget`, ownership i `CarPlayHostActivity.scheduleReconnect()`. Jedynym wykonawcą reconnect pozostaje dotychczasowy Runnable hosta. Osobny Handler symulatora służy wyłącznie do opóźnionych bodźców testowych; panel odświeża widok co 250 ms tylko wtedy, gdy jest widoczny.

Syntetyczna sesja korzysta z niepołączonego obiektu Socket. Nie wykonuje parowania, wymiany protokołu, uwierzytelniania ani wysyłania multimediów. Przy zamknięciu kontroler zwalnia również zwykłe executory klasy bazowej. Zmiana ownera podmienia także callbacki klasy bazowej; symulator nie zachowuje pierwotnego Activity w obiekcie wejścia fabryki.

## Panel

Uruchom `START-JUNSUN.bat`, a następnie `SIMULATOR-JUNSUN.bat` albo ikonę **Junsun Simulator** wewnątrz emulatora. Panel działa we własnym zadaniu (`singleTask`, osobne `taskAffinity`), więc kolejne otwarcia nie piętrzą jego instancji nad Home Tarmac, a przycisk „Ekran aplikacji” przywraca istniejące Home zamiast tworzyć nowe. Panel ma Connect, wybór OFF/ON na następną sesję oraz wszystkie zdarzenia poniżej. Zmiana profilu podczas sesji sama jej nie przerywa; rozłącz i świadomie wybierz Connect, by uruchomić nową sesję z wybranym profilem.

Panel prezentuje stan sesji, flagi Bluetooth/Wi-Fi, sleep i reverse, właściciela, generację hosta, licznik reconnect, zużycie i pozostały pięciopróbowy budżet błędów startu, ostatnią utratę, czas do retry, blokadę Disconnect, czas syntetycznej sesji oraz historię maksymalnie 200 zdarzeń. Dodatkowy licznik pokazuje utworzone/zamknięte/żywe kontrolery. Budżet błędów startu nie jest globalnym limitem wszystkich błędów transportu.

## Komendy ADB

Odbiornik istnieje wyłącznie w simulation i wymaga systemowego uprawnienia `android.permission.DUMP`, które posiada shell ADB. Zwykła aplikacja nie może nim sterować. Komendy używają zamkniętej listy zdarzeń; nie wykonują poleceń powłoki z przekazanego tekstu.

```powershell
.android-sdk/platform-tools/adb.exe -s emulator-5580 shell am broadcast -a com.altair571.tarmac.simulation.EVENT -n com.altair571.tarmac.simulation/com.shilapi.xcertplay.JunsunSimulationReceiver --es event PROFILE_ON
.android-sdk/platform-tools/adb.exe -s emulator-5580 shell am broadcast -a com.altair571.tarmac.simulation.EVENT -n com.altair571.tarmac.simulation/com.shilapi.xcertplay.JunsunSimulationReceiver --es event CONNECT
.android-sdk/platform-tools/adb.exe -s emulator-5580 shell am broadcast -a com.altair571.tarmac.simulation.EVENT -n com.altair571.tarmac.simulation/com.shilapi.xcertplay.JunsunSimulationReceiver --es event WIFI_LOST
.android-sdk/platform-tools/adb.exe -s emulator-5580 shell am broadcast -a com.altair571.tarmac.simulation.EVENT -n com.altair571.tarmac.simulation/com.shilapi.xcertplay.JunsunSimulationReceiver --es event SNAPSHOT
```

Pozostałe komendy pomocnicze: `PROFILE_OFF`, `CONNECT`, `SNAPSHOT`. Snapshot jest również w Logcat z tagiem `JunsunSimulation`. Przy porównywaniu czasów nie mieszaj monotonicznego uptime z godziną systemową.

| Zdarzenie | Wstrzyknięcie na poziomie aplikacji |
| --- | --- |
| COLD_BOOT | Zamyka sesję i czyści flagi gotowości; żąda świeżego startu tylko bez trwałej blokady Disconnect. Nie restartuje procesu ani systemu Android. |
| ACC_OFF | Ustawia stan uśpienia i zgłasza utratę transportu. |
| ACC_ON | Usuwa flagę uśpienia; nie udaje broadcastu MCU. |
| SLEEP | Jak ACC_OFF; Android/CPU hosta nie jest faktycznie usypiany. |
| WAKE_UP | Usuwa flagę uśpienia; recovery pozostaje w istniejącym schedulerze. |
| BLUETOOTH_CONNECTED | Ustawia syntetyczną gotowość BT. |
| BLUETOOTH_DISCONNECTED | Usuwa gotowość BT i wywołuje oryginalny callback utraty transportu. |
| WIFI_READY | Ustawia syntetyczną gotowość Wi-Fi. |
| WIFI_LOST | Usuwa gotowość Wi-Fi i zgłasza utratę transportu. |
| HOTSPOT_UNAVAILABLE | Przejściowy typowany błąd startu, z istniejącym limitem pięciu retry. |
| PHONE_OUT_OF_RANGE | Brak BT i utrata transportu. |
| PHONE_RETURNED | Żądanie istniejącego ownera `requestJunsunPhoneReturn()`; nie paruje fizycznego telefonu. Profil OFF zachowuje swoją ścieżkę bez dodatkowej próby tego profilu. |
| SESSION_ACTIVE | Callback aktywnej syntetycznej sesji; nigdy wynik uwierzytelniania. |
| SESSION_ENDED | Oryginalny callback zakończenia i istniejące recovery. |
| TRANSPORT_ERROR | Oryginalny callback błędu transportu. |
| FIRST_VIDEO_FRAME_RENDERED | Callback logiki pierwszej klatki; brak rzeczywistej klatki z iPhone'a/dekodera. |
| REVERSE_CAMERA_ON | Jawnie opisana nakładka aplikacji; zachowuje sesję, nie otwiera kamery MCU. |
| REVERSE_CAMERA_OFF | Usuwa nakładkę aplikacji. |
| ACTIVITY_RECREATION | Rzeczywiste `Activity.recreate()` na Androidzie. |
| MANUAL_DISCONNECT | Istniejące `userStop()` i `CarPlayBackgroundSession.stop()`; anuluje opóźnione bodźce symulatora. |
| PERMANENT_STARTUP_FAILURE | Typowany `BLUETOOTH_UNUSABLE` z treścią komunikatu, którą zgłasza `BluetoothLinkCheck` (brak menedżera gniazd); ekran hosta przechodzi rzeczywistą ścieżkę tego błędu. Oryginalna blokada trwała. |
| TEMPORARY_STARTUP_FAILURE | Typowany `FIRST_TCP_TIMEOUT` z treścią komunikatu kontrolera; oryginalny budżet 2/4/8/16/30 s. |
| DELAYED_BLUETOOTH_INITIALIZATION | BT gotowy po 5 s; bodziec znika po Disconnect/nowej epoce. |
| DELAYED_WIFI_INITIALIZATION | Wi-Fi gotowe po 5 s; jak wyżej. |
| RAPID_CONNECTION_LOSS | Dziesięć kolejnych callbacków błędu w tej samej generacji. |

Flagi gotowości są stanem test double. Nie zmieniają systemowego Bluetooth/Wi-Fi, nie uruchamiają RFCOMM/P2P i nie mierzą ich opóźnień na radiu.

## Testy

`common/src/testSimulation/.../JunsunSimulationStressTest.kt` uruchamia A–J po dwa razy, OFF i ON: odpowiednio 100/100/100/50/50/100/50/50/50/50 cykli. Łącznie 20 przypadków i 1400 cykli. Robolectric PAUSED i PausedExecutorService przesuwają zegar, wykonując rzeczywisty scheduler hosta. Testy obejmują deduplikację, liczniki, wyczerpanie budżetu, ownera, stare callbacki, adopcję i anulowanie. Jednostkowy scenariusz zmiany aktywności sprawdza handoff ownera; rzeczywisty cykl Android Activity jest testowany osobno.

`mobile/src/androidTest/.../SimulationInstrumentation.java` uruchamia sześć kontroli na Android Emulator: start hosta, rzeczywiste `recreate()` ze zmianą ownera i zachowaniem kontrolera, nakładkę kamery oraz oczekujące retry anulowane przez Disconnect — dla obu profili. Używa rzeczywistego czasu Androida. To jawny własny runner Instrumentation z raportowaniem statusów; nie są to testy Robolectric nazwane instrumentacyjnymi.

OFF zachowuje wcześniejsze zachowanie, w tym brak enhanced phone-return i brak przeniesienia pending retry podczas adopcji. Zaliczenie oczekiwanego zachowania bazowego nie oznacza, że OFF otrzymał gwarancje profilu ON.

Liczniki zamknięć i asercje zasobów sprawdzają własność oraz zwalnianie syntetycznych transportów i fixture'ów. Nie zastępują długiego profilowania sterownika GPU, kodeków, pamięci natywnej ani rzeczywistego audio/wideo na radiu.

`scripts/check-junsun-apks.ps1` sprawdza brak klas symulatora w zwykłym debug APK, ich obecność w simulation oraz brak zasobów tożsamości w obu artefaktach. Standardowy release korzysta z main/release, więc nie włącza katalogu simulation; w zadaniu nie przygotowywano podpisanego produkcyjnego wydania.

AGP 9 domyślnie tworzy testy tylko dla jednego build type. `android.onlyEnableUnitTestForTheTestedBuildType=false` pozostawia dostępne zarówno istniejące testDebugUnitTest z CI, jak i testSimulationUnitTest. Opis zmiany domyślnej: [Google — AGP 9 release notes](https://developer.android.com/build/releases/agp-9-0-0-release-notes).
