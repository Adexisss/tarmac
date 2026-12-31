# Ponawianie startu Bluetooth — 31.12.2026

## Odtworzone błędy

`PhoneBluetoothReceiver` zapisywał czas ostatniego uruchomienia przed uzyskaniem
rezerwacji w `JunsunStartGate`. Gdy inne żądanie zajmowało bramkę, zdarzenie ACL
nie uruchamiało aplikacji, ale blokowało następne zdarzenia przez 15 sekund.
Anulowanie wcześniejszego żądania nie usuwało tej dodatkowej blokady.

Wyjątek z `startActivity()` zwalniał rezerwację, lecz również pozostawiał czas
ostatniego uruchomienia. Kolejne zdarzenie ACL nie mogło ponowić startu od razu.

Dwa testy regresji w `PhoneBluetoothReceiverTest` uruchomiono przed zmianą
implementacji: oba nie przeszły. Log: `development-autostart-red.log`;
zachowany XML: `dist/logs/autostart-receiver-red.xml`.

## Zmiana

- Czas ostatniego uruchomienia jest zapisywany dopiero po przyjęciu żądania.
- Gdy otwarcie Activity zgłasza wyjątek, usuwany jest znacznik tej próby.
- Udany start nadal blokuje powtórzenia z jednej serii ACL przez 15 sekund.
- Nie dodano timera, pętli ponawiania ani nowego wykonawcy połączeń.
- Ręczne Disconnect, wybór iPhone'a i uprawnienia nadal ograniczają autostart.

Poprawka dotyczy kolejnych otrzymanych zdarzeń Bluetooth. Nie generuje zdarzeń ACC
Junsuna ani nie dowodzi, że firmware pozwala otworzyć aplikację z tła.
Powrót z `startActivity()` bez wyjątku nadal nie dowodzi wyświetlenia aplikacji.

## Walidacja

Pełne polecenie CI z AGENTS wykonano offline z `--continue`.
`development-autostart-ci.log`: BUILD FAILED; shared 1904 przypadki (3 błędy
symlinków Windows, 2 pominięcia), common 1978 przypadków (2 błędy animacji
okładek oraz UpdateAvailabilityTest z AccessDeniedException w ładowaniu
natywnego runtime Robolectric). Trzy testy odbiornika Bluetooth przeszły
w tym pełnym przebiegu. Pełne CI nie jest zielone.

Po zdjęciach właściciela rozszerzono odbiornik testowy o API 33 i przypadek
odmowy/późniejszego nadania BLUETOOTH_CONNECT. Przebieg końcowy
`development-autostart-final.log`: BUILD SUCCESSFUL, 82 testy bez błędów:

- PhoneBluetoothReceiverTest: 7 (API 29/33).
- JunsunStartGateTest: 5.
- JunsunRecoveryRegressionTest: 44.
- JunsunPhoneSelectionTest: 13.
- ClusterMusicTest: 8.
- ClusterSpeedometerSettingsTest: 5.

W tym samym przebiegu przeszły `:mobile:lintDebug` i
`:mobile:assembleStandaloneDebug`. Dwa testy animacji ponownie przeszły osobno;
ich niestabilność w pełnym zestawie pozostaje do wyjaśnienia.

Osobny przebieg `development-autostart-environment-check.log` potwierdził błąd
UpdateAvailabilityTest: 15 przypadków, 1 błąd AccessDeniedException do pliku
`nativeruntime-dist-compat-1.0.19.jar` w lokalnym cache Gradle. Ten problem
środowiska pozostaje nierozwiązany; nie zmieniano testu ani jego asercji.

## APK test2

`dist/Tarmac-Junsun-Bluetooth-test2.apk`, wersja `0.5.0-junsun-bt-test2`,
versionCode 45, pakiet `com.altair571.tarmac.hudtest`, 27 083 676 bajtów.
SHA-256: `380cd078f86bf62ed6d111ef5c4a21e0aed20e08416b4f23ad3e7ea7d7f80cfd`.
Podpis APK zweryfikowano i porównano z test1: ten sam certyfikat.
Wymagane lokalne zasoby runtime są obecne i zgodne bajtowo z test1
(porównano SHA-256 obu wpisów bez eksportowania ich treści); APK pozostaje poza Git.
Test1 zachowano bez zmian. Nie instalowano APK na radiu.

Test2 zawiera również wcześniejszą diagnostykę obrazu. Zachowuje zapisane
ustawienia, w tym liczbę klatek; dla próby 60 fps wybrać ten tryb i ponownie
połączyć CarPlay. Dane radia ze zdjęć: [profil urządzenia](JUNSUN_DEVICE_PROFILE.md).
