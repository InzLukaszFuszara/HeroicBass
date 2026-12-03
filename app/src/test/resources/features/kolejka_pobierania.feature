# language: pl
Funkcja: Kolejka pobierania
  Pobiera się tylko jedna gra naraz, a reszta czeka w kolejce.

  Scenariusz: Pierwsza gra startuje od razu, kolejne czekają
    Kiedy dodaję do kolejki "Wiedźmin 3" o rozmiarze 1000 bajtów
    Oraz dodaję do kolejki "Cyberpunk 2077" o rozmiarze 2000 bajtów
    Wtedy aktywne jest pobieranie "Wiedźmin 3"
    Oraz "Cyberpunk 2077" ma stan "QUEUED"

  Scenariusz: Po ukończeniu startuje następna gra
    Zakładając, że w kolejce są "Wiedźmin 3" i "Cyberpunk 2077"
    Kiedy pobrano 500 bajtów gry "Wiedźmin 3"
    Wtedy postęp gry "Wiedźmin 3" wynosi 50%
    Kiedy pobieranie "Wiedźmin 3" się kończy
    Wtedy "Wiedźmin 3" ma stan "DONE"
    Oraz aktywne jest pobieranie "Cyberpunk 2077"

  Scenariusz: Wstrzymanie przepuszcza następną grę, wznowienie wraca na koniec
    Zakładając, że w kolejce są "Wiedźmin 3" i "Cyberpunk 2077"
    Kiedy wstrzymuję "Wiedźmin 3"
    Wtedy aktywne jest pobieranie "Cyberpunk 2077"
    Kiedy wznawiam "Wiedźmin 3"
    Wtedy "Wiedźmin 3" ma stan "QUEUED"

  Scenariusz: Tej samej gry nie da się dodać dwa razy
    Zakładając, że w kolejce są "Wiedźmin 3" i "Cyberpunk 2077"
    Kiedy dodaję do kolejki "Wiedźmin 3" o rozmiarze 1000 bajtów
    Wtedy kolejka ma 2 pozycje
    Oraz ostatnie dodanie zostało odrzucone

  Scenariusz: Błąd pobierania nie blokuje kolejki
    Zakładając, że w kolejce są "Wiedźmin 3" i "Cyberpunk 2077"
    Kiedy pobieranie "Wiedźmin 3" kończy się błędem "HTTP 503"
    Wtedy "Wiedźmin 3" ma stan "FAILED"
    Oraz aktywne jest pobieranie "Cyberpunk 2077"
