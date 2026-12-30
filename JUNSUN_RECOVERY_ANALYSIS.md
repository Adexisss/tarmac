# Junsun V1 Plus — cykl życia i odzyskiwanie Wireless CarPlay

Analiza statyczna z 29 grudnia 2026 r., commit `49e4b6ecb96ee3cc5b781b86b01001eff32cd852`, gałąź `junsun-v1-plus`. Dokument rozwija [JUNSUN_ROADMAP.md](JUNSUN_ROADMAP.md). Nie zawiera wdrożenia zmian funkcjonalnych, zmian uwierzytelniania ani nowej pętli reconnect.

Konfiguracja docelowa: Junsun V1 Plus, Kia Sorento XM 2011, iPhone, tylko bezprzewodowy CarPlay. **Bez CANBUS**. Przyciski obsługuje już radio i jego połączenie z autem; zachowanie tej obsługi jest warunkiem regresji. SoC MT8768/MT6765, Android, MCU, Wi-Fi i Bluetooth pozostają niepotwierdzone. Nie zakładamy, że Junsun jest platformą FYT lub TEYES.

## 1. Najważniejsze ustalenia

1. Recovery jest obecnie sterowane głównie przez `CarPlayHostActivity`, a nie przez `DiPlaySessionService`. Serwis utrzymuje powiadomienie foreground; nie jest właścicielem odtwarzalnej maszyny połączenia.
2. `CarPlayBackgroundSession.hasSession()` oznacza zajęty rejestr sesji lub trwające zatrzymanie. Nie dowodzi działającego AirPlay, zdrowego połączenia ani zaplanowanego retry. Receiver telefonu blokuje się na tym warunku również przy niedziałającej, lecz zachowanej sesji.
3. Budżet pięciu ponowień obejmuje określone, typowane błędy startu. Zwykłe błędy I/O i utrata sesji korzystają z innego licznika. Nie ma jednego globalnego limitu pięciu prób dla wszystkich awarii.
4. `BOOT_COMPLETED`, wznowienie ACC i ponowne pokazanie istniejącej aktywności to różne ścieżki. Kod nie ma obecnie potwierdzonego źródła ACC dla Junsuna. Samo pokazanie już istniejącego Home nie powtarza automatycznie logiki `initialLaunch`.
5. Zmiana aplikacji i kamera zasadniczo nie zatrzymują transportu. Zabicie procesu usuwa wszystkie obiekty i timery sesji. Foreground service z `START_NOT_STICKY` nie daje gwarancji odtworzenia połączenia.
6. Jest co najmniej jedna ścieżka wymagająca doprecyzowania kontraktu: status `ControlEnded` oznacza stratę w reporterze, ale sam nie wywołuje `reconnectAfterLoss()`. Nie każda taka sytuacja jest awarią — trzeba rozróżnić koniec bootstrapu od utraty wymaganego kanału.
7. Bez pomiarów z radia żadnego z tych ustaleń nie można uznać za potwierdzoną przyczynę awarii ZLinka. Proponowany profil musi działać jako polityka istniejącego recovery, z jednym właścicielem sesji i jedną kolejką ponowień.

## 2. Odpowiedzialność komponentów

W dalszej części `C/` oznacza `common/src/main/java/com/shilapi/xcertplay/`, a `S/` — `shared/src/main/java/com/shilapi/xcertplay/`. Numery linii odnoszą się do analizowanego commitu; późniejsze zmiany mogą je przesunąć.

| Komponent | Faktyczna odpowiedzialność | Granica |
| --- | --- | --- |
| `C/CarPlayHostActivity.kt` | `onCreate()` (862), `onResume()` (1220), `maybeStartCarPlay()` (6188), `startCarPlay()` (5805), listenery sesji (5511), reporter statusów (5661), `reconnectAfterLoss()` (6224), `restartCarPlay()` (6299), `shutdown()` (6515) | Łączy UI, ownership, harmonogram retry, renderery i teardown; stan recovery jest częściowo stanem aktywności |
| `S/orchestration/CarPlayController.kt` | `start()` (509), `attachUi()` (484), `startWireless()` / `runWireless()`, `restartWireless()` (1295), `fail()` (3104), `onStatus()` (3189), `close()` (718) | Właściciel zasobów protokołu i transportu; nie odtwarza sam całego cyklu życia aplikacji |
| `C/DiPlaySessionService.kt` | `onStartCommand()` (19), foreground notification i typy connectedDevice/microphone/location; `onTaskRemoved()` (57) | `onBind()` zwraca null; brak API zarządzania kontrolerem i odtwarzania sesji; `START_NOT_STICKY` |
| `CarPlayBackgroundSession` w końcu `CarPlayHostActivity.kt` (7236) | `store`, `snapshot`, `clear`, `stop`, `hasSession`, `isOwner`; kontroler, sink, display, owner, callback zatrzymania | Singleton procesu. Silne referencje do ownera i callbacku; nie jest trwałym magazynem po śmierci procesu |
| `C/WirelessStartupRetryBudget.kt` | `nextDelayMillis`, `firstFrame`, `resetIfStable`, `disconnected`, `manualRetry` | Osobny obiekt każdej aktywności; nie przechowuje przyczyny zatrzymania ani tożsamości cyklu jazdy |
| `C/PendingReconnect.kt` | `mark`, `isPending`, `clear` na słabej referencji do kontrolera | Wyłącznie znacznik ustawień wymagających kolejnego połączenia. Nie planuje reconnect i nie przechowuje sesji |
| `S/network/WirelessStartupPolicy.kt` | Stałe gotowości AP, TCP, stabilności i limitów; klasyfikacja `WirelessStartupFailure.retryable` | Nie jest wykonawcą zadań i nie jest profilem konkretnego radia |
| `C/PhoneBluetoothReceiver.kt` | `onReceive()` (15): filtr wybranego telefonu, uprawnień, zajętej sesji i debounce; uruchomienie `DiPlayActivity` | Reaguje na **ACL_CONNECTED**, nie na samo znalezienie telefonu w zasięgu; nie jest nadzorcą zdrowia trwającej sesji |

Uzupełniające wejścia: `BootReceiver`, `DiPlayActivity`, `CarStartLaunch`, `CarPlayScreen`, `HeadUnitSignalMonitor`/`AccWakePolicy`, backend sieci i `ReverseCamera.kt`.

## 3. Obecny model stanów i zasobów

### Trzy poziomy „połączenia”

- **Zajęty rejestr:** `hasSession() == (stopAction != null || stopping)`. Może oznaczać start, działanie, oczekiwanie po błędzie, wyczerpany budżet lub teardown. `active` jest osobną flagą i nie jest częścią tego wyrażenia.
- **Sesja AirPlay:** listener `onSessionActive()` ustawia `CarPlayBackgroundSession.active = true`. Nie oznacza to jeszcze, że wyświetlono obraz lub że gotowy jest tunel iAP2.
- **Dowód użyteczności:** wyrenderowana klatka, stan tunelu i `WirelessConnectionProof`; to odrębne warunki potwierdzania połączenia i pamiętania konfiguracji sieci.

