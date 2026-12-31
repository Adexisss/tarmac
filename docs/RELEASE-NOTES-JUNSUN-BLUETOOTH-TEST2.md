# Tarmac Junsun — Bluetooth test2

**Wersja:** `0.5.0-junsun-bt-test2`  
**Data:** 31 grudnia 2026  
**Status:** wersja testowa do sprawdzenia na radiu Junsun V1 Plus.

## Zmiany względem test1

### Pewniejsze ponawianie autostartu Bluetooth

Naprawiono dwa przypadki, w których następne zdarzenie połączenia iPhone'a przez
Bluetooth mogło zostać zignorowane przez 15 sekund:

- Odrzucona próba startu, gdy inne żądanie połączenia było w toku, nie zużywa już
  blokady kolejnych uruchomień.
- Gdy system zgłosi błąd otwierania Tarmac, następne zdarzenie Bluetooth może
  od razu ponowić próbę.

Po udanym żądaniu otwarcia aplikacji nadal działa ochrona przed wielokrotnym
uruchomieniem z jednej serii zdarzeń Bluetooth. Ręczne **Rozłącz** nadal blokuje
automatyczne wznowienie w profilu Junsun Enhanced Recovery.

Poprawka nie dodaje samodzielnej pętli ponawiania. Kolejna próba wymaga kolejnego
zdarzenia Bluetooth. Uruchamianie aplikacji w tle nadal zależy od firmware radia;
nie dodano dedykowanej obsługi sygnału zapłonu ACC Junsuna.

### Diagnostyka rozjaśniania obrazu CarPlay

Raport diagnostyczny zawiera teraz zapisane ustawienia jasności, kontrastu,
nasycenia, temperatury kolorów oraz trybu dzień/noc CarPlay.

Dziennik sesji zapisuje początkowe ustawienia obrazu i zmiany filtra głównego
TextureView, w tym włączenie porównania z oryginałem. Identyczne stany nie tworzą
powtarzających się wpisów. Raport zaznacza, że korekcja obrazu dotyczy TextureView;
zapisane ustawienia nie dowodzą nałożenia filtra na wyjście SurfaceView.

To rozszerzenie diagnostyki zgłoszonego problemu, nie potwierdzona naprawa
samoczynnego rozjaśniania i zbyt intensywnych kolorów.

## Funkcja zachowana z test1

Wersja zawiera eksperymentalną opcję **Rozłącz muzykę Bluetooth radia podczas
CarPlay**. Próbuje odłączyć profil muzyczny A2DP wybranego iPhone'a, aby usunąć
obserwowane pauzowanie Spotify. Po zakończeniu CarPlay próbuje przywrócić
wcześniejszy stan. Dostęp do profilu i skuteczność przywracania zależą od firmware.

Opcja jest domyślnie wyłączona i znajduje się w **Ustawienia → Zaawansowane →
Wideo i dźwięk**. Zmiana obowiązuje od następnego połączenia CarPlay.
Szczegóły: [opis próby poprawki muzyki Bluetooth](JUNSUN_BLUETOOTH_AUDIO.md).

## Obraz i 60 fps

Obsługa 60 fps pozostaje dostępna. Aktualizacja zachowuje zapisaną liczbę klatek
i ustawienia obrazu; nie wymusza 60 fps.

Do próby wybierz **Ustawienia → Wyświetlacz → Liczba klatek → 60 fps**,
a następnie ponownie połącz CarPlay. Radio według dostarczonych zdjęć zgłasza
ekran 1280 × 720 przy 60 Hz. Faktyczna płynność CarPlay wymaga sprawdzenia
na urządzeniu podczas dłuższej sesji.

## Aktualizacja

1. Zainstaluj `dist/Tarmac-Junsun-Bluetooth-test2.apk` jako aktualizację test1.
2. Zachowaj dane aplikacji. Pakiet, certyfikat podpisu i lokalne zasoby runtime
   sprawdzono względem test1 — są zgodne.
3. Sprawdź zapisane ustawienia automatycznego połączenia i wybór iPhone'a.
4. Jeśli testujesz 60 fps, wybierz ten tryb i ponownie połącz CarPlay.

Poprzedni `Tarmac-Junsun-Bluetooth-test1.apk` pozostaje zachowany.
Test2 nie został automatycznie zainstalowany na radiu.

## Co sprawdzić na radiu

- Start po pełnym uruchomieniu radia oraz po wybudzeniu z postoju.
- Automatyczne połączenie po powrocie wybranego iPhone'a przez Bluetooth.
- Powrót po nieudanej próbie startu i brak podwójnego uruchamiania CarPlay.
- Respektowanie ręcznego **Rozłącz**.
- Spotify, Siri, rozmowy i przyciski kierownicy przy włączonej opcji odłączania
  muzyki Bluetooth oraz powrót zwykłej muzyki Bluetooth po zakończeniu CarPlay.
- Płynność przy 60 fps i zachowanie kolorów po dłuższym używaniu.

Jeżeli obraz ponownie zrobi się zbyt jasny, zanotuj godzinę i zapisz raport
diagnostyczny przed rozłączeniem.

## Walidacja i ograniczenia

Końcowy zestaw 82 testów przeszedł bez błędów. Obejmuje odbiornik Bluetooth na
API 29 i 33, rezerwacje startu, wybór telefonu, odzyskiwanie połączenia oraz
wybrane testy widoków. Przeszły także lint aplikacji i kompilacja samodzielnego APK.

Pełne CI nie jest zielone. W pełnym przebiegu wystąpiły trzy błędy tworzenia
symlinków na Windows, dwa błędy testów animacji okładek oraz błąd dostępu do pliku
natywnego runtime Robolectric. Testy animacji przeszły w krótszym przebiegu;
błąd dostępu wystąpił także w osobnym sprawdzeniu.

Testy lokalne nie potwierdzają działania autostartu, dekodera, Bluetooth ani
przywracania audio na fizycznym radiu. Zgłoszona przez firmware lista zawiera
czujnik światła MTK LIGHT, ale jego reakcja na oświetlenie pozostaje niesprawdzona.

## Artefakt

- Plik: `Tarmac-Junsun-Bluetooth-test2.apk`
- Wersja: `0.5.0-junsun-bt-test2`, versionCode `45`
- Pakiet: `com.altair571.tarmac.hudtest`
- Rozmiar: 27 083 676 bajtów
- SHA-256: `380cd078f86bf62ed6d111ef5c4a21e0aed20e08416b4f23ad3e7ea7d7f80cfd`

APK z lokalnymi zasobami runtime pozostaje poza Git.
