# Lokalny emulator Junsun — Windows

Konfiguracja referencyjna do rozwoju Tarmac Junsun Edition. To zwykły Android Tablet, nie Android Automotive i nie kopia firmware fizycznego radia.

## Zweryfikowany host

Pomiar z tej sesji: AMD Ryzen 5 7600, 6 rdzeni / 12 wątków; RAM 33 158 033 408 bajtów (30,88 GiB), dostępne około 9,5 GiB; dysk C: około 178 GiB wolnego przed instalacją. Dostępny RAM i miejsce zmieniają się podczas pracy.

Odczyt rejestru i Win32 API zastąpił niedostępne dla konta wykonawczego WMI. `IsProcessorFeaturePresent(21)` zgłosiło wirtualizację firmware. Między innymi z powodu działania hypervisora pojedyncze flagi CPU nie są rozstrzygające; funkcjonalny test oficjalnego emulatora zwrócił:

```text
accel:
0
WHPX(10.0.26300) is installed and usable.
```

Nie zmieniano ustawień Windows, BIOS, globalnego PATH ani globalnej ExecutionPolicy. Uruchomienie skryptów przez pliki BAT używa `-ExecutionPolicy Bypass` tylko w procesie PowerShell.

## SDK i AVD

Wykorzystano istniejący `.android-sdk`, cmdline-tools/latest, platform-tools 37.0.3, SDK 37.0, Build Tools 36.0.0, NDK 28.2.13676358 i Temurin JDK 25. Doinstalowano oficjalnym `sdkmanager`:

- Android Emulator 37.3.10.
- `system-images;android-31;google_apis;x86_64`, revision 14.

`avdmanager` jest częścią zainstalowanych Android SDK Command-line Tools; Android Studio nie jest potrzebne. Aplikacja i konfiguracja NDK obsługują `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`.

AVD `Junsun_V1_Plus` znajduje się w `.android-user/avd/`. Typ `medium_tablet`, Android 12 / API 31 / Google APIs x86_64, ekran 1280×720, landscape, 160 DPI, RAM 4096 MB, 4 CPU, partycja danych 16 GB, GPU auto. Język systemu `pl-PL`, strefa `Europe/Warsaw`. Sama aplikacja nie ma obecnie tłumaczenia polskiego i korzysta z dostępnego języka zastępczego.

Lokalne zmienne procesu: ANDROID_HOME / ANDROID_SDK_ROOT = `.android-sdk`, ANDROID_USER_HOME = `.android-user`, ANDROID_AVD_HOME = `.android-user/avd`, GRADLE_USER_HOME = `.gradle`. Java `user.home` kierowany jest do repozytorium, a cache Robolectric/Maven do `.android-sdk/bootstrap/m2`. Rozwiązuje to błędne domyślne `C:\.android` i brak dostępu do plików cache należących do innego konta.

## Uruchamianie

Dwuklik `START-JUNSUN.bat` uruchamia AVD, czeka maksymalnie 5 minut na `sys.boot_completed=1`, kompiluje i instaluje wariant simulation, otwiera Tarmac. `SIMULATOR-JUNSUN.bat` otwiera panel deweloperski. `DEPLOY-TARMAC.bat` ponawia deploy, `RUN-TESTS.bat` wykonuje stress testy i CI, `STOP-JUNSUN.bat` zatrzymuje wyłącznie ten emulator.

Polecenia z katalogu repozytorium:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/setup-junsun.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/start-junsun.ps1 -Deploy
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/deploy-junsun.ps1 -Variant Debug
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/junsun-screenshot.ps1 -Name main
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/junsun-logcat.ps1 -Dump
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/run-junsun-tests.ps1 -StressOnly
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/run-junsun-tests.ps1 -Instrumented
```

`start-junsun.ps1 -Resolution` przyjmuje `1024x600`, `1280x720`, `1280x800`, `1920x1080`. Zmienia wyłącznie ekran AVD przez `wm size`, zachowując DPI 160. Ponowne uruchomienie z parametrami domyślnymi przywraca profil referencyjny. Opcjonalne `-Gpu swiftshader` jest lokalnym fallbackiem dla problemów sterownika GPU; domyślnie pozostaje `auto`.

Wszystkie komendy urządzenia używają `adb -s emulator-5580`. Przed zmianami skrypty sprawdzają `ro.kernel.qemu=1` oraz `ro.boot.qemu.avd_name=Junsun_V1_Plus`. Fizyczny Samsung nie jest celem. `adb devices` służy wyłącznie do odczytu listy.

## Gdy wirtualizacja jest wyłączona na innym komputerze

Na tym komputerze WHPX działa; poniższych czynności nie wykonywano. Jeśli `emulator -accel-check` zgłasza brak akceleracji:

1. W Menedżerze zadań → Wydajność → CPU sprawdź „Wirtualizacja”.
2. Jeśli jest wyłączona: zapisz pracę, uruchom Ustawienia → System → Odzyskiwanie → Uruchamianie zaawansowane → Uruchom ponownie teraz → Rozwiąż problemy → Opcje zaawansowane → Ustawienia oprogramowania układowego UEFI. W UEFI odszukaj `SVM Mode` / `AMD-V` w ustawieniach CPU i włącz. Nazwa i położenie zależą od producenta płyty głównej; nie zmieniaj innych opcji. Zapisz ustawienie i uruchom Windows.
3. Otwórz `optionalfeatures.exe`. Zaznacz **Windows Hypervisor Platform / Platforma funkcji hypervisor systemu Windows**. Zatwierdź uprawnienia administratora i uruchom ponownie komputer, jeśli system tego wymaga.
4. Ponów `.android-sdk\emulator\emulator.exe -accel-check`, następnie `START-JUNSUN.bat`.

Źródła Google: [akceleracja emulatora](https://developer.android.com/studio/run/emulator-acceleration), [emulator z wiersza poleceń](https://developer.android.com/studio/run/emulator-commandline), [sdkmanager](https://developer.android.com/tools/sdkmanager), [avdmanager](https://developer.android.com/tools/avdmanager).