W samym rejestrze nie ma pełnego stanu `WAITING_FOR_PHONE`, `RETRY_EXHAUSTED`, `BLOCKED_CONFIGURATION` ani `STOPPED_BY_USER`. Ich fragmenty są w polach hosta, ostatnim statusie kontrolera i preferencjach. To utrudnia decyzję receivera: przyjąć istniejącą sesję, wznowić recovery czy uruchomić nową.

### Kolejność startu

Host sprawdza uprawnienia, mikrofon, opcjonalną lokalizację, gotowość powierzchni i rozmiaru. `maybeStartCarPlay()` odrzuca m.in. otwarte menu, teardown, nieustalony rozmiar i istniejący kontroler. `startCarPlay()` tworzy sink i kontroler, zapisuje rejestr, uruchamia foreground service, a następnie `next.start()`. Błąd synchronicznego startu serwisu uruchamia `shutdown()`.

Kontroler przygotowuje wybrany już mechanizm uwierzytelniania, a `runWireless()` sprawdza Bluetooth **przed zmianą sieci**. Dla `STATE_TURNING_ON` czeka do 3 s. Potem tworzy/przyjmuje backend Wi-Fi, wybiera interfejs/adres, ponownie sprawdza Bluetooth, wiąże usługę AirPlay, uruchamia Bonjour i bootstrap RFCOMM/iAP2. Kod nie ma symetrycznej bramki „oba zasoby dostępne od dowolnego czasu”; prowadzi sekwencję i w razie błędu wraca przez obecne retry.

### Dwa rodzaje retry i dwa poziomy przebudowy

| Mechanizm | Zachowanie |
| --- | --- |
| Typowany, przejściowy błąd startu | `WirelessStartupRetryBudget`: pięć ponowień, 2/4/8/16/30 s; potem `startupRetryStopped` i przycisk Retry |
| Nietypowany błąd transportu / koniec sesji | `reconnectAttempts`: wykładniczo od 2 do 30 s; ten fragment nie ma limitu liczby wszystkich prób |
| Szczególna przyczyna tunelu | 15 s, gdy tekst powodu zawiera `AirPlay iAP tunnel`; nie wszystkie komunikaty o tunelu mają taki zapis |
| Pełna przebudowa | Host `restartCarPlay()`: nowy kontroler i sink po zamknięciu starych |
| Przebudowa wireless | Kontroler `restartWireless()`: generacja i zamknięcie części bezprzewodowej; używana m.in. przy zmianie sieci Same LAN |

`HOTSPOT_CONFIGURATION`, `BLUETOOTH_UNUSABLE`, odmowa P2P obok hotspotu są terminalne dla automatycznego retry startu. `RADIO_OFF` jest zwykłym `IOException`, więc nie zużywa pięciopróbowego budżetu tego rodzaju. `FIRST_TCP_TIMEOUT` jest typowany; timer 30 s startuje przy StartSession. `FirstTcpWatchdog.accepted()` akceptuje zgodnego listenera i odrzuca wewnętrzny probe, ale sam zewnętrzny TCP anuluje ten watchdog, zanim zostanie udowodnione działanie CarPlay. To celowo watchdog pierwszego TCP, nie pełnego uruchomienia.

### Stabilność i ownership

`onSessionActive()` resetuje `reconnectAttempts` od razu. Dopiero pierwsza klatka uruchamia 60-sekundowy reset budżetu startu. `resetIfStable()` sprawdza tożsamość sesji i czas; nie mierzy ciągłego dopływu obrazu/audio przez 60 s. Bez zgłoszenia utraty sesji długi brak danych może pozostać niezauważony przez ten licznik. Na statycznym ekranie brak nowych klatek jest prawidłowy, więc nie należy zastępować tego prostym „brak klatki = reconnect”.

`restartGeneration`, `wirelessGeneration`, `wirelessFailureReported`, `shuttingDown`, `reconnectScheduled`, token listenera i `isOwner()` chronią przed znaczną częścią spóźnionych operacji. To nie jest jedna wspólna generacja. `restartWireless()` i pełne `restartCarPlay()` trzeba testować razem.

`adoptBackgroundSession()` przejmuje kontroler/sink i wymienia callbacki przez `attachUi()`. Odtwarza display, aktywną AirPlaySession i powierzchnię, ale nie przenosi pól budżetu, `startupRetryStopped`, oczekującego Runnable ani pełnej przyczyny zatrzymania starej aktywności. `attachUi()` odtwarza ostatni status. Zatem odtworzenie UI może zmienić przebieg limitów recovery; wymaga testu integracyjnego, nie założenia, że „adopcja” odtwarza cały stan.

`onStop()` celowo nie zamyka kontrolera. `onDestroy()` czyści UI i log, ale też nie wykonuje pełnego `shutdown()`. Rejestr i listener kontrolera mogą nadal trzymać starą aktywność. Nie dowodzi to samo w sobie awarii: służy utrzymaniu sesji. Ryzykiem są callbacki do zniszczonego ownera i operacje na zwolnionych zasobach UI. Część listenerów sprawdza generację, ale przed zmianą globalnego `active` nie sprawdza jawnie aktualnego ownera; samo `reconnectAfterLoss()` ma już taki guard. Potrzebny jest test zdarzenia zakolejkowanego przed adopcją, dostarczonego po niej.

## 4. Scenariusz 1 — zimny start Androida

**Aktualne zachowanie.** `mobile` włącza `BootReceiver` z `common`. `BootReceiver.onReceive(BOOT_COMPLETED)` dołącza routing rozmów, uruchamia monitor platformy, zapisuje diagnostykę i, jeśli `loadAutoStartOnBoot()` jest włączone, otwiera `CarStartLaunch.intent()`. Nie łączy bezpośrednio telefonu. Nowa `DiPlayActivity.onResume()` wykonuje jednorazowe `initialLaunch`: opcjonalny hotspot i `connect(autoConnectWireless())`, jeśli jest włączone connect-on-open, brak błędu setupu i brak sesji. Brak wybranego telefonu, konfiguracji AP lub uprawnień może przenieść użytkownika do konfiguracji. Następnie host uruchamia kontroler zgodnie z pkt 3.

**Klasy/metody.** `BootReceiver.onReceive`, `StartupDiagnosticSnapshot.received/launchResult`, `CarStartLaunch.intent`, `DiPlayActivity.onCreate/onResume/connect`, `CarPlayHostActivity.requestStartupPrerequisites/maybeStartCarPlay/startCarPlay`, `CarPlayController.start/runWireless`.

**Możliwe awarie.** Firmware blokuje autostart lub otwarcie aktywności; brak uprawnień; radio zgłasza BT/AP gotowe później; Home otwiera się, ale connect-on-open jest wyłączone; AP zgłoszony jako wyłączony zatrzymuje `connect()` na dialogu; wymagana konfiguracja jest niekompletna. Brak zasobów uwierzytelniania jest osobną blokadą wejścia, nie problemem retry.

**Zabezpieczenia.** Opt-in autostartu, osobne preferencje startu i łączenia, diagnostyka boota, filtry wejścia hosta, ownership i limity błędów startu. Kod nie uruchamia bezwarunkowo połączenia z receivera.

