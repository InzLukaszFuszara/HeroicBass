# language: pl
Funkcja: Zapisy gier GOG w chmurze
  Jak w gogdl: pliki zapisów wysyłane są pojedynczo (gzip) do chmury GOG,
  a kierunek wynika z czasu zmian względem ostatniej synchronizacji.

  Szablon scenariusza: Lokalizacje zapisów GOG Galaxy w prefiksie
    Zakładając, że prefiks Wine ma użytkownika "xuser"
    Wtedy lokalizacja GOG "<lokalizacja>" gry w "/gry/W3" to "<ścieżka>"

    Przykłady:
      | lokalizacja                                   | ścieżka                                                     |
      | <?INSTALL?>/saves                             | /gry/W3/saves                                               |
      | <?DOCUMENTS?>/The Witcher 3/gamesaves         | PREFIX/drive_c/users/xuser/Documents/The Witcher 3/gamesaves |
      | <?SAVED_GAMES?>/Gra                           | PREFIX/drive_c/users/xuser/Saved Games/Gra                  |
      | <?APPLICATION_DATA_LOCAL?>/Gra                | PREFIX/drive_c/users/xuser/AppData/Local/Gra                |
      | <?APPLICATION_DATA_LOCAL_LOW?>/Firma/Gra      | PREFIX/drive_c/users/xuser/AppData/LocalLow/Firma/Gra       |
      | <?APPLICATION_DATA_ROAMING?>/Gra              | PREFIX/drive_c/users/xuser/AppData/Roaming/Gra              |
      | <?NIEZNANA?>/Gra                              | brak                                                        |

  Scenariusz: Plik wysyłany jako gzip zgodny z Pythonem
    Wtedy gzip danych "save-data" ma nagłówek "1f8b08000000000000ff" i rozpakowuje się do oryginału
    Oraz MD5 tego gzipa to "9a7f0caae0df778b6c29daaf32313128"

  Scenariusz: Pusta chmura – wysyłamy wszystko
    Zakładając, że lokalnie są pliki "a.sav@100,b.sav@100"
    Oraz w chmurze nie ma plików
    Kiedy planuję synchronizację po ostatniej o 50
    Wtedy akcja to "UPLOAD", wysyłane "a.sav,b.sav", pobierane ""

  Scenariusz: Brak plików lokalnie – pobieramy (bez usuniętych)
    Zakładając, że lokalnie nie ma plików
    Oraz w chmurze są pliki "a.sav@100,usuniety.sav@100#usuniety"
    Kiedy planuję synchronizację po ostatniej o 50
    Wtedy akcja to "DOWNLOAD", wysyłane "", pobierane "a.sav"

  Scenariusz: Zmiany tylko lokalnie
    Zakładając, że lokalnie są pliki "a.sav@200,b.sav@40"
    Oraz w chmurze są pliki "a.sav@40,stary.sav@40"
    Kiedy planuję synchronizację po ostatniej o 50
    Wtedy akcja to "UPLOAD", wysyłane "a.sav", pobierane ""
    Oraz w chmurze usuwane są "stary.sav"

  Scenariusz: Zmiany tylko w chmurze
    Zakładając, że lokalnie są pliki "a.sav@40,lokalny.sav@40"
    Oraz w chmurze są pliki "a.sav@300"
    Kiedy planuję synchronizację po ostatniej o 50
    Wtedy akcja to "DOWNLOAD", wysyłane "", pobierane "a.sav"
    Oraz lokalnie usuwane są "lokalny.sav"

  Scenariusz: Zmiany po obu stronach to konflikt
    Zakładając, że lokalnie są pliki "a.sav@200"
    Oraz w chmurze są pliki "a.sav@300"
    Kiedy planuję synchronizację po ostatniej o 50
    Wtedy akcja to "CONFLICT", wysyłane "", pobierane ""

  Scenariusz: Konflikt rozwiązany wymuszonym wysłaniem
    Zakładając, że lokalnie są pliki "a.sav@200"
    Oraz w chmurze są pliki "a.sav@300"
    Kiedy planuję wymuszone wysłanie po ostatniej o 50
    Wtedy akcja to "UPLOAD", wysyłane "a.sav", pobierane ""

  Scenariusz: Nic się nie zmieniło
    Zakładając, że lokalnie są pliki "a.sav@40"
    Oraz w chmurze są pliki "a.sav@40"
    Kiedy planuję synchronizację po ostatniej o 50
    Wtedy akcja to "NONE", wysyłane "", pobierane ""

  Scenariusz: Czas zmiany w nagłówku chmury
    Wtedy czas 1764796530 zapisany jako ISO to "2025-12-03T21:15:30+00:00" i odczytany z powrotem daje 1764796530
