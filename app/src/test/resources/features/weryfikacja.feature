# language: pl
Funkcja: Weryfikacja i naprawa plików
  "Weryfikuj pliki" sprawdza sumy kontrolne na dysku, a "Napraw" pobiera
  tylko brakujące lub uszkodzone pliki.

  Scenariusz: Poprawna instalacja Epic
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Oraz gra została już raz zainstalowana
    Kiedy weryfikuję pliki gry
    Wtedy wszystkie 4 pliki są poprawne

  Scenariusz: Brakujący i uszkodzony plik
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Oraz gra została już raz zainstalowana
    Oraz plik "readme.txt" na dysku jest uszkodzony
    Oraz plik "Content/Paks/en.pak" usunięto z dysku
    Kiedy weryfikuję pliki gry
    Wtedy brakuje "Content/Paks/en.pak", a uszkodzony jest "readme.txt"
    Kiedy instaluję grę z CDN
    Oraz weryfikuję pliki gry
    Wtedy wszystkie 4 pliki są poprawne

  Scenariusz: Pliki GOG sprawdzane sumami fragmentów
    Zakładając, że plik "bin\Gra.exe" składa się z fragmentów "MZ-naglowek-" i "reszta-programu"
    Oraz plik został już raz złożony
    Kiedy weryfikuję pliki GOG
    Wtedy pliki GOG są poprawne
    Kiedy plik "bin/Gra.exe" zostaje nadpisany innym tekstem tej samej długości
    Oraz weryfikuję pliki GOG
    Wtedy uszkodzony plik GOG to "bin/Gra.exe"
