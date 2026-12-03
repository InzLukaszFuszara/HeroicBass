# language: pl
Funkcja: Ostatnio grane i czas gry
  Aplikacja zapamiętuje, w co i jak długo grano – jak recent_games w Heroicu.

  Założenia:
    Zakładając, że w bibliotece są gry:
      | klucz    | tytuł          | zainstalowana |
      | GOG:1    | Wiedźmin 3     | tak           |
      | GOG:2    | Cyberpunk 2077 | tak           |
      | EPIC:a   | Alan Wake      | tak           |

  Scenariusz: Ostatnio grane od najnowszej, bez powtórzeń
    Kiedy gram w "GOG:1" od 1000 do 4600
    Oraz gram w "EPIC:a" od 5000 do 5600
    Oraz gram w "GOG:1" od 6000 do 6900
    Wtedy ostatnio grane to "Wiedźmin 3,Alan Wake"
    Oraz czas gry "GOG:1" to "1 godz. 15 min" w 2 sesjach

  Scenariusz: Limit ostatnio granych i ukryte gry
    Zakładając, że limit ostatnio granych to 2
    Kiedy gram w "GOG:1" od 0 do 60
    Oraz gram w "GOG:2" od 100 do 160
    Oraz gram w "EPIC:a" od 200 do 260
    Wtedy ostatnio grane to "Alan Wake,Cyberpunk 2077"
    Kiedy ukrywam "EPIC:a"
    Wtedy ostatnio grane to "Cyberpunk 2077,Wiedźmin 3"

  Scenariusz: Sortowanie po ostatniej grze i czasie gry
    Kiedy gram w "GOG:2" od 0 do 7200
    Oraz gram w "EPIC:a" od 8000 do 8060
    Wtedy biblioteka posortowana "LAST_PLAYED" to "Alan Wake,Cyberpunk 2077,Wiedźmin 3"
    Oraz biblioteka posortowana "PLAYTIME" to "Cyberpunk 2077,Alan Wake,Wiedźmin 3"

  Szablon scenariusza: Format czasu gry
    Wtedy <sekundy> sekund to "<tekst>"

    Przykłady:
      | sekundy | tekst            |
      | 0       | nigdy            |
      | 42      | mniej niż minuta |
      | 2700    | 45 min           |
      | 3600    | 1 godz.          |
      | 8100    | 2 godz. 15 min   |
