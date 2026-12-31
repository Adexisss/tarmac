# Diagnostyka obrazu Junsuna — 31.12.2026

Zgłoszenie: po pewnym czasie obraz tylko w CarPlay staje się zbyt jasny i intensywny.
Docelowy tryb użytkownika to 60 fps. Przyczyna zmiany kolorów nie jest jeszcze potwierdzona.

## Zmiana

Raport TXT zawiera efektywne, ograniczone do dozwolonego zakresu ustawienia jasności,
kontrastu, nasycenia i temperatury oraz zapisany tryb dzień/noc CarPlay.
Ustawienia zapisane nie dowodzą, że filtr jest nakładany na aktywne wyjście SurfaceView;
raport oznacza, że korekcja dotyczy tylko TextureView.

Dziennik sesji zawiera początkowe ustawienia i wpisy `PICTURE_DIAGNOSTIC` przy zmianach
filtra głównego TextureView, w tym przy porównaniu z oryginałem. Identyczne stany
nie tworzą kolejnych wpisów. Zamknięcie powiązania widoku kończy obserwowanie zmian.
Eksport obejmuje tylko cztery parametry obrazu, bez pozostałych prywatnych preferencji.

Nie zmieniono parametrów kolorów dekodera ani zapisanej liczby klatek.
To rozszerzenie diagnostyki, nie potwierdzona naprawa zgłoszonego objawu.
Dotychczasowy `dist/Tarmac-Junsun-Bluetooth-test1.apk` pozostaje bez zmian.

## Próba na radiu

1. Ustawić 60 fps i ponownie połączyć CarPlay.
2. Zanotować tryb dzień/noc i ustawienia obrazu przed próbą.
3. Gdy problem wystąpi, zanotować godzinę i zapisać raport przed rozłączeniem.
4. Porównać wpisy filtra, `THEME_DIAGNOSTIC` i parametry kolorów dekodera.

Testy lokalne sprawdzają wartości diagnostyczne, podgląd oryginału, eliminowanie
powtórzeń i zakończenie obserwowania. Nie zastępują próby fizycznego dekodera radia.

## Walidacja lokalna

Pełne polecenie z AGENTS wykonano offline; log: `development-picture-ci.log`.
Wynik: BUILD FAILED, shared 1904 przypadki (3 błędy tworzenia symlinków Windows,
2 pominięcia), common 1976 przypadków (2 błędy animacji okładek dodatkowego ekranu).
Nowe testy CarPlayPictureTest: 7/7. Kompilacja mobile/home/maphost przeszła.

Osobny przebieg obejmujący CarPlayPictureTest, LivePictureTest, ClusterMusicTest
i ClusterSpeedometerSettingsTest oraz testy androidauto/home, lint mobile i build
home/maphost zakończył się BUILD SUCCESSFUL (`development-picture-focused.log`).
Oba testy animacji przeszły w tym przebiegu; niestabilność pełnego zestawu pozostaje
do wyjaśnienia. Pełne CI nie jest zielone. Nie pomijano testów w pełnym przebiegu.
