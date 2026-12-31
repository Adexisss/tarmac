# Próba poprawki muzyki Bluetooth na Junsunie

Wersja testowa: `0.5.0-junsun-bt-test1`, pakiet `com.altair571.tarmac.hudtest`.

## Co potwierdzono na radiu

Według testów właściciela CarPlay działa przez Wi-Fi i zachowuje dobrą jakość obrazu. Spotify przechodzi w pauzę po około sekundzie, gdy iPhone jest połączony z Bluetooth radia „Kia Sorento”. Rozłączenie tego połączenia pomaga, a ponowne połączenie odtwarza problem. Wyłączenie audio focus i zatrzymanie ZLinka nie usunęło problemu.

To potwierdza zależność od połączenia Bluetooth. Nie potwierdza jeszcze, który komponent firmware Junsuna wysyła pauzę. Wariant MCU, rzeczywiste API Androida i moduł Bluetooth wymagają odczytu z urządzenia.

## Co zmienia wersja testowa

- Nowa opcja jest domyślnie wyłączona i obowiązuje od następnego połączenia CarPlay. Przełączenie ustawienia nie przerywa bieżącej sesji.
- Przy aktywnym CarPlay wybiera iPhone’a użytego do bezprzewodowego połączenia. Nie wybiera dowolnego sparowanego urządzenia ani telefonu po nazwie. Przy USB używa wyłącznie telefonu wskazanego wcześniej w ustawieniach; bez jego adresu pomija operację.
- Próbuje obsłużyć wyłącznie samochodowy profil muzyczny A2DP Sink (profil 11). Nie wyłącza adaptera Bluetooth, nie usuwa parowania i nie steruje profilem rozmów HFP. Zachowanie rozmów i przycisków kierownicy na konkretnym radiu trzeba sprawdzić.
- Jeżeli system udostępnia obsługiwany priorytet połączenia, zapisuje go przed zmianą i tymczasowo blokuje ponowne łączenie muzyki. Odcina istniejące połączenie muzyczne i reaguje na jego powrót. Ogranicza liczbę odłączeń do pięciu na minutę.
- Około 20 sekund po zakończeniu CarPlay próbuje przywrócić zapisany priorytet i ponownie zestawić tylko połączenie, które sama odłączyła. Nowa sesja anuluje oczekujące przywracanie. Przy świadomym zamykaniu aplikacji próbuje przywrócić stan od razu; po zabiciu procesu ponawia odzyskanie przy otwarciu aplikacji.
- Brak profilu, brak metody lub odmowa firmware trafiają do diagnostyki. Ustawienie nie wymaga roota ani ADB, ale zwykła aplikacja nie na każdym radiu otrzyma dostęp do tego profilu. Automatyczne przywrócenie może być niedostępne — wtedy pozostają ustawienia Bluetooth radia.

Nie zmienia rozdzielczości, skalowania, kodeka, liczby klatek ani innych ustawień obrazu. Nie wysyła cyklicznie PLAY.

## Jak sprawdzić

1. Zainstaluj lokalny APK testowy jako aktualizację działającej aplikacji. Pakiet i klucz podpisu mają pozostać takie same; nie usuwaj działającej instalacji, jeżeli aktualizacja zgłasza niezgodność podpisu.
2. W aplikacji otwórz **Ustawienia → Zaawansowane → Wideo i dźwięk**. Włącz **Rozłącz muzykę Bluetooth radia podczas CarPlay (eksperymentalne)**.
3. Pozostaw wyłączone **Dźwięk CarPlay przez Bluetooth samochodu** oraz **Wstrzymuj Bluetooth samochodu podczas CarPlay**. Ten drugi mechanizm wyłącza cały adapter i ma pierwszeństwo, jeśli oba są zaznaczone. Nie zmieniaj pozostałych ustawień obrazu ani audio podczas porównania.
4. Rozłącz i połącz CarPlay. Zostaw Bluetooth oraz Wi-Fi iPhone’a włączone. Sprawdź Spotify przez kilka minut, a następnie ponowne połączenie Bluetooth radia.
5. Na postoju sprawdź rozmowę, Siri i przyciski kierownicy. Zakończ CarPlay, odczekaj około 20 sekund i sprawdź powrót zwykłej muzyki Bluetooth. Sprawdź także ponowne uruchomienie CarPlay.
6. Jeżeli nie pomaga, wyeksportuj raport z **Diagnostyki**. Szukamy w nim `Bluetooth music guard`, informacji o odmowie lub braku profilu. Raport nie zawiera adresu z dziennika przywracania. Sam dziennik jest prywatną preferencją aplikacji.

Wycofanie: wyłącz nową opcję, zakończ CarPlay i odczekaj na przywrócenie. Gdy firmware nie pozwala na przywrócenie, połącz ponownie telefon w ustawieniach Bluetooth radia. Zachowaj poprzedni działający APK jako kopię.

## Pochodzenie

Zaadaptowano `CarMusicLinkDrop.kt`, `HiddenApiExemptions.kt` i ich testy z [DiPlay, commit 1586afea15f2bf2ee49c5e53e5bcf3747ce707a7](https://github.com/shihabal3amri/DiPlay/tree/1586afea15f2bf2ee49c5e53e5bcf3747ce707a7), na zasadach GPL-3.0 tej rodziny projektów. Zachowano autorstwo; integracja z kontrolerem, polskie ustawienia i raport diagnostyczny są dostosowane do tego forka. Wspólny pomocnik dostępu do metod platformy zachowuje również istniejące uprawnienia procesu używane do uruchamiania hotspotu na Androidzie 9–10.

Podobny objaw i log `sendAvrcpPause` opisano na Geely/ECARX z Androidem 9 w [zgłoszeniu #1343](https://github.com/shihabal3amri/DiPlay/issues/1343). Pierwsza poprawka została scalona jako [PR #1370](https://github.com/shihabal3amri/DiPlay/pull/1370). Późniejszy [PR #1399](https://github.com/shihabal3amri/DiPlay/pull/1399) opisuje utrzymywanie profilu wyłączonego i przywracanie jego priorytetu; ten PR zamknięto bez scalenia. Import w tym forku pochodzi z podanego wyżej aktualnego commita, a nie z założenia, że PR #1399 został scalony.

Lokalny APK do radia zawiera wcześniej dostarczone lokalne zasoby uwierzytelnienia i pozostaje poza Git. Repozytorium i publiczne artefakty CI zawierają źródła oraz wariant bez tych zasobów.
