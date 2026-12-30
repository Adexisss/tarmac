# Tarmac Junsun Edition 0.1.1 — poprawki po review

Gałąź: `junsun-v1-plus`. Baza upstream: `49e4b6ecb96ee3cc5b781b86b01001eff32cd852`. Porównanie 0.1 odnosi się do zachowanej lokalnej kopii źródeł `.android-sdk/bootstrap/junsun-0.1-source/`, a nie do osobnego commitu. Nie wykonano commit ani push.

## Metoda i zakres dowodów

Najpierw dodano dziesięć testów `review*` do `JunsunRecoveryRegressionTest`. Uruchomione na implementacji 0.1 wszystkie zakończyły się nieudaną asercją. Wyniki zachowano w `junsun-0.1.1-red.log` i `junsun-0.1.1-red-results.xml`. Testy korzystają z Robolectric, kontrolowanego zegara głównego Looper, `PausedExecutorService` i atrap kontrolera; nie otwierają prawdziwej sesji CarPlay. Odtworzenie dotyczy kolejności zdarzeń w kodzie, nie potwierdza zachowania firmware Junsuna.

Później dodano test nowej sesji diagnostycznej, osobny test pomiarów wewnętrznej próby Wireless, test odtworzenia aktywności podczas zgody oraz dodatkowe testy rezerwacji i OFF. Nie nazywamy dodatkowych testów nowego API testami uruchomionymi na 0.1.

## Potwierdzone problemy i poprawki

