# language: pl
Funkcja: Okno instalacji
  Przed instalacją gracz wybiera język, dodatki (DLC), komponenty i katalog,
  a aplikacja pokazuje rozmiar pobierania i miejsce na dysku – jak w Heroicu.

  Założenia:
    Zakładając, że build GOG gry "1207" zawiera produkty "1207:Wiedźmin 3,1208:Serca z kamienia,1209:Krew i wino" i depoty:
      | produkt | języki | rozmiar | spakowany |
      | 1207    | *      | 1000    | 600       |
      | 1207    | en-US  | 200     | 100       |
      | 1207    | pl-PL  | 300     | 150       |
      | 1208    | *      | 50      | 40        |
      | 1208    | pl-PL  | 10      | 5         |
      | 1209    | *      | 70      | 60        |
    Oraz gracz posiada "1207,1208"

  Scenariusz: Języki i domyślny polski
    Kiedy otwieram okno instalacji z preferowanym językiem "pl-PL"
    Wtedy dostępne języki to "en-US,pl-PL"
    Oraz wybrany język to "pl-PL"

  Scenariusz: Brak preferowanego języka – angielski
    Kiedy otwieram okno instalacji z preferowanym językiem "fr-FR"
    Wtedy wybrany język to "en-US"

  Scenariusz: DLC – posiadane i nieposiadane
    Kiedy otwieram okno instalacji z preferowanym językiem "pl-PL"
    Wtedy DLC "Serca z kamienia" jest posiadane i zajmuje 60 bajtów
    Oraz DLC "Krew i wino" nie jest posiadane

  Szablon scenariusza: Rozmiary zależą od języka i DLC
    Kiedy otwieram okno instalacji z preferowanym językiem "pl-PL"
    Oraz wybieram język "<język>" i DLC "<dlc>"
    Wtedy do pobrania jest <pobranie> bajtów, a na dysku <dysk> bajtów

    Przykłady:
      | język | dlc       | pobranie | dysk |
      | pl-PL |           | 750      | 1300 |
      | en-US |           | 700      | 1200 |
      | pl-PL | 1208      | 795      | 1360 |
      | pl-PL | 1208,1209 | 795      | 1360 |

  Scenariusz: Za mało miejsca na dysku
    Kiedy otwieram okno instalacji z preferowanym językiem "pl-PL"
    Oraz wybieram język "pl-PL" i DLC ""
    Wtedy przy 1000 wolnych bajtach brakuje 300 bajtów
    Oraz przy 5000 wolnych bajtach miejsca wystarcza

  Scenariusz: Instalacja pobiera tylko depoty wybranych produktów
    Wtedy dla języka "pl-PL" i produktów "1207" wybrane są depoty "1207/*,1207/pl-PL"
    Oraz dla języka "pl-PL" i produktów "1207,1208" wybrane są depoty "1207/*,1208/*,1207/pl-PL,1208/pl-PL"

  Scenariusz: Komponenty gry Epic
    Zakładając, że Epic udostępnia grę z manifestem w wersji 21
    Kiedy otwieram okno instalacji gry Epic
    Wtedy komponenty do wyboru to "en,pl"
    Oraz bez komponentu "en" na dysku jest o 5000 bajtów mniej
