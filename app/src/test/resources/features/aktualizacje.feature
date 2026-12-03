# language: pl
Funkcja: Aktualizacje gier
  Aplikacja porównuje zainstalowaną wersję z wersją w sklepie, pobiera tylko
  zmienione pliki i usuwa te, których nowa wersja już nie ma.

  Szablon scenariusza: Czy jest aktualizacja
    Wtedy dla wersji zainstalowanej "<zainstalowana>" i w sklepie "<sklep>" aktualizacja jest "<wynik>"

    Przykłady:
      | zainstalowana | sklep        | wynik       |
      | 1.0           | 1.1          | dostępna    |
      | 1.1           | 1.1          | niedostępna |
      | 1.0           |              | niedostępna |
      |               | 1.1          | niedostępna |

  Scenariusz: Pliki usunięte i zmienione między wersjami
    Zakładając, że stara wersja ma pliki "a.exe:1,Dane/b.pak:2,Dane/Stare.pak:3"
    Oraz nowa wersja ma pliki "a.exe:1,dane/b.pak:9,c.dll:4"
    Wtedy do usunięcia są "Dane/Stare.pak"
    Oraz do pobrania są "dane/b.pak,c.dll"

  Scenariusz: Usuwanie nie wychodzi poza katalog gry
    Zakładając, że w katalogu gry są pliki "x.txt,y.txt"
    Kiedy usuwam stare pliki "x.txt,../poza.txt"
    Wtedy usunięto "x.txt"

  Scenariusz: Aktualizacja gry Epic pobiera tylko zmiany
    Zakładając, że zainstalowana jest gra Epic w wersji "1.0"
    Kiedy Epic wydaje wersję "1.1", w której "readme.txt" się zmienił, a "Content/Paks/en.pak" usunięto
    Oraz aktualizuję grę
    Wtedy pliki gry odpowiadają wersji "1.1"
    Oraz plik "Content/Paks/en.pak" został usunięty
    Oraz zapisano tylko 1 plik
