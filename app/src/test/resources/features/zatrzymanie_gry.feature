# language: pl
Funkcja: Zatrzymanie gry
  „Zatrzymaj grę” najpierw wysyła wineserver -k do prefiksu gry,
  a dopiero gdy to nie pomoże – kończy proces sygnałem.

  Założenia:
    Zakładając działającą grę Windows "epic:Fortnite" w prefiksie "/pfx/epic_Fortnite" z Wine "/runners/ge/files/bin/wine"

  Scenariusz: Gra kończy się po wineserver -k
    Zakładając gra kończy się po "wineserver"
    Kiedy zatrzymuję grę "epic:Fortnite"
    Wtedy wynik zatrzymania to "WINESERVER"
    Oraz uruchomiono "/runners/ge/files/bin/wineserver -k" z WINEPREFIX "/pfx/epic_Fortnite"
    Oraz lista działających gier jest pusta

  Scenariusz: Zawieszona gra dostaje SIGTERM
    Zakładając gra kończy się po "sigterm"
    Kiedy zatrzymuję grę "epic:Fortnite"
    Wtedy wynik zatrzymania to "TERMINATED"

  Scenariusz: Gra ignorująca wszystko jest zabijana
    Zakładając gra kończy się po "nigdy"
    Kiedy zatrzymuję grę "epic:Fortnite"
    Wtedy wynik zatrzymania to "KILLED"
    Oraz lista działających gier jest pusta

  Scenariusz: Gra, która już się zamknęła
    Kiedy zatrzymuję grę "gog:123"
    Wtedy wynik zatrzymania to "NOT_RUNNING"

  Scenariusz: Gra linuksowa nie używa wineserver
    Zakładając działającą grę linuksową "gog:linux"
    Oraz gra kończy się po "sigterm"
    Kiedy zatrzymuję grę "gog:linux"
    Wtedy wynik zatrzymania to "TERMINATED"
    Oraz nie uruchomiono wineserver
