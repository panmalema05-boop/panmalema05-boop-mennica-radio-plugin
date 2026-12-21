# Radio Mennica — instrukcja użytkownika

## Pierwsze uruchomienie

1. Włącz plugin w RuneLite. W ustawieniach Radio settings wpisz https://miednica.site w polu MENNICA website URL.
2. Włącz radio na stronie i zaloguj postać w grze.
3. Zaznacz Connect to Mennica website i potwierdź połączenie w przeglądarce. Po sparowaniu pole nicku radia ma być wypełnione nickiem z gry.
4. Odznaczenie tego samego pola rozparowuje radio. Przy braku sieci serwer potwierdzi odłączenie po ponowieniu żądania. Po aktualizacji ze starego parowania trzeba sparować ponownie.

## Radio i SKIP

Overlay pokazuje tytuł, postęp i głosy. Możesz dostosować czcionkę, wielkość i kolor. SKIP jest głosem w systemie radia, nie akcją w grze. Wymaga sparowanej aktywnej sesji w przeglądarce. Powiadomienia o słuchaczach, utworach i Discordzie można konfigurować w ustawieniach; są wyświetlane lokalnie.

## Dropy, pety, Collection Log

W sekcji Drop share settings włącz Wysylaj osiagniecia klanu. Upewnij się, że Nazwa klanu jest zgodna z faktyczną nazwą w grze (domyślnie Polska). Plugin przesyła obsługiwane komunikaty systemowe o osiągnięciach wszystkich członków tego klanu, nie zwykłe rozmowy. Wymagane jest parowanie radia. Dane mogą pojawić się na stronie i Discordzie.

Przycisk wyslij drop to osobna opcja. Po własnym kwalifikującym się osiągnięciu możesz kliknąć Share, by wysłać zrzut ekranu. Sprawdź, co widać na ekranie, bo obraz może zawierać czat. Czas przycisku ustawiasz w sekundach.

## Party Finder

Włącz Party Finder i otwórz panel boczny. Wpisz aktywność i liczbę miejsc, rozpocznij nabór. Panel pokazuje drużyny, skład i świat lidera, jeśli wolno go udostępnić. Zielony znak ✓ na lokalnym CC pozwala dołączyć, czerwony X wycisza rekrutację i usuwa jej lokalne powiadomienia. Nadal możesz dołączyć z panelu. Możesz należeć tylko do jednej drużyny. Wyłączenie powiadomień nie wyłącza panelu. Nie ma automatycznego world hopu.

## Filtrowanie Clan Chat

PPM na nicku w obsługiwanym CC lub na liście klanowiczów → Filtruj. Kolejne nicki można dodawać z listy. Usuń z filtra usuwa pojedynczą pozycję; przycisk Wyłącz filtrowanie czyści wybór. Własne i systemowe wiadomości mają osobne ustawienia. Zapamiętanie filtra po logoucie jest opcjonalne. Filtr działa lokalnie i nie usuwa historii.

## Tablica ogłoszeń

Włącz tablicę w ustawieniach. Otwórz Clan → Settings → Events → PPM → Tablica ogloszen klanu. Zwykłe kliknięcie Events nadal wykonuje oryginalną akcję gry. Tablica może otwierać się automatycznie po zalogowaniu; opcja raz dziennie ogranicza to zachowanie. Można przewijać, przesuwać i przełączać wydarzenia, otwierać zweryfikowane odnośniki Discorda, sprawdzać skarbiec oraz zamknąć okno.

## Prywatność i pomoc

Funkcje sieciowe łączą się z miednica.site, serwerem niezależnym od RuneLite. Szczegóły danych: ../PRIVACY.md. Odznaczenie funkcji zatrzymuje jej dalsze użycie zgodnie z jej logiką, lecz nie usuwa wcześniej opublikowanych dropów i obrazów. Nie publikuj tokenów parowania ani danych logowania w zgłoszeniach. Dokumentacja deweloperska: ARCHITECTURE.md, CONFIGURATION.md i NETWORK.md.


## Paired clan roster synchronization
Pairing enables one complete Polska clan roster snapshot after pairing and once per game login (names and rank titles only). No separate toggle, presence data, periodic server polling or retries. The website accepts writes from every active pairing token; unpairing revokes access. Existing paired users should re-pair to acknowledge the expanded disclosure before release. See docs/CLAN-ROSTER-SYNC.md.