| Priorytet / problem | Dowód przed poprawką | Zmiana | Dowód po poprawce |
| --- | --- | --- | --- |
| P0: ACTIVE podczas adopcji | `reviewRecoveredActiveSessionSurvivesAdoptionAndOriginalRetryDeadline`: pending → ACTIVE → adopcja → pierwotny termin powodował restart | `active()` usuwa pending i anuluje Runnable bez unieważniania callbacków działającego kontrolera. `queued()` odrzuca ACTIVE. Adopcja przenosi tylko rzeczywiście oczekujące retry | Ten sam kontroler i ACTIVE po 30 s; brak restartu i dodatkowego teardown |
| P0: duplikat automatycznego startu | `reviewAutomaticSourcesShareOneReservationBeforeSessionRegistration`: trusted Bluetooth intent i resume przed rejestracją hosta uruchamiały dwie projekcje | `JunsunStartGate` rezerwuje start przed `Handler.post` i przed startActivity odbiornika Bluetooth. Rezerwacja obejmuje zgodę, wybór telefonu i asynchroniczne otwarcie hosta; rejestracja sesji ją zużywa | Jedna projekcja; dodatkowe testy etapów, anulowania, handoff i callbacków |
| P1: warm resume tylko raz | `reviewThreeIndependentWarmResumeConnectionLossCycles`: drugi cykl nie rozpoczynał połączenia | Zamiast flagi do końca życia Activity używany jest numer zarejestrowanej sesji. Bez nowej sesji kolejne resume nie odnawia uprawnienia do startu | Trzy niezależne cykle przechodzą; powroty z ustawień/dialogów bez nowej sesji nie uruchamiają następnych prób |
| P1: kontynuacja kasowała Disconnect | `reviewContinuationCannotClearLaterManualDisconnect`, `reviewPermissionResultCannotClearLaterManualDisconnect`, `reviewDelayedWifiResetCallbackCannotClearManualDisconnect` | `explicitConnect()` wywołują tylko świadome akcje Connect / Reset and connect. Kontynuacje mają token rezerwacji i trwałą epokę anulowania. `userStop()` zapisuje blokadę i epokę przed anulowaniem oczekującej pracy | Spóźniona zgoda, callback P2P, queued auto start oraz stary owner nie mogą odblokować połączenia; nowy ręczny Connect może |
| P1: trwały BLOCKED nadpisywany przez cleanup | `reviewBlockedPolicyCannotBeOverwrittenByLostOrQueued`, `reviewPermanentWifiFailureCancelsPendingRetryAndRejectsLateLoss` | BLOCKED i STOPPED_BY_USER są stanami terminalnymi dla automatycznych przejść. Trwałe błędy kasują pending/Runnable i ustawiają stopped; callbacki sesji nie omijają blokady | Po 30 s, late loss i wykonaniu teardown pozostaje BLOCKED i jeden kontroler |
| P2: pierwsze resume Bluetooth błędnie oznaczone jako wznowienie | `reviewBluetoothFirstResumeIsNotReportedAsAnActivityResumption` | Osobny znacznik faktycznego resume Home zamiast `initialLaunch`, które wcześniej zmieniał intent Bluetooth | Pierwsze resume ma `resumed=false` |
| P2: licznik procesu udawał licznik sesji | `reviewDiagnosticsSeparateProcessAndSessionAttempts`, `reviewNewSessionRetainsPreviousEndButResetsSessionAttempt` | Osobne processAttempts, processSessions i sessionAttempt; token diagnostyczny sesji przechodzi przez adopcję i wewnętrzny restart hosta. Przechowywane są sessionEnd i previousSessionEnd | Próba po retry ma numer 2 w tej samej sesji; nowa sesja zaczyna od 1 i zachowuje poprzednią przyczynę |
| P2: pomiary poprzedniej próby Wireless | `RecoveryAttemptTimingTest.nextWirelessAttemptDoesNotReusePreviousFrameOrRadioWaits` nie przeszedł przed zmianą | `RecoveryTiming.beginAttempt()` na początku prawidłowej generacji `runWireless`; brak starych czasów BT/Wi-Fi/klatki. Zakończenie starego pomiaru nie dopisuje danych do nowej generacji | Nowa próba raportuje unknown do czasu wystąpienia własnych zdarzeń |
| Regresja wykryta podczas stabilizacji: transport po odtworzeniu Activity przy zgodzie | `reviewPermissionHandoffRetainsOriginalTransportAndOneLaunch`: test przed poprawką wskazał zmianę USB na Wireless | Nowy owner odtwarza wybór transportu z rezerwacji, zamiast używać domyślnego `true` | Oryginalny transport i pojedynczy launch po callbacku zgody |
| P2: trwały błąd Wi-Fi nie miał własnej przyczyny zakończenia | `reviewPermanentFailureKeepsEndReasonThroughLateCleanup` | Rejestrowane jest WIFI_RESET_REQUIRED / CONFIGURATION; spóźniony Failed w stanie terminalnym nie zmienia tych danych | Late Failed i SessionEnded zachowują przyczynę trwałego błędu |
| Regresje rozwojowe nowej bramki: anulowanie i istniejące reconnect | `reviewCancelHotspotDialogReleasesAdmissionWithoutClearingManualStop`, `reviewExistingSettingsReconnectCanReplaceARegisteredSession`, `reviewSetupFailureReleasesReservationWithoutResumeLoop` | Cancel / błąd warunków początkowych uwalniają rezerwację. Istniejące reconnect z ustawień może zastąpić zarejestrowaną sesję, nadal bez kasowania blokady Disconnect | Zakończone żądanie nie blokuje następnego; Apply and reconnect nadal uruchamia jedną projekcję |

Trzy ostatnie regresje bramki oraz zachowanie transportu przy odtworzeniu Activity znaleziono w rozwojowej implementacji 0.1.1 i usunięto przed wydaniem. **Nie są przypisywane wersji 0.1.** Dla testu anulowania poprawiono fixture o wykonanie callbacku przycisku na Looper, a następnie potwierdzono ponownie RED przez izolowane przywrócenie starego pustego callbacku. Log i XML `junsun-0.1.1-cancel-red` pokazują poprawny dowód; końcowe źródło zostało odtworzone przed CI.

