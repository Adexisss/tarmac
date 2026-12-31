# Tarmac — fork dla Junsun V1 Plus

Rozwijamy własną wersję [Tarmac](https://github.com/Altair571/tarmac) pod **bezprzewodowy CarPlay na radiu Junsun V1 Plus w Kia Sorento XM 2011**. Ten fork znajduje się w [Adexisss/tarmac](https://github.com/Adexisss/tarmac). Aplikację instalujemy na radiu z Androidem; iPhone pozostaje źródłem CarPlay.

## Nad czym pracujemy

Główny cel to pewne łączenie z iPhonem po uruchomieniu auta i odzyskiwanie sesji po utracie połączenia. Chcemy także zachować działającą obsługę przycisków kierownicy przez radio oraz poprawny powrót z kamery cofania.

Docelowy zestaw **nie ma CANBUS**. Nie budujemy własnej integracji CAN. Dokładny firmware, MCU i możliwości systemowego Bluetooth/Wi-Fi trzeba potwierdzić na urządzeniu; sama nazwa Junsun V1 Plus nie oznacza zgodności z adapterami TEYES ani FYT.

W tym forku rozwijamy:

- opcjonalny profil odzyskiwania Junsun: wspólną obsługę żądań startu, zachowanie stanu ponowień przy zmianie ekranu i dodatkową próbę po powrocie wybranego telefonu;
- respektowanie ręcznego rozłączenia — automatyka pozostaje zatrzymana do świadomego wybrania **Połącz**;
- zwalnianie żądania startu po przerwanym wyborze telefonu, odmowie uprawnienia lub niedostępnym Bluetooth;
- polskie tłumaczenia i diagnostykę czasu łączenia;
- eksperymentalne odłączanie profilu muzycznego Bluetooth aktywnego iPhone’a podczas CarPlay, z zapisem i przywracaniem poprzedniego stanu;
- zabezpieczenia usługi mapy dla launcherów: limity wymiarów, sprzątanie zasobów i zachowanie działającej mapy po odrzuceniu błędnego zamiennika;
- testy regresji, osobny wariant symulacyjny oraz skrypty do budowania i sprawdzania aplikacji.

Profil Junsun jest **eksperymentalny i domyślnie wyłączony**. Włączamy go w **Ustawienia → Zaawansowane → Junsun V1 Plus**; zmiana obowiązuje od następnego połączenia. USB i eksperymentalne Android Auto pozostają w projekcie, ale nie są głównym celem tego forka.

## Co jest sprawdzone, a co jeszcze przed nami

Mamy lokalne kompilacje APK, testy jednostkowe oraz testy symulacji na emulatorze Androida. Symulator sprawdza logikę aplikacji przy utracie sesji, zmianie ekranu i rozłączeniu; **nie odtwarza firmware radia, prawdziwego CarPlay ani fizycznego uśpienia MCU**.

Pełne lokalne kontrole na Windows zgłaszały trzy błędy przygotowania testów dowiązań symbolicznych z powodu braku uprawnień. Nie uznajemy tego za zielone CI; pozostaje weryfikacja całego zestawu na Linuksie.

Właściciel potwierdził uruchomienie CarPlay przez Wi-Fi na docelowym Junsunie i dobrą jakość obrazu. Muzyka działa po rozłączeniu Bluetooth radia „Kia Sorento”, natomiast ponowne połączenie Bluetooth powoduje pauzę. Dokładne źródło komendy pauzy na tym firmware pozostaje niepotwierdzone.

Wersja `0.5.0-junsun-bt-test1` dodaje domyślnie wyłączony przełącznik **Ustawienia → Zaawansowane → Wideo i dźwięk → Rozłącz muzykę Bluetooth radia podczas CarPlay (eksperymentalne)**. Instrukcja próby, ograniczenia i pochodzenie mechanizmu: [docs/JUNSUN_BLUETOOTH_AUDIO.md](docs/JUNSUN_BLUETOOTH_AUDIO.md). Poprawka nie zmienia parametrów obrazu. Jej zgodność z firmware Junsuna wymaga próby na radiu.

Przed nami nadal próby sprzętowe: zimny start, uśpienie/wybudzenie, powrót telefonu, ręczne rozłączenie, kamera cofania, rozmowy, Siri oraz dłuższa sesja audio/wideo.

## Dokumentacja naszych prac

- [Plan i wymagania dla Junsuna](JUNSUN_ROADMAP.md)
- [Zmiany profilu odzyskiwania](JUNSUN_CHANGELOG.md)
- [Opis symulacji i jej ograniczeń](JUNSUN_SIMULATION.md)
- [Konfiguracja emulatora](JUNSUN_EMULATOR_SETUP.md)
- [Dotychczasowe wyniki testów](JUNSUN_TEST_RESULTS.md) i [wyniki emulatora](JUNSUN_EMULATOR_RESULTS.md) — dotyczą opisanych tam przebiegów, nie każdej późniejszej zmiany
- [Audyt kodu z 30.12.2026](AUDYT-2026-12-30.md)
- [Integracja mapy z launcherami i limity protokołu](docs/LAUNCHER_INTEGRATION.md#3-embedded-live-map-for-launcher-developers)

## Pobieranie APK z GitHub Actions

Po wysłaniu zmian na `junsun-v1-plus` lub `main` workflow **Android checks** uruchamia testy, lint i kompilację. Gdy wszystkie kontrole zakończą się sukcesem, zapisuje APK jako artefakt **Tarmac-debug-source-only**, dostępny przez 30 dni.

1. Zaloguj się do GitHuba i otwórz zakładkę [Actions tego forka](https://github.com/Adexisss/tarmac/actions/workflows/android.yml).
2. Jeśli GitHub prosi o włączenie Actions dla forka, włącz je na tej stronie.
3. Wybierz przebieg **Android checks** dla gałęzi `junsun-v1-plus` i właściwego commita. Poczekaj na zielony wynik.
4. Na dole strony przebiegu, w sekcji **Artifacts**, kliknij **Tarmac-debug-source-only**.
5. Rozpakuj pobrany ZIP. W środku znajduje się `mobile-debug.apk` do instalacji na urządzeniu z Androidem.

Możesz również wybrać **Run workflow**, wskazać `junsun-v1-plus` i uruchomić budowanie ręcznie. Przy nieudanych testach lub kompilacji artefakt APK nie jest udostępniany; sprawdź logi oraz artefakt `test-reports`.

To wersja **debug ze źródeł**, bez lokalnych zasobów tożsamości potrzebnych do samodzielnego uwierzytelnienia CarPlay. Budowanie wariantu do prób z iPhonem na radiu opisują poniższa sekcja i [docs/BUILD.md](docs/BUILD.md).

## Budowanie i testy tego forka

Wymagania środowiska oraz lokalne zasoby potrzebne do samodzielnego połączenia z CarPlay opisuje [docs/BUILD.md](docs/BUILD.md). Zwykła kompilacja źródeł nie wystarcza do potwierdzenia połączenia z iPhonem.

```powershell
# Kompilacja debug (JDK i Android SDK muszą być skonfigurowane)
.\gradlew.bat :mobile:assembleDebug

# Testy bramki startowej i wyboru telefonu
.\gradlew.bat :common:testDebugUnitTest --tests '*JunsunStartGateTest' --tests '*JunsunPhoneSelectionTest'
```

Pełny zestaw kontroli jest w [AGENTS.md](AGENTS.md) i [.github/workflows/android.yml](.github/workflows/android.yml). Dla przygotowanego lokalnego środowiska Windows dostępne są również `RUN-TESTS.bat`, `START-JUNSUN.bat` i `SIMULATOR-JUNSUN.bat`. Nie zakładają one, że emulator jest fizycznym radiem. `BUILD-RADIO.bat` służy do lokalnego wariantu przeznaczonego do prób na radiu.

## Dokumentacja projektu bazowego

Poniżej zachowujemy opis funkcji, instalacji, ograniczeń i autorstwa projektu bazowego. Opisane integracje z innymi markami nie są potwierdzeniem ich działania na naszym Junsunie. Informacje o wydaniach projektu bazowego należy odróżniać od lokalnych APK tego forka.

**CarPlay and Android Auto for Android head units and phones.**

Tarmac turns an Android head unit, or an Android phone or tablet mounted in the car, into a CarPlay screen for your iPhone, and an Android Auto screen for Android phones (experimental). Install it on the head unit, not on the iPhone. You don't need a dongle, a Mac or an account.

<p align="center">
  <img src="docs/images/home-head-unit.png" alt="Tarmac Home on a head unit" width="68%">
  &nbsp;
  <img src="docs/images/home-phone.png" alt="Tarmac Home on a phone" width="22%">
</p>

> **Early test release.** Tarmac 0.5.0 gives the app a new look. It builds on 0.4.0, which was tested on an Android phone with an iPhone, and **not yet on a DUDU or FYT head unit**. The new screens were checked on an Android emulator and in screenshots at head-unit and phone sizes, not yet in a car. Reports from real cars are very welcome; see [Reporting problems](#reporting-problems).

## Features

- **CarPlay, wireless and wired.** It connects over Wi-Fi Direct, the head unit's hotspot or a shared Wi-Fi network, or over USB, and it can connect automatically when your iPhone's Bluetooth connects.
- **Android Auto (experimental).** Wired, plus wireless with Bluetooth auto-start. It can use the car's GPS instead of the phone's.
- **A Home screen made for the car:**
  - the CarPlay status and connect buttons, with a centre line that streams while Tarmac connects;
  - a Now Playing card with controls;
  - the next turn while a route runs;
  - USB, Android Auto and Settings as large tiles;
  - a background that takes calm colours from the album cover;
  - light and dark, with smooth changes between pages.
- **CarPlay Ultra (experimental, off by default).** The iPhone shows climate in the CarPlay dock, and with CarPlay Ultra chosen on the iPhone, its Climate, Radio and Vehicle apps.
  - On TEYES and FYT units, the climate comes from the head unit. Climate changes from the iPhone are a separate opt-in.
  - The unit's FM stations are passed to the Radio app too, but its screen stays blank for now: iOS wants a car maker's theme for it.
  - The Vehicle app shows the car data Tarmac already reads, such as charge, range, odometer and tyres. Read only.
  - All of this is built from the head units' firmware and has run only on a phone so far. See [docs/CARPLAY_ULTRA.md](docs/CARPLAY_ULTRA.md).
- **Music and directions in Android.** CarPlay's songs appear in the notification shade, on the lock screen and in launcher music widgets, and Apple Maps turns appear as a navigation notification.
- **Works on more devices:**
  - Phones and tablets get sensible defaults, such as a CarPlay size that matches the screen.
  - Head units have adapters for BYD, Geely/ECARX, TEYES and FYT/DUDU: start with the car, steering-wheel keys, reversing-camera hand-off, and the dashboard map on a second screen.
  - On TEYES and FYT units, a CAN-box card shows what your car's profile can show on the cluster or HUD.
  - On rooted FYT and TEYES units, Tarmac can use the head unit's own Apple authentication chip.
- **Make it yours:**
  - accent colour;
  - CarPlay car-button icon and name;
  - CarPlay size, dock side and right-hand drive;
  - navigation prompts and calls from the driver's side speakers (experimental);
  - day/night mode;
  - an album-colour background you can turn off.

<p align="center"><img src="docs/images/settings.png" alt="Tarmac Settings" width="80%"></p>

## Install

1. Download the latest `Tarmac-x.y.z.apk` and install it on the head unit or phone. Allow installs from unknown sources if Android asks.
2. Run one projection app at a time: close the head unit's built-in CarPlay app (ZLink, TLink and similar) while you use Tarmac.
3. Open Tarmac and follow the setup.

Android 7.0 or later is required.

## Connect

- **Wireless CarPlay:**
  - Pair your iPhone with the head unit's Bluetooth, then tap **Connect phone**.
  - Wi-Fi Direct is the simplest choice on phones.
  - If you use the head unit's own hotspot, the hotspot name and password in **Settings → Connection → Connection setup** must match the hotspot exactly.
- **Wired CarPlay:** plug the iPhone into a USB data port and allow CarPlay when the iPhone asks. On a phone, use a USB OTG adapter, or set Android's USB preference to "This device".
- **Android Auto:** connect the Android phone by USB, or turn on wireless Android Auto in **Settings → Advanced**.

[docs/INSTALL.md](docs/INSTALL.md) and [docs/CONNECTION_SETUP.md](docs/CONNECTION_SETUP.md) cover each connection in detail.

## Reporting problems

1. Reproduce the problem.
2. Open **Settings → Diagnostics → Save diagnostic report**.
3. [Open an issue](https://github.com/Altair571/tarmac/issues/new/choose), attach the `.txt`, and include:
   - the head unit model and firmware, or the phone model and Android version;
   - the iPhone or Android phone model and its OS version;
   - wireless or wired;
   - what you did and what happened.

Reports stay on the device until you choose to share them. See [docs/PRIVACY.md](docs/PRIVACY.md).

## Build from source

```sh
./gradlew :mobile:assembleDebug
```

Set `ANDROID_HOME`, or `sdk.dir` in `local.properties`. Source builds contain no accessory identity and cannot complete CarPlay authentication on their own. A personal build picks one up from a git-ignored `local-auth/offline-mfi/` folder, or from `DIPLAY_AUTH_ASSETS_DIR`. It can also authenticate through an Apple chip on a CH341 USB adapter or the head unit's own I2C bus. See [docs/BUILD.md](docs/BUILD.md).

Before a change is done, run the checks in [AGENTS.md](AGENTS.md).

## Status and legal

- **Not certified.** Tarmac is not certified by Apple or Google.
- **Accessory identities.** Release APKs bundle an experimental CarPlay accessory identity recovered from public Carlinkit firmware, the same one the upstream DiPlay project ships. From 0.4.1 they also bundle the Android Auto head-unit certificate published by [open-headunit](https://github.com/andreknieriem/open-headunit) (`O=Google-Android-Reference`). Their private keys can be extracted from the APK, and a future iOS or Android Auto update may stop accepting either.
- **Car controls.** CarPlay Ultra's own theme and gauges need a car maker's signed asset, which Tarmac does not have. The Ultra experiment covers climate, radio and car data instead. [docs/CARPLAY_ULTRA.md](docs/CARPLAY_ULTRA.md) and [docs/CAR_CONTROLS.md](docs/CAR_CONTROLS.md) explain what works.
- **Safety.** Use Tarmac at your own risk, and set it up while parked.

CarPlay is a trademark of Apple Inc., and Android Auto is a trademark of Google LLC. Tarmac is not affiliated with or endorsed by Apple, Google or any car maker.

## Credits and licence

Tarmac is a fork of [DiPlay](https://github.com/shihabal3amri/DiPlay) by shihabal3amri, which builds on [xcertplay](https://github.com/shilapi/xcertplay) (GPL-3.0) and adapts its home and settings UI from [DiAuto](https://github.com/shihabal3amri/DiAuto) (AGPL-3.0). It bundles the [Inter](https://github.com/rsms/inter) typeface (SIL Open Font License 1.1).

CarPlay's vehicle-state protocol in Tarmac (climate, radio and car data, part of the CarPlay Ultra experiment) is ported from LIVI (GPL-3.0-or-later). Based on LIVI by Lasse Heitgres (https://github.com/f-io/LIVI).

Tarmac is released under the GPL-3.0; see [LICENSE](LICENSE). The licences of the work it builds on are in [docs/THIRD_PARTY_NOTICES.md](docs/THIRD_PARTY_NOTICES.md) and [docs/licenses](docs/licenses). Keep those notices when you distribute modified versions.
