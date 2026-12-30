# Tarmac Junsun Edition 0.1.1 — stabilizacja

Wydanie 0.1.1 stabilizuje opcjonalny profil z 0.1. Domyślne ustawienie pozostaje OFF. Nie dodano nowych funkcji platformowych. Szczegóły dowodów testowych i granic zmian: [JUNSUN_REVIEW_FIXES.md](JUNSUN_REVIEW_FIXES.md). Końcowe wyniki CI i dane APK: [JUNSUN_TEST_RESULTS.md](JUNSUN_TEST_RESULTS.md).

Zmiany względem zachowanej kopii 0.1:

- `common/src/main/java/com/shilapi/xcertplay/JunsunRecoveryPolicy.kt` — ACTIVE kasuje pending retry; BLOCKED i STOPPED_BY_USER nie podlegają automatycznym przejściom; trwała epoka anulowania; osobne liczniki procesu i sesji oraz poprzednia przyczyna zakończenia.
- `common/src/main/java/com/shilapi/xcertplay/JunsunStartGate.kt` — nowy rejestr dopuszczania startów, bez schedulerów; token żądania, etapy, owner, anulowanie i handoff.
- `common/src/main/java/com/shilapi/xcertplay/CarPlayHostActivity.kt` — anulowanie istniejącego Runnable po ACTIVE/trwałym błędzie, guard terminalny, przyjęcie rezerwacji i token diagnostyczny sesji zachowywany podczas adopcji.
- `common/src/main/java/com/shilapi/xcertplay/DiPlayActivity.kt` — scalanie automatycznych żądań przed kolejką Handler; powtarzalne, ograniczone warm resume; oddzielenie świadomego Connect od kontynuacji; zgody, P2P i odtworzenie Activity związane z bieżącym żądaniem; poprawny pierwszy resumed.
- `common/src/main/java/com/shilapi/xcertplay/PhoneBluetoothReceiver.kt` — rezerwacja przed asynchronicznym startActivity; uwalnianie po zgłoszonym niepowodzeniu.
- `shared/src/main/java/com/shilapi/xcertplay/orchestration/RecoveryTiming.kt` — zerowanie pomiarów dla nowej próby i ochrona przed zakończeniem pomiaru starszej generacji.
- `shared/src/main/java/com/shilapi/xcertplay/orchestration/CarPlayController.kt` — rozpoczęcie nowej próby diagnostycznej w runWireless; bez zmiany uwierzytelniania i parametrów transportu.
- `common/src/test/java/com/shilapi/xcertplay/JunsunRecoveryRegressionTest.kt` — rozszerzona macierz review, OFF/ON, trzy warm resume, Disconnect, uprawnienia, P2P, ACTIVE/adopcja i BLOCKED.
- `common/src/test/java/com/shilapi/xcertplay/JunsunStartGateTest.kt` — nowe testy etapów, ownera, anulowania oraz utraty stanu procesu.
- `shared/src/test/java/com/shilapi/xcertplay/orchestration/RecoveryAttemptTimingTest.kt` — nowy test wewnętrznej próby Wireless, bez prawdziwego transportu.
- `JUNSUN_CHANGELOG.md`, `JUNSUN_TEST_RESULTS.md` — aktualizacja; `JUNSUN_REVIEW_FIXES.md` — nowy opis review i dowodów.

Ustawienia, tłumaczenia, audio, wideo, CANBUS, klawisze, uwierzytelnianie i polityka zasilania nie otrzymały nowych funkcji w 0.1.1. Nie wykonywano commit ani push. Poniżej pozostaje historia 0.1, obejmująca również pliki zmienione względem upstream.

---

# Tarmac Junsun Edition 0.1 — zmiany

Baza: `49e4b6ecb96ee3cc5b781b86b01001eff32cd852`, gałąź `junsun-v1-plus`, 29 grudnia 2026 r. Wersja 0.1 oznacza tę edycję i nazwę artefaktu; bazowe metadane aplikacji pozostają `0.5.0-hud-test`, applicationId `com.altair571.tarmac.hudtest`. Nie wykonano commit ani git push.

## Zakres

Dodano opcjonalną politykę **Junsun V1 Plus – Enhanced Recovery (experimental)**. Domyślnie jest **OFF**. Przełącznik znajduje się wyłącznie w **Settings → Advanced → Junsun V1 Plus (experimental)**. Zapis dotyczy następnego połączenia i używa istniejącego paska „Reconnect now”; sam zapis nie rozłącza telefonu.