**Proponowane usprawnienia.** W profilu oznaczyć źródło uruchomienia jako BOOT; w ramach istniejącego startu dopuścić ograniczone oczekiwanie na gotowość radia/AP. Rozróżnić „czekam na sprzęt” od „błędna konfiguracja”. Rejestrować, czy rzeczywiście dotarto do `onResume` i `startCarPlay`, bo udane `startActivity()` tego nie dowodzi. Nie próbować automatycznie omijać ekranów uprawnień.

**Wymagane testy.** `bootDisabledDoesNotLaunch`; `bootLaunchDoesNotConnectWhenConnectOnOpenIsOff`; `bootAndAclBurstStartOnlyOneController`; `bootApReadinessTimeoutUsesExistingRetry`; `bootPermanentFailureStaysBlocked`; `bootUiLaunchRejectedRecordsOutcome`. Stuby kontrolera i dostawcy uwierzytelniania, bez zmieniania jego zachowania. Rozszerzyć `StartupDiagnosticSnapshotTest` i `WirelessStartupRecoveryTest`; sam test zapisu raportu nie zastępuje testu całej ścieżki.

## 5. Scenariusz 2 — wybudzenie radia po zapłonie

**Aktualne zachowanie.** Przy uśpieniu Androida nie musi pojawić się nowy BOOT_COMPLETED. `HeadUnitSignalMonitor` obserwuje źródło z `HeadUnitPlatforms`; w tej rewizji lista zawiera SPD/TEYES i FYT/SYU. `AccWakePolicy.onAcc()` reaguje tylko na false→true; pierwsze true jest stanem początkowym. Przy cofaniu odracza otwarcie. Monitor działa w istniejącym procesie. Dla nierozpoznanego Junsuna nie ma źródła ACC. Możliwe pozostają fabryczny autostart radia, odtworzenie ekranu albo późniejszy ACL telefonu. Jeśli wybudzenie tylko pokaże istniejącą `DiPlayActivity` bez sesji, `initialLaunch` jest już false; zwykłe `onResume()` nie powtórzy connect-on-open. Launcher intent z istniejącą sesją otwiera za to projekcję.

**Klasy/metody.** `HeadUnitSignalMonitor.start/onSignal`, `AccWakePolicy.initial/onAcc/onReverse`, `CarStartLaunch.intent`, `DiPlayActivity.onNewIntent/onResume`, `CarPlayHostActivity.onResume/adoptBackgroundSession`, `PhoneBluetoothReceiver.onReceive`.

**Możliwe awarie.** Brak rozpoznanego sygnału wake; proces zginął i nie odbiera runtime broadcastów; wznowiony proces zachował nieaktualny kontroler/interfejs; Android/MCU zresetował Wi-Fi albo BT bez restartu aplikacji; powrót Home nie uruchamia connect-on-open. Zaległy timer po wznowieniu może ruszyć zanim sprzęt będzie gotowy. Nie należy traktować SCREEN_ON albo samego `onResume()` jako dowodu nowego zapłonu.

**Zabezpieczenia.** Brak reakcji na początkowe true i duplikaty ACC, priorytet cofania, brak drugiego launchu, gdy platforma ma już tę aplikację jako startową, ponowne odczytanie ustawień/uprawnień hosta, adoptowanie zgodnego renderera.

**Proponowane usprawnienia.** Najpierw zmierzyć rzeczywisty sygnał firmware Junsuna. Dopiero potem opcjonalne źródło wake; bez CANBUS i bez zgadywania intentów. Jeden potwierdzony wake może zlecić obecnemu recovery sprawdzenie świeżości interfejsu i kontrolera. Przejęcie zdrowej sesji nie powinno oznaczać reconnect. Gdy nie ma wiarygodnego ACC, profil musi jawnie raportować brak tej możliwości i używać obsługiwanych wejść, zamiast obiecywać start po każdym zapłonie.

**Wymagane testy.** `initialAccOnIsNotWake`; `accOffOnIsOneStart`; `wakeWaitsForCameraRelease`; `screenOnWithoutAccDoesNotReconnect`; `warmHomeResumeWithoutSessionNeedsExplicitWakeEvent`; `wakeWithHealthySessionAdopts`; `wakeWithInvalidInterfaceRequestsOneRecovery`; `oldWakeAfterUserStopIsIgnored`; `profileOffDoesNotRegisterJunsunSource`. Istnieje testowalna `AccWakePolicy`; potrzebny osobny test jej połączenia z hostem i stanem sesji.

## 6. Scenariusz 3 — Bluetooth dostępny przed Wi-Fi

**Aktualne zachowanie.** ACL wybranego telefonu może otworzyć aplikację zanim AP będzie gotowy. Receiver nie czeka na Wi-Fi. `DiPlayActivity.connect()` może jeszcze pokazać dialog o wyłączonym hotspotcie. Jeśli dotrze do kontrolera, `runWireless()` przechodzi kontrolę BT, a `startWirelessHotspot()` przygotowuje właściwy backend. Manualny AP ma deadline gotowości i trzy zgodne próbki adresu/interfejsu. Opcjonalne sterowanie AP dzieli ten deadline z oczekiwaniem na sieć. Wynik TIMED_OUT/FAILED jest przejściowy; brak wymaganej konfiguracji/uprawnień może być terminalny.

**Klasy/metody.** `PhoneBluetoothReceiver.onReceive`, `DiPlayActivity.consumeBluetoothAutoConnectIntent/connect`, `CarPlayController.runWireless/startWirelessHotspot`, `ManualHotspotReadiness.await`, `WirelessStartupPolicy`, `WirelessStartupRetryBudget.nextDelayMillis`.

**Możliwe awarie.** AP jest jeszcze wyłączony i preflight wymaga kliknięcia; DHCP/interfejs powstaje po deadline; system błędnie raportuje stan AP; firmware nie pozwala uruchomić hotspotu aplikacji; ponowienia zużywają budżet przed gotowością sprzętu; BT zdąży rozłączyć się podczas czekania. `STATE_ON` radia nie dowodzi dostępności telefonu.

**Zabezpieczenia.** Weryfikacja rzeczywistego interfejsu i adresu, odrzucanie upstream/default route bez dowodu AP, anulowanie generacji, ponowna kontrola Bluetooth przed bootstrapem, ograniczony budżet i typowane przyczyny. Utworzenie hotspotu nie potwierdza sesji.

**Proponowane usprawnienia.** Dla potwierdzonego automatycznego startu profilu bramka WAITING_FOR_NETWORK z ograniczonym terminem, obsługiwana przez istniejący harmonogram. Nie włączać AP bez uprzedniej zgody i obsługi firmware. Gotowość połączenia klienta Wi-Fi nie może zastępować gotowości wybranego AP/P2P. Po zdarzeniu gotowości przyspieszać bieżące oczekiwanie, nie tworzyć nowego kontrolera i nowego budżetu.

