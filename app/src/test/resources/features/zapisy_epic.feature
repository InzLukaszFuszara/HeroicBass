# language: pl
Funkcja: Zapisy gier Epic w chmurze
  Jak w Legendary: katalog zapisów pakowany jest w manifest i chunki (format Epic),
  nazwa manifestu to czas UTC, a kierunek synchronizacji wynika z porównania czasów.

  Szablon scenariusza: Rolling hash Epic (CRC-64-ECMA)
    Wtedy rolling hash danych "<dane>" to "<hash>"

    Przykłady:
      | dane               | hash             |
      | abc                | BC9D3899098133A7 |
      | zapis gry Łukasza  | 7B99C00924C5CDDA |
      | wzór 100000 bajtów | 7B9FEC7A8958E76E |

  Scenariusz: Pakowanie i odtwarzanie zapisu
    Zakładając, że katalog zapisów zawiera pliki:
      | plik                   | rozmiar |
      | profil.sav             | 1200    |
      | Sloty/slot1.sav        | 1500000 |
      | Sloty/Żółw.sav         | 30      |
      | Logi/debug.log         | 50      |
    Kiedy pakuję zapis gry "Fiddlehead" konta "acc42" o czasie "2026-12-03T21:15:30Z"
    Wtedy w paczce jest manifest "manifests/2026.12.03-21.15.30.manifest" i 2 chunki "ChunksV4"
    Kiedy odtwarzam paczkę w nowym katalogu
    Wtedy odtworzone pliki są identyczne z oryginałem

  Scenariusz: Filtry CloudIncludeList i CloudExcludeList
    Zakładając, że katalog zapisów zawiera pliki:
      | plik                   | rozmiar |
      | profil.sav             | 10      |
      | Sloty/slot1.sav        | 10      |
      | Logi/debug.log         | 10      |
    Wtedy z wykluczeniem "Logi/" spakowane są "profil.sav,Sloty/slot1.sav"
    Oraz z włączeniem "*.sav" i wykluczeniem "slot1.sav" spakowane są "profil.sav"

  Scenariusz: Odtwarzanie usuwa stare pliki pasujące do filtrów
    Zakładając, że katalog zapisów zawiera pliki:
      | plik       | rozmiar |
      | profil.sav | 10      |
    Kiedy pakuję zapis gry "Fiddlehead" konta "acc42" o czasie "2026-12-03T21:15:30Z"
    Oraz w katalogu docelowym są pliki "stary.sav,ustawienia.ini"
    Oraz odtwarzam paczkę w katalogu docelowym z wykluczeniem "ustawienia.ini"
    Wtedy w katalogu docelowym są "profil.sav,ustawienia.ini"

  Szablon scenariusza: Który zapis jest nowszy
    Wtedy dla zapisu lokalnego z "<lokalny>" i manifestu "<manifest>" stan to "<stan>"

    Przykłady:
      | lokalny              | manifest                                  | stan         |
      |                      |                                           | NO_SAVE      |
      | 2026-12-03T21:00:00Z |                                           | LOCAL_NEWER  |
      |                      | x/y/z/manifests/2026.12.03-21.00.00.manifest | REMOTE_NEWER |
      | 2026-12-03T21:00:30Z | x/y/z/manifests/2026.12.03-21.00.00.manifest | SAME_AGE     |
      | 2026-12-03T21:05:00Z | x/y/z/manifests/2026.12.03-21.00.00.manifest | LOCAL_NEWER  |
      | 2026-12-03T20:00:00Z | x/y/z/manifests/2026.12.03-21.00.00.manifest | REMOTE_NEWER |

  Scenariusz: Najnowszy manifest w chmurze
    Wtedy z plików "a/b/c/manifests/2026.01.02-10.00.00.manifest,a/b/c/ChunksV4/01/x.chunk,a/b/c/manifests/2026.11.30-09.00.00.manifest" najnowszy to "a/b/c/manifests/2026.11.30-09.00.00.manifest"

  Szablon scenariusza: Ścieżka zapisów Epic w prefiksie Wine
    Zakładając, że prefiks Wine ma użytkownika "xuser"
    Wtedy folder "<szablon>" gry w "/gry/F" konta "acc42" to "<ścieżka>"

    Przykłady:
      | szablon                                   | ścieżka                                                      |
      | {AppData}/Firma/Gra/Saved                 | PREFIX/drive_c/users/xuser/AppData/Local/Firma/Gra/Saved     |
      | {AppData}/../LocalLow/Firma/Gra           | PREFIX/drive_c/users/xuser/AppData/LocalLow/Firma/Gra        |
      | {UserDir}/My Games/Gra/{EpicId}           | PREFIX/drive_c/users/xuser/Documents/My Games/Gra/acc42      |
      | {UserSavedGames}/Gra                      | PREFIX/drive_c/users/xuser/Saved Games/Gra                   |
      | {InstallDir}\Saved\SaveGames              | /gry/F/Saved/SaveGames                                       |
      | {Nieznana}/Gra                            | brak                                                         |

  Scenariusz: Bez prefiksu nie da się ustalić ścieżki w AppData
    Wtedy bez prefiksu folder "{AppData}/Gra" gry w "/gry/F" konta "acc42" to "brak"
    Oraz bez prefiksu folder "{InstallDir}/Saved" gry w "/gry/F" konta "acc42" to "/gry/F/Saved"