Właściciel sesji nadal korzysta z istniejącego `reconnectAfterLoss()` / `restartCarPlay()` i jednego Runnable hosta. `JunsunRecoveryPolicy` przechowuje stan i rozstrzyga dopuszczenie próby; nie ma własnego timera, serwisu, alarmu, zadania WorkManager ani pętli reconnect. Nie dodano detekcji ACC Junsuna.

## Zmiany po włączeniu profilu

- Rejestr odróżnia łączenie, sesję aktywną, nieaktywną, oczekującą na reconnect, zatrzymywanie, ręczne zatrzymanie i trwałą blokadę.
- Gdy wybrany iPhone zgłosi ACL_CONNECTED po wyczerpaniu przejściowego recovery, obecny owner może wykonać **jedną** dodatkową próbę. Nie dostaje nowego budżetu pięciu prób. Duplikaty ACL nie tworzą kolejnych prób. Sesja aktywna, pending retry, teardown, menu oraz trwała blokada wykluczają tę ścieżkę.
- Budżet startu, licznik backoff, stan zatrzymania i oczekujący termin retry przechodzą razem z sesją do nowej aktywności. Stary Runnable jest anulowany, a nowy zachowuje pozostały czas do pierwotnego terminu. Przejęcie ekranu nie zużywa nowej próby.
- Stare callbacki UI/statusów nie zmieniają stanu nowego ownera. Dozwolony pozostaje zapis istniejących śladów teardown w diagnostyce; nie steruje on nową sesją.
- Krótkie active→ended nie zeruje od razu backoff. Reset następuje po istniejącym okresie stabilności 60 s od pierwszej klatki tej samej sesji; warunkiem jest nadal aktywny stan. Timer stabilności także podąża za adopcją.
- Gdy działająca sesja odzyska aktywność przed terminem zaplanowanej pełnej przebudowy, profil anuluje zbędny restart. Sam odtworzony z pamięci status RunningWireless podczas adopcji nie usuwa potwierdzonej utraty połączenia.
- Warm resume istniejącego Home bez sesji może raz poprosić o autoconnect, jeśli użytkownik włączył connect-on-open, wybrał iPhone i transport Wireless, konfiguracja pozwala na start i nie obowiązuje ręczne zatrzymanie. To nie jest sygnał zapłonu ani pętla startująca po każdym onResume.
- Ręczne Disconnect z Home, powiadomienia i wyjścia aplikacji blokuje automatyczne wznowienia profilu. Znacznik pozostaje także po restarcie procesu; jawne Connect ponownie uzbraja start. Nie jest kasowany przez sam ACL lub ekran Home.
- `ControlEnded` pozostaje informacyjny. Nie dodano globalnej reguły „każdy ControlEnded = awaria”. Poprawny koniec bootstrapu Bluetooth nie przerywa sprawnej sesji.

OFF zachowuje dotychczasowe decyzje recovery. Porównanie ON/OFF obejmuje także zachowania oryginalnego kodu, które celowo nie są naprawiane globalnie. Szczegóły: [JUNSUN_TEST_RESULTS.md](JUNSUN_TEST_RESULTS.md).

## Diagnostyka

Istniejący raport TXT zawiera teraz stałe kategorie: bieżący profil i wybór na następne połączenie, źródło wejścia (launcher/boot/car-start/Bluetooth/warm-resume/manual), stan sesji, numer uruchomienia kontrolera w procesie, przyczynę reconnect, ostatnią przyczynę zakończenia i informację o wznowieniu aktywności.

`RecoveryTiming` mierzy monotonicznie sumę jawnego oczekiwania na gotowość Bluetooth i połączenie RFCOMM, czas przygotowania wybranego backendu Wi-Fi oraz czas od rozpoczęcia pełnej próby hosta do pierwszej zgłoszonej klatki. Brak osiągniętego etapu to `unknown`. Są to metryki jednej pełnej próby kontrolera; nie zastępują istniejących numerów generacji/run dla lokalnych restartów wireless. Nie oznaczają czasu gotowości całego radia od zapłonu.

Nowe pola nie zapisują nazwy ani adresu telefonu, SSID, haseł, tokenów, kluczy, wyjątków o dowolnej treści ani payloadów protokołu. Dodatkowe źródło z Intent jest wybierane z zamkniętego enumu; nie steruje zgodą na połączenie. Nie zmieniono tokena procesu używanego przez istniejący autoconnect.

## Ustawienia i wygląd

Nowa karta używa `filteredSection`, przypisania do jednej kategorii, istniejącego `toggle()` i wspólnych tokenów stylistyki. Nie wprowadzono własnych kolorów, promieni, rozmiarów ani odstępów. Dodano trzy zasoby `settings_junsun_recovery_*` do wszystkich 11 katalogów językowych z wymaganym sufiksem eksperymentalnym. Zrzuty przy 1,5× font scale obejmują układ kompaktowy, pełny i arabski RTL; wariant kompaktowy jest także sprawdzany przy density 320 dpi.