**Wymagane testy.** `aclBeforeApDoesNotCreateSecondAttempt`; `apReadyAtDeadlineBoundary`; `btLostWhileWaitingForAp`; `manualApNeedsThreeStableSamples`; `configurationFailureDoesNotBecomeTransient`; `connectPreflightAndControllerWaitAgree`; `lateApCallbackAfterCancelDoesNothing`. Rozszerzyć `PhoneBluetoothReceiverTest`, `WirelessStartupControllerTest`, testy `ManualHotspotReadiness` i `P2pStartupRecoveryTest`.

## 7. Scenariusz 4 — Wi-Fi dostępne przed Bluetooth

**Aktualne zachowanie.** Kontroler i tak najpierw sprawdza Bluetooth. Brak adaptera jest terminalnym `BLUETOOTH_UNUSABLE`; radio OFF/wyłączające się skutkuje zwykłym błędem I/O. TURNING_ON dostaje do 3 s oczekiwania, a późniejsza kontrola może odrzucić nadal niegotowy adapter. Host planuje retry z ogólnym backoff. `bluetoothOnReceiver` przy STATE_ON usuwa opóźnioną kopię i przyspiesza tylko próbę oznaczoną tekstem `Turn on Bluetooth`. Nie uruchamia sam nowej sesji, gdy nie ma oczekującego Runnable. ACL telefonu to odrębny receiver.

**Klasy/metody.** `CarPlayController.awaitBluetoothEnabled/runWireless`, `BluetoothRadioCheck.blockerForState/failure`, `CarPlayHostActivity.bluetoothOnReceiver/reconnectAfterLoss`, `PhoneBluetoothReceiver.onReceive`.

**Możliwe awarie.** Późne uruchomienie usługi BT po wybudzeniu; adapter istnieje, lecz jego socket manager jest niedostępny; zewnętrzny moduł producenta nie obsługuje RFCOMM aplikacji; telefon nie zestawia ACL; po zniszczeniu hosta jego receiver STATE_ON jest wyrejestrowany. Wi-Fi samo nie rozpoczyna wireless CarPlay.

**Zabezpieczenia.** BT sprawdzany przed modyfikacją Wi-Fi, rozróżnienie braku adaptera i wyłączonego radia, test pozornego RFCOMM, przyspieszenie właściwej próby bez duplikatu, terminalne zatrzymanie braku używalnego Bluetooth.

**Proponowane usprawnienia.** Typowany stan WAITING_FOR_BLUETOOTH zamiast rozpoznawania przyczyny po fragmencie angielskiego tekstu. Źródło BT należy do właściciela recovery, a ekran tylko je obserwuje. Brak socket managera/atrapa transportu pozostają terminalne; profil nie może zamieniać ich w nieskończone oczekiwanie. Parametry czasu czekania zmieniać dopiero po pomiarze Junsuna.

**Wymagane testy.** `wifiReadyBtOffDoesNotTouchWifi`; `turningOnLongerThanThreeSeconds`; `stateOnExpeditesOnlyBluetoothWait`; `stateOnAndAclDoNotDoubleStart`; `bluetoothUnusableStaysBlockedAfterAcl`; `destroyedHostDoesNotOwnReadinessSubscription`. Część już pokrywają `WirelessStartupRecoveryTest` i `BluetoothRadioCheckTest`; nowe przypadki muszą objąć cykl życia ownera.

## 8. Scenariusz 5 — utrata połączenia podczas jazdy

**Aktualne zachowanie.** `onSessionEnded()` i `onTransportError()` hosta prowadzą do `reconnectAfterLoss()`. Przy otwartym menu ustawiają recovery odroczone do jego zamknięcia. `createStatusReporter()` reaguje na `Failed`, ale `wifiResetRequired` pokazuje ręczną naprawę zamiast zwykłego retry. `ControlEnded` zaznacza utratę i wyłącza gotowość popupu, lecz nie planuje sam retry. Callback sieci Same LAN może równolegle zlecić wewnętrzne `restartWireless()`; pełny restart hosta ma własną generację. EOF bootstrapu po udanym handoff nie musi oznaczać utraty sesji Wi-Fi. Awaryjny handoff zachowuje BT dla iAP2, jeżeli jest obraz, ale brak tunelu.

**Klasy/metody.** `CarPlayHostActivity.createSessionListener/createStatusReporter/reconnectAfterLoss/restartCarPlay/finishSettingsMenu`; `CarPlayController.runWireless/startWirelessTunnelControl/onWirelessTunnelReady/handleWirelessHandoffTimeout/fail/closeWirelessStack`; `ExistingWifiManager.callback`; `FirstTcpWatchdog`.

**Możliwe awarie.** Niestabilne radio, zmiana IP, zerwany kanał, martwy kontroler bez callbacku utraty, brak pakietów nierozpoznany jako błąd, zbyt wczesny reset ogólnego backoff przy `onSessionActive`, terminalny `ControlEnded` bez dalszego zdarzenia. Wyczerpanie budżetu pozostawia rejestr zajęty. Przebudowa może wystartować po upływie 4 s nawet wtedy, gdy teardown nie został potwierdzony; dalsza ochrona zasobów jest potrzebna.

**Zabezpieczenia.** Deduplikacja błędu kontrolera, jedna oczekująca próba hosta, ownership, generacje, teardown poza UI, obsługa menu i zachowanie zdrowej sesji po nieszkodliwym EOF. `closeWirelessStack()` odłącza usługę z tożsamością właściwego listenera. Osobne mechanizmy przechowują retiring sinks, jeśli dekoder jeszcze nie zwolnił zasobów; testy SmoothVideo sprawdzają tę granicę.

**Proponowane usprawnienia.** Jawnie zdefiniować terminalny koniec wymaganego kanału i niegroźne zakończenie bootstrapu. Wszystkie żądania odbudowy przepuszczać przez jedną decyzję recovery; lokalna naprawa wireless i pełny restart są dwiema operacjami tego samego ownera, nie niezależnymi pętlami. Rejestrować wynik teardown i dopuszczać nową próbę tylko zgodnie z własnością zasobów. Reset backoff oprzeć na potwierdzonym działaniu, uwzględniając statyczny ekran i okres uśpienia. Nie wprowadzać timeoutu „brak klatki” bez innych oznak awarii.

**Wymagane testy.** `sessionEndedAndTransportErrorScheduleOnce`; `sameLanInvalidationRacingFullRestart`; `terminalControlEndedRequestsRecovery`; `bootstrapEndAfterTunnelReadyKeepsSession`; `tcpAcceptedWithoutSetupIsNotConnected`; `rapidActiveThenEndedDoesNotEraseFailureHistory`; `teardownTimeoutDoesNotDetachNewListener`; `menuDefersOneLossAndResumesOnce`; `pendingSettingDoesNotCauseUnconsentedRestart`. Istnieją `WirelessHandoffTest`, `WirelessConnectionProofTest`, testy watchdogów, `WirelessStartupControllerTest` i `SmoothVideoHostLifecycleTest`; nie wykazują one przyczyny awarii ZLinka.

## 9. Scenariusz 6 — telefon wraca w zasięg Bluetooth