`reviewAclIntentResumeAndConnectOnOpenConvergeBeforeHostRegistration` sprawdza także prawdziwą ścieżkę odbiornika ACL w Robolectric, intent z rezerwacją, powtórny onNewIntent, connect-on-open i kolejne resume przed utworzeniem hosta. Powstaje jeden host. Test zachowania źródła BLUETOOTH przy nakładaniu żądań przeszedł po poprawce scalania — nie udowodniono dodatkowego, niezależnego błędu źródła w tej kolejności.

## Model startu i własności

`JunsunStartGate` ma wyłącznie stan: RESERVED → QUEUED → EXECUTING → WAITING lub LAUNCHING. WAITING może wrócić do EXECUTING tylko raz dla bieżącego żądania i ownera. Rezerwacja kończy się przy rejestracji sesji, ręcznym Disconnect, anulowaniu albo zgłoszonym niepowodzeniu otwarcia. Nowa świadoma akcja Connect zastępuje wcześniejszą rezerwację.

Odtwarzana aktywność przejmuje rezerwację przez identyfikator zapisany w Bundle. Stary owner traci prawo do callbacków; QUEUED zostaje dopuszczone do jednego ponownego umieszczenia na istniejącym Handler. Oczekująca zgoda zachowuje request oraz transport. Przerwanie procesu usuwa rezerwacje z pamięci; blokada ręcznego rozłączenia pozostaje w SharedPreferences. Stary identyfikator intentu bez rezerwacji nie jest uznawany za nową prośbę użytkownika.

Identyfikator jest losowy, procesowy i nie trafia do raportu. Nie jest elementem uwierzytelniania CarPlay. Token zaufanego wywołania Bluetooth pozostaje dotychczasowym tokenem procesu.

Jeden owner sesji nadal znajduje się w `CarPlayBackgroundSession`. Jedyny scheduler reconnect pozostaje w `CarPlayHostActivity.scheduleReconnect()`. Nie dodano timera, serwisu, alarmu, WorkManager ani oddzielnej pętli reconnect. Handler startu aktywności istniał przed zmianą; bramka jedynie scala dopuszczenie żądań.

## Zgodność OFF i ograniczenia

Rezerwacje i nowa polityka recovery są używane wyłącznie po włączeniu profilu. OFF zachowuje dotychczasowe dopuszczanie automatycznych startów — test `reviewOffRetainsLegacyAutomaticLaunchAdmission` świadomie oczekuje dwóch startów dla dwóch żądań bez zarejestrowanej sesji. Naprawa P0 dotyczy ON, zgodnie z wymaganiem zachowania OFF. Raportowanie jest dostępne w obu profilach i nie zmienia transportu.

Nie utożsamiamy każdego resume z ACC. Numer sesji jest dowodem nowego cyklu aplikacji, nie sygnałem producenta. Nie potwierdzono na sprzęcie: zachowania firmware po zapłonie, faktycznego czasu dostępności RFCOMM/P2P, ubijania procesu przez MCU ani wpływu ZLink. Nie zmieniano tych obszarów na podstawie hipotez.

Android może zignorować startActivity z tła bez rzucenia wyjątku. Bramka nie potwierdza wyświetlenia hosta i nie dodaje timeoutu z nowym schedulerem. Dotychczasowe powiadomienie oraz ręczne Connect pozostają drogami wejścia. Ta granica wymaga sprawdzenia na radiu.

Nie zmieniono uwierzytelniania, parametrów audio/wideo, CANBUS, klawiszy, ZLink ani zachowania stałych WakeLock/WifiLock. Samochód nie ma deklarowanego wcześniej adaptera CANBUS; przyciski obsługuje radio. APK nadal nie zawiera tożsamości runtime CarPlay.

Końcowe liczby CI, SHA-256, rozmiary i ograniczenia środowiskowe znajdują się w [JUNSUN_TEST_RESULTS.md](JUNSUN_TEST_RESULTS.md). Pełny wykaz źródeł zawiera [JUNSUN_CHANGELOG.md](JUNSUN_CHANGELOG.md).
