# language: pl
Funkcja: Pierwsze uruchomienie gry
  Przed pierwszym startem launcher instaluje w prefiksie Wine pakiety
  redystrybuowalne (GOG) lub wymagania z manifestu (Epic). Potem już nie.

  Scenariusz: Gra GOG instaluje redist przy pierwszym uruchomieniu
    Zakładając, że zainstalowana gra GOG wymaga "MSVC2017_x64,DirectX"
    Kiedy przygotowuję pierwsze uruchomienie
    Wtedy kroków instalacji jest 2
    Oraz krok 1 to "Instalacja: Visual C++ 2017 (x64)"

  Scenariusz: Kolejne uruchomienie nic nie instaluje
    Zakładając, że zainstalowana gra GOG wymaga "MSVC2017_x64,DirectX"
    Oraz pierwsze uruchomienie już się odbyło
    Kiedy przygotowuję pierwsze uruchomienie
    Wtedy kroków instalacji jest 0

  Scenariusz: Gra Epic uruchamia instalator wymagań z manifestu
    Zakładając, że zainstalowana gra Epic w "/gry/F" ma wymagania "Engine\Redist\UE4PrereqSetup_x64.exe" z parametrami "/quiet /norestart"
    Kiedy przygotowuję pierwsze uruchomienie
    Wtedy kroków instalacji jest 1
    Oraz krok 1 uruchamia "/gry/F/Engine/Redist/UE4PrereqSetup_x64.exe /quiet /norestart" w "/gry/F/Engine/Redist"

  Scenariusz: Instalator uruchamiany jest przez Wine w prefiksie gry
    Zakładając, że zainstalowana gra Epic w "/gry/F" ma wymagania "Engine\Redist\UE4PrereqSetup_x64.exe" z parametrami "/quiet"
    Kiedy buduję polecenie dla kroku 1 z imagefs "/img"
    Wtedy program kroku to "/img/opt/wine/bin/wine"
    Oraz prefiks kroku kończy się na "prefixes/epic_Fiddlehead"