**Aktualne zachowanie.** Sam zasięg nie jest zdarzeniem wejściowym. Potrzebny jest ACL_CONNECTED wybranego telefonu. Receiver sprawdza opt-in i BLUETOOTH_CONNECT na API 31+, zapisuje debounce 15 s przed startActivity i dodaje prywatny token procesu. `DiPlayActivity.consumeBluetoothAutoConnectIntent()` sprawdza token, preferencje, setup i brak sesji. `hasSession()` jest jednak sprawdzane już na początku receivera. Jeżeli po wcześniejszej awarii retry zatrzymało się z zachowanym kontrolerem/stopAction, powrót telefonu zostanie zignorowany. Jeśli nadal trwa prawidłowa próba albo sesja działa, to ignorowanie chroni przed duplikatem.

**Klasy/metody.** `PhoneBluetoothReceiver.onReceive`, `PhoneWakeDiagnostics`, `DiPlayPreferences.connectOnPhoneBluetooth`, `CarPlayBackgroundSession.hasSession`, `DiPlayActivity.consumeBluetoothAutoConnectIntent/connect`, `AutoConnectNotification.post` w `CarPlaySystemNotifications.kt`.

**Możliwe awarie.** Brak nowego ACL od modułu radia, terminalnie zajęty rejestr, odmowa startu z tła, wyłączone powiadomienia, nieaktualny token powiadomienia po śmierci procesu. Debounce przechowuje elapsedRealtime bez identyfikatora boota; porównywanie zapisanej wartości między bootami nie daje pełnej identyfikacji cyklu. Zapis poprzedzający launch tłumi również szybki ponowny ACL po nieudanym otwarciu aplikacji.

**Zabezpieczenia.** Filtr adresu, opt-in, uprawnienie, brak równoległego startu przy sesji, debounce, token procesu przeciw wymuszaniu autoconnect przez exported activity, fallback powiadomienia. Zwrócenie startActivity nie jest raportowane jako dowód połączenia.

**Proponowane usprawnienia.** Jeśli istnieje sesja, przekazać zdarzenie wybranego telefonu do **jej obecnego ownera**, który rozstrzyga: zdrowa/łączenie → brak działania; oczekiwanie na telefon lub wyczerpany przejściowy budżet → jedno wznowienie zgodnie z polityką; trwała blokada lub ręczne Rozłącz → bez wznowienia. Nie kasować bezwarunkowo rejestru. Debounce przypisać do źródła i tożsamości boota/cyklu, ale nie resetować budżetu na każdy ACL. Zachować obecne granice bezpieczeństwa tokena; stare powiadomienie po restarcie procesu nie może automatycznie uzyskać nowego zaufania.

**Wymagane testy.** `selectedAclWhileActiveDoesNothing`; `selectedAclWhileConnectingDoesNothing`; `selectedAclAfterTransientExhaustionRequestsOneExistingRecovery`; `selectedAclAfterPermanentBlockDoesNothing`; `aclAfterUserDisconnectDoesNotUndoStop`; `launchFailureThenDuplicateIsDiagnosed`; `debounceAcrossBootIdentity`; `staleNotificationTokenIsRejectedAfterProcessRestart`; `backgroundLaunchDeniedOffersUsableManualEntry`. Obecny `PhoneBluetoothReceiverTest` ma test filtra telefonu/opt-in i jednego launchu z serii, ale nie pokrywa całej tej macierzy.

## 10. Scenariusz 7 — Android zabija proces aplikacji

**Aktualne zachowanie.** Znika kontroler, sink, rejestr, listenery, token procesu i oba rodzaje generacji/budżetów. Preferences i niektóre dzienniki pozostają. `onDestroy()` nie jest gwarantowaną ścieżką takiej utraty. `DiPlaySessionService` zwraca START_NOT_STICKY; nie żąda samoczynnego restartu bez nowych wejść. Nawet wywołane ponownie `onStartCommand(null)` tworzy powiadomienie, nie kontroler. Następny boot, ręczne otwarcie lub nowy obsługiwany ACL mogą dopiero zainicjować nowy start. `onTaskRemoved()` to osobny przypadek: świadomie wywołuje `CarPlayBackgroundSession.stop()` i `stopSelf()`; nie należy mylić go z LMK/crashem ani z force-stop pakietu.

**Klasy/metody.** `DiPlaySessionService.onStartCommand/onTaskRemoved`, `CarPlayBackgroundSession`, `CarPlayHostActivity.onSaveInstanceState/onDestroy/shutdown`, `DiPlayActivity.onCreate`, `ProcessExitDiagnostics`, `CrashRecord`, mechanizmy odzyskiwania znaczników w `WifiScanPause`/backendach P2P.

**Możliwe awarie.** Nie ma zdarzenia ponownego wejścia; telefon zachował istniejący ACL i nie wysyła nowego; firmware force-stopuje aplikację; pozostaje grupa/profil lub stan radia; UI po nowym otwarciu nie ma informacji, że poprzednia sesja oczekiwała na telefon. Sam snapshot aktywności zapisuje głównie wygląd, a nie odtwarzalną sesję protokołu.

**Zabezpieczenia.** Foreground notification ogranicza część zagrożeń cyklu życia, ale nie gwarantuje przeżycia. Startup czyta zapisane ustawienia; logi exit/crash pomagają odróżnić powody. Projekt ma dzienniki odzyskiwania własnych zmian systemowych; pełny restart połączenia nie powinien adoptować starego gniazda ani pairing session z pamięci.

**Proponowane usprawnienia.** W profilu zapisać tylko intencję użytkownika i minimalny znacznik niedokończonej sesji, nigdy „żywy” kontroler ani klucze w nowym formacie. Po następnym legalnym wejściu odbudować od zera przez obecny start. Odróżnić crash/LMK, task removal i świadome Disconnect. Nie zmieniać samego START_NOT_STICKY na START_STICKY jako rzekomej naprawy: bez odtwarzania stanu tworzyłoby to głównie powiadomienie. Nie dodawać watchdog-aplikacji, pętli restartującej proces, alarmów ani drugiego serwisu reconnect.

**Wymagane testy.** `freshProcessHasNoLiveSession`; `serviceNullIntentDoesNotClaimConnected`; `reentryAfterCrashBuildsOneFreshController`; `userStopSurvivesProcessRestart`; `taskRemovedStopsOnce`; `staleCallbackAndStaleNotificationCannotStartNewProcessSession`; `restoreOwnedWifiStateBeforeNextAttempt`. Robolectric powinien odtworzyć nowy graf zależności i trwały magazyn; samo wywołanie `onDestroy()` nie symuluje zabicia procesu. Rzeczywisty kill/wake i zachowanie OEM wymagają testu na radiu.

## 11. Scenariusz 8 — kamera cofania i powrót

**Aktualne zachowanie.** `onPause()` zmienia stan frontu/wyglądu; `onStop()` nie zamyka transportu. Zniszczenie Surface odłącza/dezaktywuje powierzchnię z potwierdzeniem ownership; zależnie od ścieżki dekoder może zostać zaparkowany albo zwolniony. Powrót powierzchni dołącza ją do sinka. `applyDisplaySize()` zachowuje istniejący canvas przy shrink/restore mieszczącym się w pierwotnym oknie, jeżeli layout się nie zmienił. Wzrost ponad canvas sesji rozpoczętej w małym oknie lub rzeczywista zmiana layoutu może wywołać pełny restart. Opcjonalny `ReverseCameraSwitch` jest domyślnie wyłączony; bez źródła biegu nie startuje. Nie jest potrzebny, jeśli kamerą zarządza radio.

