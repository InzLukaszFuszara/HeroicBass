# language: pl
Funkcja: Wspólna biblioteka gier
  Jako gracz na Bass OS
  chcę widzieć gry z Epic, GOG i Amazon w jednym miejscu,
  żeby nie przełączać się między launcherami.

  Założenia:
    Zakładając, że sklepy zwracają gry:
      | sklep      | id    | tytuł           |
      | Epic Games | fn1   | Żółwie Ninja    |
      | GOG        | 1207  | Wiedźmin 3      |
      | GOG        | 1100  | Cyberpunk 2077  |
      | Epic Games | ac    | Alan Wake       |
      | GOG        | 1207  | Wiedźmin 3      |

  Scenariusz: Gry są połączone bez duplikatów i posortowane po polsku
    Kiedy scalam biblioteki
    Wtedy biblioteka zawiera gry w kolejności:
      | Alan Wake      |
      | Cyberpunk 2077 |
      | Wiedźmin 3     |
      | Żółwie Ninja   |

  Scenariusz: Filtrowanie po sklepie
    Kiedy scalam biblioteki
    Oraz filtruję po sklepie "GOG"
    Wtedy widzę 2 gry

  Scenariusz: Wyszukiwanie ignoruje polskie znaki i wielkość liter
    Kiedy scalam biblioteki
    Oraz szukam "zolwie"
    Wtedy widzę tylko grę "Żółwie Ninja"

  Scenariusz: Zainstalowana gra jest oznaczona i da się ją odfiltrować
    Zakładając, że gra "GOG:1207" jest zainstalowana w "/gry/Witcher 3"
    Kiedy scalam biblioteki
    Oraz pokazuję tylko zainstalowane
    Wtedy widzę tylko grę "Wiedźmin 3"
    Oraz gra "Wiedźmin 3" ma katalog "/gry/Witcher 3"
