# language: pl
Funkcja: Pobieranie gier z Epic Games
  Gry Epic opisuje binarny manifest (format Legendary), a pliki składają się
  z fragmentów (chunków) po 1 MiB pobieranych z CDN.

  Szablon scenariusza: Odczyt manifestu w wersji <wersja>
    Zakładając, że Epic udostępnia grę z manifestem w wersji <wersja>
    Kiedy odczytuję manifest
    Wtedy aplikacja w manifeście to "Fiddlehead" w wersji "1.2.3-CL-555"
    Oraz plik startowy to "Binaries/Win64/Gra.exe"
    Oraz parametry z manifestu to "-nosplash \"-foo=bar baz\""
    Oraz instalator wymagań to "Engine/Extras/Redist/en-us/UE4PrereqSetup_x64.exe" z parametrami "/quiet /norestart"
    Oraz manifest zawiera 4 pliki, w tym "Content/Paks/Żółw-pl.pak"
    Oraz plik "Binaries/Win64/Gra.exe" jest oznaczony jako wykonywalny

    Przykłady:
      | wersja |
      | 18     |
      | 21     |
      | 22     |
      | 24     |

  Szablon scenariusza: Instalacja gry z chunków (manifest w wersji <wersja>)
    Zakładając, że Epic udostępnia grę z manifestem w wersji <wersja>
    Kiedy instaluję grę z CDN
    Wtedy wszystkie pliki gry mają poprawną zawartość
    Oraz każdy chunk pobrano tylko raz

    Przykłady:
      | wersja |
      | 18     |
      | 21     |
      | 22     |
      | 24     |

  Scenariusz: Wznowienie instalacji pomija gotowe pliki
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Oraz gra została już raz zainstalowana
    Kiedy instaluję grę z CDN
    Wtedy pominięto 4 pliki i nie pobrano żadnego chunka

  Scenariusz: Uszkodzony plik na dysku zostaje pobrany ponownie
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Oraz gra została już raz zainstalowana
    Oraz plik "readme.txt" na dysku jest uszkodzony
    Kiedy instaluję grę z CDN
    Wtedy wszystkie pliki gry mają poprawną zawartość
    Oraz zapisano ponownie 1 plik

  Scenariusz: Uszkodzony chunk z CDN jest wykrywany
    Zakładając, że Epic udostępnia grę z manifestem w wersji 18
    Oraz CDN zwraca uszkodzone dane pierwszego chunka
    Kiedy instaluję grę z CDN
    Wtedy instalacja kończy się błędem "Zła suma"

  Scenariusz: Zaszyfrowany manifest bez klucza
    Zakładając, że Epic udostępnia grę z manifestem w wersji 24
    Oraz API nie zwróciło kluczy
    Kiedy odczytuję manifest
    Wtedy odczyt kończy się błędem "Brak klucza"

  Scenariusz: Selektywne pobieranie po tagach instalacji
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Kiedy wybieram pliki z tagiem "pl"
    Wtedy wybrane pliki to "Binaries/Win64/Gra.exe,Content/Paks/Żółw-pl.pak,readme.txt"

  Scenariusz: Ścieżki chunków na CDN
    Wtedy chunk o GUID 1-2-3-4, hashu ABCDEF i grupie 7 ma w wersji 18 ścieżkę "ChunksV4/07/0000000000ABCDEF_00000001000000020000000300000004.chunk"
    Oraz chunk o GUID 1-2-3-4, hashu ABCDEF i grupie 7 ma w wersji 22 ścieżkę "ChunksV5/plain/07/782rAAAAAAA_AQAAAAIAAAADAAAABAAAAA.chunk"
    Oraz zaszyfrowany chunk o GUID 1-2-3-4, hashu ABCDEF i grupie 7 ma w wersji 22 ścieżkę "ChunksV5/3cy7qgQDAgEIBwYFDAsKCQ/07/782rAAAAAAA_AQAAAAIAAAADAAAABAAAAA.chunk"
    Oraz GUID 1-2-3-4 należy do grupy 91