**Klasy/metody.** `CarPlayHostActivity.onPause/onStop/onResume`, `textureListener`, `fallbackSurfaceCallback`, `attachSurface`, `scheduleDisplaySize/applyDisplaySize/applyViewArea`, `adoptBackgroundSession`; `ReverseCameraSwitch.carPlayInFront/ensure`, `ReverseCameraPolicy`; `AndroidMediaSink.beginSurfaceDetach`, `VideoSurfaceHandoff`.

**Możliwe awarie.** Firmware zabija proces zamiast przykrywać UI; wraca inny Surface; spóźnione odłączenie starego Surface usuwa nowy; błędna geometria po wzroście okna; autofocus/audio focus producenta nie wraca. Overlay kamery sprzętowej może nie generować oczekiwanych callbacków Activity. Nie znamy sposobu przełączania kamery na Junsunie.

**Zabezpieczenia.** Sesja żyje poza onStop, kontrola własności powierzchni i retiring sink, debounce rozmiaru, zachowanie canvas w typowym shrink/restore, adoptowanie kontrolera, kontrola pacing przy adopcji, odroczenie startu ACC na znanych platformach podczas cofania.

**Proponowane usprawnienia.** Profil domyślnie pozostawia kamerę i przyciski pod kontrolą Junsuna. Powrót UI nie jest powodem reconnect, jeśli transport żyje. Osobno diagnozować „brak obrazu po attach” i „utrata sesji”. Nie zakładać R/D ani ACC z samego braku focus. Dopiero potwierdzone sygnały firmware mogą odraczać pokazywanie UI; nie blokują bez potrzeby utrzymania audio/sesji.

**Wymagane testy.** `pauseStopResumeKeepsControllerAndAudio`; `surfaceDestroyCreateKeepsSession`; `oldSurfaceDetachCannotRemoveReplacement`; `cameraShrinkRestoreKeepsCanvas`; `sessionStartedSmallMayGrowOnce`; `cameraDuringTeardownKeepsLatestSize`; `profileDoesNotEnableReverseSwitch`; `transportLossUnderCameraDefersUiButRecoversOnce`. Rozszerzyć `SmoothVideoHostLifecycleTest`, `ReverseCameraTest` i istniejące testy rozmiaru/powierzchni; działanie MCU kamery pozostaje testem sprzętowym.

## 12. Scenariusz 9 — konflikt z inną aplikacją CarPlay

**Aktualne zachowanie.** `CarPlayScreen` i `CarPlayBackgroundSession` ograniczają liczbę ekranów i kontrolerów **wewnątrz Tarmaca**. `CarPlayVpnService` pilnuje własnego listenera/attachment i może wybrać inny port, jeśli preferowany jest zajęty. Wi-Fi P2P chroni cudze grupy. Adaptery TEYES/FYT potrafią opisywać producentowe funkcje startowe, lecz nie jest to uniwersalny koordynator z ZLinkiem na Junsunie. Tarmac nie uzyskuje międzyprocesowej własności „całego CarPlay w radiu”.

**Klasy/metody.** `CarPlayScreen.forwarded/current`, `CarPlayBackgroundSession.store/isOwner`, `CarPlayController.runWireless`, `CarPlayVpnService.attachWireless/detachWireless`, `WifiP2pGroupManager`, `HeadUnitPlatform.ownCarPlayStartsItself/startingApp`, `AndroidMediaSink` i routing audio.

**Możliwe awarie.** ZLink wcześniej połączy iPhone'a; producentowy daemon przejmie BT/mikrofon/AP; obie aplikacje opublikują usługi; zmiana AP/P2P zerwie sesję konkurenta; audio focus lub mikrofon pozostaną zajęte. Zajęty port sam nie dowodzi konfliktu z CarPlay; zainstalowana aplikacja też nie dowodzi aktywnej projekcji.

**Zabezpieczenia.** Własność własnych zasobów, bezpieczne odłączanie listenera po identyfikatorze, respektowanie obcych grup P2P, diagnostyka BT/portu i zalecenie uruchamiania jednej aplikacji projekcji. Są to ograniczenia szkód, nie gwarancja zgodności dwóch działających odbiorników.

**Proponowane usprawnienia.** Profil może pokazać informację o **potwierdzonym** konflikcie i wstrzymać obecny recovery; nie może automatycznie force-stopować, odinstalowywać ani rekonfigurować ZLinka. Wybór pojedynczej aplikacji startowej zostawić użytkownikowi i opcjom radia. Nie identyfikować konfliktu po jednym błędzie sieci. Po usunięciu przeszkody jedno jawne wznowienie lub wiarygodne zdarzenie gotowości trafia do tego samego ownera.

**Wymagane testy.** `anotherTarmacScreenDoesNotCreateSecondController`; `foreignP2pGroupIsNeverRemoved`; `busyPortFallbackAdvertisesActualPort`; `installedZlinkAloneDoesNotBlock`; `confirmedResourceConflictPausesExistingRecovery`; `conflictClearedRequestsOneRetry`; `profileNeverStopsExternalPackage`. Konflikt producentowego daemona trzeba dodatkowo sprawdzić w kontrolowanym teście pojedynczej aktywnej aplikacji na radiu.

## 13. Projekt opcjonalnego profilu Junsun V1 Plus

### Zakres i aktywacja

Proponowana nazwa techniczna: `JUNSUN_V1_PLUS`; nazwa UI: **Junsun V1 Plus (experimental)**. To projekt, żaden z opisanych symboli nie został dodany do kodu. Profil jest **domyślnie wyłączony**, wymaga świadomego wyboru i nie włącza się na podstawie samego producenta lub `Build.HARDWARE`.

Eksperymentalna karta powinna trafić do **Advanced**, zgodnie z AGENTS: zależy od firmware i może zmienić start połączenia. Użytkownik nadal wybiera docelowy iPhone, transport sieciowy i zwykłe preferencje startu w Connection. Profil nie duplikuje tych ustawień. Włączenie/wyłączenie podczas sesji zapisuje wybór na następne połączenie przez `markReconnectNeeded()`, bez zerwania działającego CarPlay. Potrzebne byłyby wszystkie tłumaczenia i istniejąca forma sufiksu eksperymentalnego. Bieżący etap nie dodaje UI.

Przy profilu OFF wszystkie dotychczasowe wartości, launch, listenery i decyzje platform pozostają na istniejącej ścieżce. Nie jest to nowy globalny domyślny algorytm ani próba rozpoznania Junsuna jako TEYES/FYT.

### Jeden właściciel recovery

Docelowo stan recovery powinien być związany z właścicielem sesji, a nie z instancją Activity. Można wydzielić istniejący mechanizm hosta do testowalnego obiektu, ale **zastępuje on obecny harmonogram w tej ścieżce**. Nie działa obok niego. Na etapie projektu punktem integracji pozostaje `reconnectAfterLoss()` / `restartCarPlay()`; nowe wejścia są żądaniami decyzji, nie wywołaniami `startCarPlay()` z osobnych odbiorników.