## Lista plików implementacji

Zmodyfikowane:

- `.gitignore` — lokalne artefakty `dist/` (APK i paczka do przeglądu) pozostają poza Git.
- `common/src/main/java/com/shilapi/xcertplay/BootReceiver.kt` — diagnostyczne źródło BOOT.
- `common/src/main/java/com/shilapi/xcertplay/CarStartLaunch.kt` — diagnostyczne źródło CAR_START.
- `common/src/main/java/com/shilapi/xcertplay/CarPlayHostActivity.kt` — integracja polityki, adopcja, guardy ownera, istniejący scheduler i rejestr sesji.
- `common/src/main/java/com/shilapi/xcertplay/DiPlayActivity.kt` — karta Advanced, warm resume, jawny/automatyczny start i eksport diagnostyki.
- `common/src/main/java/com/shilapi/xcertplay/DiPlaySessionService.kt` — respektowanie ręcznego STOP i istniejącego task removal.
- `common/src/main/java/com/shilapi/xcertplay/PhoneBluetoothReceiver.kt` — przekazanie powrotu wybranego telefonu obecnemu ownerowi.
- `shared/src/main/java/com/shilapi/xcertplay/orchestration/CarPlayController.kt` — wyłącznie opcjonalne pomiary istniejących oczekiwań BT/Wi-Fi; bez zmiany protokołu.

Nowe pliki kodu i testów:

- `common/src/main/java/com/shilapi/xcertplay/JunsunRecoveryPolicy.kt` — polityka, preferencje i bezpieczne kategorie diagnostyczne.
- `shared/src/main/java/com/shilapi/xcertplay/orchestration/RecoveryTiming.kt` — izolowane metryki próby.
- `common/src/test/java/com/shilapi/xcertplay/JunsunRecoveryRegressionTest.kt` — 23 deterministyczne testy hosta, receivera i OFF/ON.
- `common/src/test/java/com/shilapi/xcertplay/JunsunRecoverySettingsTest.kt` — cztery testy ustawień, diagnostyki i screenshotów.
- `shared/src/test/java/com/shilapi/xcertplay/orchestration/RecoveryTimingTest.kt` — dwa testy zegara i brakujących etapów.

Nowe pliki zasobów:

- `common/src/main/res/values/strings_junsun_recovery.xml`
- `common/src/main/res/values-ar/strings_junsun_recovery.xml`
- `common/src/main/res/values-es/strings_junsun_recovery.xml`
- `common/src/main/res/values-it/strings_junsun_recovery.xml`
- `common/src/main/res/values-ja/strings_junsun_recovery.xml`
- `common/src/main/res/values-ko/strings_junsun_recovery.xml`
- `common/src/main/res/values-ru/strings_junsun_recovery.xml`
- `common/src/main/res/values-tr/strings_junsun_recovery.xml`
- `common/src/main/res/values-uk/strings_junsun_recovery.xml`
- `common/src/main/res/values-zh-rCN/strings_junsun_recovery.xml`
- `common/src/main/res/values-zh-rTW/strings_junsun_recovery.xml`

Dokumenty dostarczone z implementacją: `JUNSUN_CHANGELOG.md`, `JUNSUN_TEST_RESULTS.md`. Wcześniejsze `JUNSUN_ROADMAP.md` i `JUNSUN_RECOVERY_ANALYSIS.md` pozostają analizą stanu bazowego. APK i screenshoty są artefaktami ignorowanymi przez Git.

## Granice wydania

Nie zmieniono uwierzytelniania CarPlay, CANBUS, przycisków kierownicy, parametrów audio/wideo, ZLinka ani polityki zasilania; brak nowych WakeLock/WifiLock. Obecny zestaw auta nie ma CANBUS, a przyciski pozostają obsługiwane przez radio.

Nie dodano przywracania sesji po zabiciu procesu ani START_STICKY. Profil nie zapewni RFCOMM, jeśli firmware Junsuna go nie udostępnia. Nie wprowadzono arbitralnych timeoutów ani zgadywanych zdarzeń MCU/ACC.

Artefakt jest debug APK ze źródeł, bez dołączania tożsamości runtime. Nie był instalowany na radiu; działanie z Junsunem/iPhone'em wymaga istniejącego, dostępnego sposobu uwierzytelniania i testu sprzętowego. Wyniki automatyczne nie potwierdzają usunięcia problemów ZLinka podczas jazdy.
