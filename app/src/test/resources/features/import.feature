# language: pl
Funkcja: Import zainstalowanej gry
  Gracz wskazuje katalog z grą już zainstalowaną (np. skopiowaną z Windowsa).

  Scenariusz: Poprawny katalog gry GOG
    Zakładając, że katalog zawiera "goggame-1207.info" z plikiem gry "bin\x64\witcher3.exe"
    Oraz katalog zawiera plik "bin/x64/witcher3.exe"
    Kiedy importuję grę GOG "1207"
    Wtedy import się udaje z plikiem gry "bin/x64/witcher3.exe"
    Oraz weryfikacja nie jest wymagana

  Scenariusz: Katalog innej gry GOG
    Zakładając, że katalog zawiera "goggame-1100.info" z plikiem gry "Cyberpunk.exe"
    Kiedy importuję grę GOG "1207"
    Wtedy import kończy się błędem "inną grę GOG"

  Scenariusz: Katalog bez plików GOG
    Kiedy importuję grę GOG "1207"
    Wtedy import kończy się błędem "brak goggame"

  Scenariusz: Brak pliku gry
    Zakładając, że katalog zawiera "goggame-1207.info" z plikiem gry "bin\x64\witcher3.exe"
    Kiedy importuję grę GOG "1207"
    Wtedy import kończy się błędem "Brak pliku gry"

  Scenariusz: Gra Epic – import z zaleceniem weryfikacji
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Oraz gra została już raz zainstalowana
    Kiedy importuję zainstalowaną grę Epic
    Wtedy import Epic się udaje i wymaga weryfikacji

  Scenariusz: Katalog Epic bez pliku startowego
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Oraz gra została już raz zainstalowana
    Oraz plik "Binaries/Win64/Gra.exe" usunięto z dysku
    Kiedy importuję zainstalowaną grę Epic
    Wtedy import Epic kończy się błędem "Brak pliku gry"