```mermaid
flowchart TD
  E[Boot / zatwierdzony wake / ACL / utrata transportu] --> G[Filtr zgody, profilu i aktualnego ownera]
  G --> R[Jedna decyzja istniejącego recovery]
  R --> H[Zdrowa sesja: zachowaj lub adoptuj]
  R --> W[Brak warunków: czekaj na zdarzenie lub obecny termin]
  R --> B[Blokada trwała lub stop użytkownika: zatrzymaj]
  R --> T[Jedna operacja teardown i przebudowy]
  T --> C[Istniejący CarPlayController]
  C --> R
```

Jedno miejsce ustala stan, istniejący timer retry, bieżącą operację restartu i generację. `restartWireless()` pozostaje operacją naprawy backendu w kontrolerze, lecz jego dopuszczenie musi być uzgodnione z pełnym restartem; nie może sam resetować polityki/budżetu właściciela. Nie powstaje drugi WorkManager, alarm, powtarzający się serwis ani pętla `while` do reconnect.

### Proponowane stany polityki

| Stan | Znaczenie i dozwolone wyjście |
| --- | --- |
| IDLE | Nie ma aktywnego żądania; start tylko zgodny z decyzją użytkownika i istniejącymi preferencjami |
| WAITING_FOR_PREREQUISITES | Wiadomo, którego warunku brakuje: BT, wybrana sieć, uprawnienie, możliwość pokazania UI; zdarzenie budzi obecną próbę |
| STARTING | Jeden kontroler wykonuje start; duplikaty wejść są scalane |
| CONNECTED | Potwierdzona sesja; zwykły powrót UI/ACL niczego nie przebudowuje |
| RECOVERING | Jedna zaplanowana próba albo jeden teardown; callbacki starej generacji ignorowane |
| WAITING_FOR_PHONE | Brak telefonu i zakończony przejściowy budżet; bez ciągłego odpytywania BT |
| BLOCKED | Trwała konfiguracja/nieużywalny BT/wymagana ręczna naprawa; ACL nie kasuje blokady |
| STOPPED_BY_USER | Ręczne Rozłącz/wyjście ma pierwszeństwo przed automatycznymi zdarzeniami |

To stany projektowane. Obecny kod nie implementuje takiego enumu. W profilu rozróżnienie „zajęty slot” / „zdrowy” / „możliwy do wznowienia” powinno być jawne. `PendingReconnect` pozostaje znacznikiem zapisanych ustawień i nie staje się harmonogramem.

### Reguły profilu

1. **Brak nowych założeń o sprzęcie.** Nie włącza CAN, OBD, mapy klastra, Ultra, roota, ADB, mikrofonu producenta ani mapowania przycisków. Nie zmienia uwierzytelniania ani sposobu przechowywania tożsamości/pairingów.
2. **Start po gotowości.** Używa aktualnego stanu BT i wybranego backendu sieci, nie flagi „Wi-Fi włączone”. Utrzymuje skończony deadline i obecne zasady anulowania. Konkretne dłuższe timeouty wymagają pomiaru, a nie arbitralnego zwiększenia.
3. **Zdarzenia zamiast kolejnej pętli.** ACL/STATE_ON/zmiana backendu/zweryfikowany wake wznawiają istniejące oczekiwanie najwyżej raz. Brak wiarygodnego sygnału oznacza brak gwarancji automatycznego powrotu, nie pretekst do skanowania telefonu bez końca.
4. **Budżet przypisany do cyklu recovery.** Adopcja Activity nie zeruje historii. Nowe raw ACL nie tworzy za każdym razem świeżych pięciu prób. Ponowne uzbrojenie po przejściowym wyczerpaniu wymaga potwierdzonej zmiany warunków; trwałe błędy i odmowy użytkownika pozostają zablokowane.
5. **Ręczne Rozłącz ma pierwszeństwo.** Tłumi automatyczne wznowienia w tym samym cyklu. Ponowne jawne Połącz uzbraja recovery. Następny rzeczywiście potwierdzony start auta może uzbroić je tylko zgodnie z wybraną polityką autostartu; bez pewnego ACC nie wolno uznać `onResume` lub przypadkowego ACL za nowy zapłon.
6. **Kamera i tło.** Zachowuje transport podczas przykrycia ekranu. Nie podnosi aktywności nad kamerę bez potwierdzonego końca jej priorytetu. Reattach Surface i adoptowanie to pierwsza ścieżka powrotu.
7. **Śmierć procesu.** Minimalny trwały znacznik intencji użytkownika pomaga przy następnym legalnym wejściu. Nie serializuje kontrolera i nie obiecuje działania po force-stop. Nie zmienia START_NOT_STICKY bez osobnego projektu i akceptacji cyklu odtwarzania.
8. **Konflikt.** Potwierdzona obca własność zasobu daje czytelny powód oczekiwania. Profil nie zamyka innych pakietów i nie przeprogramowuje MCU/radia.
9. **Zachowanie zasobów.** Jeden callback sprzątający nie może zwolnić grupy, listenera, Surface ani renderera nowego ownera. Timeout teardown nie jest równoznaczny z potwierdzonym zwolnieniem.
10. **Wyłączenie profilu.** Stosować na następnym połączeniu, usunąć tylko własne subskrypcje, nie wyłączać współdzielonego serwisu ani sesji innej platformy. Nie resetować ustawień i nie kasować zapisanych telefonów.

### Stan trwały i diagnostyka

Proponowane minimum trwałe: wybór profilu i jego wersja polityki, intencja start/stop użytkownika, identyfikator potwierdzonego cyklu/boota tam, gdzie jest dostępny, informacja o niedokończonej sesji. Bieżące kontrolery, gniazda, adresy i generacje pozostają ulotne. Po restarcie procesu stan CONNECTED zawsze wymaga nowej weryfikacji.

Do istniejącego raportu dołączyć: profil i powód jego aktywności, źródło wejścia, stan/owner, generacje hosta i wireless, typ przyczyny, numer/budżet próby, następny termin, ostatni potwierdzony etap, wynik teardown, przyczynę odrzucenia duplikatu i wynik startu UI. Dane mają opisywać zdarzenia i czasy monotoniczne, bez treści protokołu, kluczy, haseł i identyfikatorów telefonu w nowych polach. Istniejący tekst diagnostyczny uwierzytelniania nie jest zmieniany w tym etapie.

## 14. Priorytety ustaleń i granice pewności

