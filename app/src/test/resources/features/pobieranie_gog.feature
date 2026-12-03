# language: pl
Funkcja: Składanie plików gry GOG z fragmentów
  Pliki z GOG (content-system v2) składają się z fragmentów spakowanych zlib,
  sprawdzanych sumą MD5.

  Scenariusz: Plik złożony z dwóch fragmentów
    Zakładając, że plik "bin\Gra.exe" składa się z fragmentów "MZ-naglowek-" i "reszta-programu"
    Kiedy składam plik w katalogu gry
    Wtedy plik "bin/Gra.exe" zawiera "MZ-naglowek-reszta-programu"
    Oraz zapisano 27 bajtów

  Scenariusz: Wznowienie pomija poprawne fragmenty
    Zakładając, że plik "bin\Gra.exe" składa się z fragmentów "MZ-naglowek-" i "reszta-programu"
    Oraz plik został już raz złożony
    Kiedy składam plik w katalogu gry
    Wtedy zapisano 0 bajtów
    Oraz pominięto 27 bajtów

  Scenariusz: Uszkodzony fragment jest wykrywany
    Zakładając, że plik "dane.pak" składa się z fragmentów "aaa" i "bbb"
    Oraz CDN zwraca uszkodzony drugi fragment
    Kiedy składam plik w katalogu gry
    Wtedy składanie kończy się błędem weryfikacji

  Scenariusz: Ścieżka wychodząca poza katalog gry jest blokowana
    Zakładając, że plik "..\..\system\zly.dll" składa się z fragmentów "x" i "y"
    Kiedy składam plik w katalogu gry
    Wtedy składanie kończy się błędem niebezpiecznej ścieżki

  Scenariusz: Wybór depotów dla języka polskiego
    Zakładając, że build ma depoty:
      | manifest | języki |
      | wspolny  | *      |
      | angielski| en-US  |
      | polski   | pl-PL  |
    Kiedy wybieram depoty dla języka "pl"
    Wtedy wybrane depoty to "wspolny,polski"

  Scenariusz: Brak polskiej wersji – angielski zapasowo
    Zakładając, że build ma depoty:
      | manifest | języki |
      | wspolny  | *      |
      | angielski| en-US  |
      | niemiecki| de-DE  |
    Kiedy wybieram depoty dla języka "pl"
    Wtedy wybrane depoty to "wspolny,angielski"

  Scenariusz: Główny plik .exe z goggame.info
    Kiedy czytam plik goggame.info z zadaniami "Launcher.exe" oraz głównym "bin\x64\Wiedzmin3.exe"
    Wtedy plikiem gry jest "bin/x64/Wiedzmin3.exe"
