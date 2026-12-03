# language: pl
Funkcja: Tryb konsoli z padem
  Na telewizorze biblioteką steruje się padem: półki z grami, duże okładki,
  przyciski opisane tak jak na wykrytym padzie (Heroic: Console Mode).

  Założenia:
    Zakładając, że półki konsoli to:
      | półka          | gry               |
      | Ostatnio grane | GOG:1,EPIC:a      |
      | Zainstalowane  | GOG:1,EPIC:a,GOG:3,GOG:4,GOG:5,GOG:6,GOG:7 |
      | Biblioteka     | GOG:2             |

  Scenariusz: Poruszanie się krzyżakiem
    Wtedy fokus jest na "GOG:1"
    Kiedy naciskam "RIGHT"
    Wtedy fokus jest na "EPIC:a"
    Kiedy naciskam "DOWN"
    Wtedy fokus jest na "GOG:1"
    Kiedy naciskam "RIGHT"
    Oraz naciskam "RIGHT"
    Oraz naciskam "UP"
    Oraz naciskam "DOWN"
    Wtedy fokus jest na "GOG:3"

  Scenariusz: Krawędzie nie przewijają się w kółko
    Kiedy naciskam "LEFT"
    Oraz naciskam "UP"
    Wtedy fokus jest na "GOG:1"
    Kiedy naciskam "DOWN"
    Oraz naciskam "DOWN"
    Oraz naciskam "DOWN"
    Wtedy fokus jest na "GOG:2"

  Scenariusz: L1 i R1 przewijają o pięć gier
    Kiedy naciskam "DOWN"
    Oraz naciskam "R1"
    Wtedy fokus jest na "GOG:6"
    Kiedy naciskam "R1"
    Wtedy fokus jest na "GOG:7"
    Kiedy naciskam "L1"
    Wtedy fokus jest na "EPIC:a"

  Scenariusz: Przyciski na padzie Xbox
    Kiedy naciskam "SOUTH" na padzie "XBOX"
    Wtedy akcja to uruchomienie "GOG:1"
    Kiedy naciskam "NORTH" na padzie "XBOX"
    Wtedy akcja to przełączenie ulubionej "GOG:1"
    Kiedy naciskam "EAST" na padzie "XBOX"
    Wtedy akcja to wyjście z trybu konsoli

  Scenariusz: Na padzie Nintendo potwierdzenie jest po prawej
    Kiedy naciskam "EAST" na padzie "NINTENDO"
    Wtedy akcja to uruchomienie "GOG:1"
    Kiedy naciskam "SOUTH" na padzie "NINTENDO"
    Wtedy akcja to wyjście z trybu konsoli

  Scenariusz: Ustawienie wymusza dolny przycisk także na Nintendo
    Zakładając, że zamiana przycisków jest wyłączona
    Kiedy naciskam "SOUTH" na padzie "NINTENDO"
    Wtedy akcja to uruchomienie "GOG:1"

  Scenariusz: Szczegóły gry i powrót
    Kiedy naciskam "START" na padzie "XBOX"
    Wtedy otwarte są szczegóły "GOG:1"
    Kiedy naciskam "EAST" na padzie "XBOX"
    Wtedy akcja to powrót
    Oraz szczegóły są zamknięte

  Scenariusz: Po zmianie biblioteki fokus zostaje na tej samej grze
    Kiedy naciskam "DOWN"
    Oraz naciskam "RIGHT"
    Oraz naciskam "RIGHT"
    Oraz półki zmieniają się na:
      | półka          | gry                 |
      | Zainstalowane  | GOG:9,GOG:1,EPIC:a,GOG:3 |
    Wtedy fokus jest na "GOG:3"

  Szablon scenariusza: Wykrywanie pada
    Wtedy pad producenta <producent> o produkcie <produkt> i nazwie "<nazwa>" to "<układ>" z przyciskiem "<akcja>"

    Przykłady:
      | producent | produkt | nazwa                     | układ      | akcja |
      | 1118      | 2834    | Xbox Wireless Controller  | XBOX       | A     |
      | 1356      | 2508    | Wireless Controller       | PS4        | ✕     |
      | 1356      | 3302    | DualSense                 | PS5        | ✕     |
      | 1406      | 8201    | Pro Controller            | NINTENDO   | A     |
      | 10462     | 4607    | Steam Deck                | STEAM_DECK | A     |
      | 0         | 0       | Generic USB Joystick      | XBOX       | A     |

  Scenariusz: Gałka analogowa z martwą strefą i powtarzaniem
    Wtedy gałka (0.2, 0.1) w chwili 0 nie daje kierunku
    Oraz gałka (0.9, 0.1) w chwili 0 daje "RIGHT"
    Oraz gałka (0.9, 0.1) w chwili 300 nie daje kierunku
    Oraz gałka (0.9, 0.1) w chwili 400 daje "RIGHT"
    Oraz gałka (0.9, 0.1) w chwili 450 nie daje kierunku
    Oraz gałka (0.9, 0.1) w chwili 520 daje "RIGHT"
    Oraz gałka (0.0, -0.8) w chwili 530 daje "UP"

  Scenariusz: Skrót Select + Start
    Wtedy wciśnięcie "SELECT" nie uruchamia skrótu
    Oraz wciśnięcie "START" uruchamia skrót
    Oraz ponowne wciśnięcie "START" nie uruchamia skrótu
    Oraz po puszczeniu "START" i wciśnięciu go znów skrót działa
