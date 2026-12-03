# language: pl
Funkcja: Uruchamianie gier Epic
  Gra Epic dostaje od launchera jednorazowy kod wymiany i dane konta,
  tak jak od Epic Games Launchera (parametry jak w Legendary).

  Scenariusz: Parametry dla gry online
    Kiedy przygotowuję parametry Epic dla "Fiddlehead" w przestrzeni "ns123" dla konta "acc42" "Łukasz" z kodem "KOD" i parametrami "-nosplash \"-foo=bar baz\""
    Wtedy parametry Epic to:
      | -nosplash            |
      | -foo=bar baz         |
      | -AUTH_LOGIN=unused   |
      | -AUTH_PASSWORD=KOD   |
      | -AUTH_TYPE=exchangecode |
      | -epicapp=Fiddlehead  |
      | -epicenv=Prod        |
      | -EpicPortal          |
      | -epicusername=Łukasz |
      | -epicuserid=acc42    |
      | -epiclocale=pl       |
      | -epicsandboxid=ns123 |

  Scenariusz: Tryb offline – bez kodu wymiany
    Kiedy przygotowuję parametry Epic dla "Fiddlehead" w przestrzeni "ns123" dla konta "acc42" "Łukasz" bez sieci
    Wtedy parametry Epic zawierają "-AUTH_PASSWORD="

  Scenariusz: Kolejność argumentów Wine
    Zakładając, że imagefs jest w "/data/data/pl.heroicbass.launcher/files/imagefs"
    Oraz zainstalowana gra Epic "Fiddlehead" w "/gry/Fiddlehead" z plikiem "Binaries/Win64/Gra.exe"
    Oraz ustawiam wirtualny pulpit "" i parametry "-dx12"
    Kiedy buduję polecenie uruchomienia z parametrami sklepu "-AUTH_PASSWORD=KOD -epicapp=Fiddlehead"
    Wtedy argumenty to "/gry/Fiddlehead/Binaries/Win64/Gra.exe -AUTH_PASSWORD=KOD -epicapp=Fiddlehead -dx12"