| Priorytet | Ustalenie | Pewność | Następna praca |
| --- | --- | --- | --- |
| P0 | Junsun nie ma potwierdzonego dostępu RFCOMM i źródła wake | Brak testu sprzętu | Odczyty radia i bazowa sesja wireless |
| P1 | ACL jest odrzucany przy `hasSession`, także po zatrzymaniu retry | Potwierdzona logika warunków; brak reprodukcji w aucie | Test wyczerpanie→ACL→jedno recovery |
| P1 | Zwykły warm resume starego Home nie powtarza `initialLaunch` | Potwierdzony kod | Test wake istniejącej aktywności bez sesji |
| P1 | Serwis nie odtwarza kontrolera po śmierci procesu | Potwierdzony kod i START_NOT_STICKY | Test ponownego wejścia i intencji użytkownika |
| P1 | Budżet/status recovery nie jest w całości przenoszony przy adopcji UI | Potwierdzony brak pól w snapshot; efekt do testu | Teardown/adopcja/status replay/retry stop |
| P1 | `ControlEnded` nie uruchamia sam retry | Potwierdzony reporter; znaczenie zależy od ścieżki | Rozdzielić koniec oczekiwany i terminalny w kontrakcie |
| P2 | Szybkie active→loss może ciągle resetować ogólny backoff | Potwierdzone miejsca resetu; częstość nieznana | Test serii krótkich sesji |
| P2 | Spóźnione callbacki starej aktywności mogą zmieniać globalne flagi | Brak jawnego owner guard w części listenera; wyścig do reprodukcji | Deterministyczny test kolejki przed/po adopcji |
| P2 | Stary token powiadomienia po restarcie nie przechodzi walidacji | Wynika z tokena per proces | Zachować odrzucenie, przetestować drogę ręcznego Połącz |
| P2 | Typ przyczyny częściowo rozpoznawany po tekście; różne nazwy błędów tunelu | Potwierdzone porównania tekstu | Typowane zdarzenia recovery, bez zmian protokołu |

Brak pełnego centralnego stanu nie oznacza, że należy teraz przepisać cały kontroler. Kolejność wdrożenia: testy odtwarzające granice → wąska polityka single-owner → opcjonalne zdarzenia Junsuna po pomiarze → akceptacja sprzętowa. Pozostałe platformy muszą mieć porównanie OFF/obecny kod dla tych samych wejść i decyzji.

## 15. Plan testów profilu i ograniczenia walidacji

Wymienione w scenariuszach nazwy nowych testów są **propozycjami**, a nie dodanymi testami ani wynikami wykonania. Należy użyć sztucznego czasu i sterowanych callbacków, nie rzeczywistego czekania 30/60 s. Zliczać `start`, `restart`, `close`, rejestracje receiverów, attachmenty i ownera; sprawdzać skutki, a nie tylko wewnętrzne pola. Stuby transportu i istniejące syntetyczne dostawcy wystarczą — brak powodu do zmiany uwierzytelniania.

Wspólna macierz obowiązkowa:

- Profil OFF: identyczne decyzje dla BYD, Geely, SPD/TEYES, FYT i zwykłego Androida, brak dodatkowych listenerów i zapisów.
- Profil ON: zdarzenia boot+wake+ACL+STATE_ON w różnych kolejnościach, ale zawsze najwyżej jeden aktywny kontroler, jeden pending retry i jeden teardown.
- Każdy timer po `Disconnect`, zmianie generacji, przejęciu ownera i zamknięciu nie może wykonać starego startu ani zwolnić nowych zasobów.
- Resetowanie budżetu, ręczne Retry, trwały błąd, brak telefonu i wyłączenie profilu mają osobne oczekiwane wyniki.
- Rekreacja Activity nie jest zabiciem procesu; oba przypadki wymagają oddzielnych testów.
- `PendingReconnect.mark(A)` dotyczy tylko A, po przejściu na B znika; samo oznaczenie nie startuje sieci. Zmiana profilu podczas połączenia czeka na zgodę na reconnect.

Testy Androida na sprzęcie muszą dodatkowo sprawdzić odbiór BOOT/ACL, ograniczenia tła, uprawnienia mikrofonu, rzeczywiste uśpienie, kamerę MCU, routing audio oraz współpracę z natywnymi przyciskami. Dokumentacja Androida ogranicza uruchamianie aktywności z tła i foreground services; odpowiedź `startActivity()`/`startForegroundService()` nie dowodzi wyświetlenia UI ani długotrwałej pracy. Zależności API i targetSdk należy testować na rzeczywistym firmware: [start aktywności z tła](https://developer.android.com/guide/components/activities/secure-bal), [start foreground service z tła](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start), [kontrakt Service i START_NOT_STICKY](https://developer.android.com/reference/android/app/Service#START_NOT_STICKY).

## 16. Dokończenie poprzednich testów i kompilacji

Uruchomiono pełne polecenie z AGENTS na oryginalnym kodzie. Wynik: `BUILD FAILED` po **13 min 9 s**, z powodu trzech testów wymagających uprawnienia do tworzenia dowiązań symbolicznych Windows. Wszystkie pozostałe raportowane testy zakończyły się bez błędów. Następnie wykonano osobno wszystkie zadania lint i assemble z tego polecenia: `BUILD SUCCESSFUL` w 6 s. Nie zmieniano testów, nie pomijano klasy symlinków i nie zmieniano globalnej polityki Windows.

| Moduł | Przypadki | Zaliczone | Błędy | Pominięte |
| --- | ---: | ---: | ---: | ---: |
| shared | 1866 | 1861 | 3 | 2 |
| androidauto | 77 | 77 | 0 | 0 |
| common | 1884 | 1884 | 0 | 0 |
| home | 11 | 11 | 0 | 0 |
| **Razem** | **3838** | **3833** | **3** | **2** |

Trzy błędy to `AmbientWorkerOwnerLockSymlinkTest`: `aPlantedSymlinkIsRefusedAndItsTargetIsNotCreated`, `aSymlinkToAnExistingFileIsRefused`, `aRegularFileInsideASymlinkedDirectoryStillLocks`. Wyjątki powstają w `Files.createSymbolicLink()`, przed weryfikacją blokady. Lokalna próba potwierdza WinError 1314; bieżący token nie ma SeCreateSymbolicLinkPrivilege. Dwa pominięcia w `BydCarPlayCallQuotingTest` wynikają z warunku istnienia `/bin/sh`. Git Bash jest dostępny, ale ta klasa go nie wybiera. Pełne zielone CI wymaga powtórzenia w środowisku obsługującym te przypadki, np. Linux CI lub odpowiednio uprawnionym Windows. To ograniczenie środowiska pozostaje nierozwiązane; nie jest zamieniane na PASS.

Lint: androidauto 10, mobile 20, home 10 i maphost 2 ostrzeżenia; **zero błędów**. Zbudowano `mobile-debug.apk`, `home-debug.apk`, `maphost-debug.apk`. `scripts/check_public_tree.py` przeszedł. Szczegóły JDK/SDK/NDK, metadane i SHA-256 głównego APK znajdują się w uaktualnionym roadmapie. APK nie ma tożsamości runtime; nie był instalowany ani używany do testu połączenia.

Lokalne raporty: `shared/build/reports/tests/testDebugUnitTest/index.html`, `common/build/reports/tests/testDebugUnitTest/index.html`, analogiczne katalogi androidauto i samples/home; lint w `build/reports/lint-results-debug.html` odpowiednich modułów. Logi poleceń: `.android-sdk/bootstrap/ci.log` i `.android-sdk/bootstrap/build-lint.log`. W repozytorium pozostają tylko dokumenty, a wyniki/narzędzia są ignorowane przez Git. Nie wykonano `git push`.
