# Radio użytkownika — dane ze zdjęć, 31.12.2026

Źródło: 11 zdjęć DevCheck przekazanych w archiwum `Zdjęcia w iCloud.zip`.
Lokalna kopia robocza zdjęć: `dist/device-photos/` (poza Git).
Są to wartości wyświetlane przez firmware i DevCheck, bez niezależnego odczytu ADB.

| Parametr | Wartość ze zdjęcia | Źródło |
| --- | --- | --- |
| Radio / samochód | Junsun V1 Plus / Kia Sorento XM 2011; bez CANBUS | Wcześniejsze informacje właściciela |
| Hardware SoC | MediaTek MT8768V/CX (MT6765), 8 × Cortex-A53 | IMG_6328 |
| Częstotliwości CPU | 4 rdzenie 400–1600 MHz, 4 rdzenie 900–2200 MHz | IMG_6328 |
| ABI | arm64-v8a; wymienione również armeabi-v7a i armeabi | IMG_6328, IMG_6334 |
| GPU | PowerVR Rogue GE8320 | IMG_6330 |
| API graficzne | OpenGL ES 3.2 build 1.13@5776728; Vulkan 1.1.131 | IMG_6330 |
| Ekran | 1280 × 720, 60 Hz, 160 dpi, 16:9 | IMG_6329 |
| HDR / szeroka gama | Brak według DevCheck | IMG_6329 |
| RAM / pamięć | 6 GB / 128 GB | IMG_6329, IMG_6331 |
| Model / board / device | tb8768p1_64_bsp | IMG_6333 |
| Produkt | vnd_tb8768p1_64_bsp | IMG_6333 |
| Producent | alps | IMG_6333 |
| Wersja systemu według DevCheck | Android 13 (Tiramisu), API 33, aarch64 | IMG_6334 |
| Poprawka zabezpieczeń | 5 grudnia 2024 | IMG_6334 |
| Data kompilacji | 29 grudnia 2025 09:36:42 | IMG_6334 |
| Kernel | Linux 4.19.191-ge74d8a19744e | IMG_6334 |
| Czujnik światła | MTK LIGHT jest wymieniony na liście | IMG_6335 |
| Dekodowanie wideo | H.264 / AVC i H.265 / HEVC oznaczone jako HW | IMG_6332 |

## Wnioski dla developmentu

- Ekran zgłasza 60 Hz. Docelowe 60 fps CarPlay jest zgodne z tym odświeżaniem;
  stabilność dekodowania, sieci i faktyczne tempo klatek wymagają próby na radiu.
- Testy odbiornika Bluetooth obejmują API 33, w tym BLUETOOTH_CONNECT i odczyt
  urządzenia z Intent przez API dostępne od Androida 13.
- Obecność MTK LIGHT oznacza, że firmware udostępnia taki sensor aplikacjom.
  Nie potwierdzono zmiennych odczytów lux ani fizycznego miejsca czujnika.
  Pozostałe wpisy MTK, np. krokomierz i wake gesture, także nie dowodzą fizycznej
  implementacji każdego sensora w radiu.
- Android 13 / API 33 jest wartością zgłoszoną przez DevCheck. Tekst build/fingerprint
  na tym samym zdjęciu zawiera `15`; wersje raportowane przez firmware są niespójne.
  Nie utożsamiać tego wpisu z niezależnym potwierdzeniem Androida 15.
- Dane CPU/GPU nie identyfikują protokołu ACC ani usług Bluetooth producenta.
  Nie włączać na tej podstawie integracji FYT/TEYES.

## Nadal brak

Wersja MCU, nazwa i wersja firmware z fabrycznego ekranu informacji, moduł Bluetooth,
rzeczywiste pasmo Wi-Fi i zachowanie czujnika światła podczas zasłaniania/odsłaniania.
Na zdjęciach nie ma także odczytu zdarzeń zapłonu/wybudzania.
