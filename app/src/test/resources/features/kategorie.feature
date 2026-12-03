# language: pl
Funkcja: Ulubione, ukryte gry i kategorie
  Jak w Heroicu: gracz porządkuje bibliotekę – ulubione, ukryte i własne kategorie.

  Założenia:
    Zakładając, że w bibliotece są gry:
      | klucz    | tytuł          | zainstalowana |
      | GOG:1    | Wiedźmin 3     | tak           |
      | GOG:2    | Cyberpunk 2077 | nie           |
      | EPIC:a   | Alan Wake      | tak           |
      | EPIC:z   | Żółwie Ninja   | nie           |

  Scenariusz: Ulubione są na początku i mają własną półkę
    Kiedy oznaczam "EPIC:z" jako ulubioną
    Wtedy biblioteka posortowana "TITLE" to "Żółwie Ninja,Alan Wake,Cyberpunk 2077,Wiedźmin 3"
    Oraz półka "Ulubione" zawiera "Żółwie Ninja"
    Kiedy oznaczam "EPIC:z" jako ulubioną
    Wtedy półka "Ulubione" zawiera ""

  Scenariusz: Ukryte gry znikają, ale można je pokazać
    Kiedy ukrywam "GOG:2"
    Wtedy widoczne gry to "Alan Wake,Wiedźmin 3,Żółwie Ninja"
    Oraz po włączeniu ukrytych widoczne są 4 gry

  Scenariusz: Własne kategorie
    Kiedy dodaję kategorię "  RPG  "
    Oraz dodaję kategorię "Horror"
    Oraz dodaję "GOG:1" do kategorii "RPG"
    Oraz dodaję "GOG:2" do kategorii "RPG"
    Oraz dodaję "EPIC:a" do kategorii "Horror"
    Wtedy półka "RPG" zawiera "Cyberpunk 2077,Wiedźmin 3"
    Oraz półka "Bez kategorii" zawiera "Żółwie Ninja"
    Oraz gra "GOG:1" należy do kategorii "RPG"

  Scenariusz: Zmiana nazwy zachowuje gry i kolejność kategorii
    Kiedy dodaję kategorię "RPG"
    Oraz dodaję kategorię "Horror"
    Oraz dodaję "GOG:1" do kategorii "RPG"
    Oraz zmieniam nazwę kategorii "RPG" na "Gry fabularne"
    Wtedy kategorie to "Gry fabularne,Horror"
    Oraz półka "Gry fabularne" zawiera "Wiedźmin 3"

  Szablon scenariusza: Błędne nazwy kategorii
    Kiedy dodaję kategorię "RPG"
    Oraz próbuję dodać kategorię "<nazwa>"
    Wtedy pojawia się błąd kategorii "<błąd>"

    Przykłady:
      | nazwa                                              | błąd                 |
      | rpg                                                | już istnieje         |
      |                                                    | nie może być pusta   |
      | Bardzo długa nazwa kategorii przekraczająca limit  | najwyżej 40 znaków   |

  Scenariusz: Usunięcie kategorii nie usuwa gier
    Kiedy dodaję kategorię "RPG"
    Oraz dodaję "GOG:1" do kategorii "RPG"
    Oraz usuwam kategorię "RPG"
    Wtedy kategorie to ""
    Oraz widoczne gry to "Alan Wake,Cyberpunk 2077,Wiedźmin 3,Żółwie Ninja"

  Scenariusz: Gry usunięte z biblioteki znikają z ustawień
    Kiedy oznaczam "GOG:2" jako ulubioną
    Oraz dodaję kategorię "RPG"
    Oraz dodaję "GOG:2" do kategorii "RPG"
    Oraz porządkuję ustawienia dla gier "GOG:1,EPIC:a"
    Wtedy półka "Ulubione" zawiera ""
    Oraz półka "RPG" zawiera ""
