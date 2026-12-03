# language: pl
Funkcja: Pakiety redystrybuowalne GOG
  Gry GOG potrzebują DirectX, Visual C++ i innych pakietów. Wspólne pakiety
  (ścieżka "__redist") trafiają do katalogu redist i instalują się w prefiksie Wine
  przy pierwszym uruchomieniu – tak jak w Heroicu.

  Założenia:
    Zakładając, że repozytorium redist GOG zawiera:
      | id           | nazwa                      | plik                                   | parametry          |
      | MSVC2017_x64 | Visual C++ 2017 (x64)      | __redist\MSVC2017_x64\VC_redist.x64.exe | /install /quiet    |
      | DirectX      | DirectX Jun 2010           | __redist\DirectX\DXSETUP.exe           | /silent            |
      | PHYSXLEGACY  | PhysX Legacy               | __redist\PhysX\PhysX-9.13.0604-SystemSoftware-Legacy.msi |  |
      | ISI          | Script interpreter         | __redist\ISI\scriptinterpreter.exe     |                    |
      | DOSBOX       | DOSBox                     | DOSBOX\dosbox.exe                      |                    |

  Scenariusz: Podział na wspólne i kopiowane do katalogu gry
    Kiedy gra potrzebuje "DirectX,DOSBOX,MSVC2017_x64,NIEZNANY"
    Wtedy wspólne pakiety to "DirectX,MSVC2017_x64"
    Oraz do katalogu gry trafia "DOSBOX"
    Oraz nieznane pakiety to "NIEZNANY"

  Scenariusz: Polecenia instalacji w prefiksie
    Kiedy przygotowuję instalację "MSVC2017_x64,DirectX" z katalogu "/redist"
    Wtedy polecenie 1 to "/redist/__redist/MSVC2017_x64/VC_redist.x64.exe /install /quiet"
    Oraz polecenie 2 to "/redist/__redist/DirectX/DXSETUP.exe /silent"

  Scenariusz: PhysX Legacy instalowany przez msiexec
    Kiedy przygotowuję instalację "PHYSXLEGACY" z katalogu "/redist"
    Wtedy polecenie 1 to "msiexec /i /redist/__redist/PhysX/PhysX-9.13.0604-SystemSoftware-Legacy.msi /qb"

  Scenariusz: Pakiety kopiowane do gry nie są uruchamiane
    Kiedy przygotowuję instalację "DOSBOX" z katalogu "/redist"
    Wtedy nie ma poleceń instalacji

  Scenariusz: Repozytorium spakowane zlib
    Kiedy odczytuję repozytorium spakowane zlib
    Wtedy repozytorium ma 5 pakietów

  Scenariusz: Zależności z manifestu buildu
    Kiedy build ma zależności "MSVC2017_x64,DirectX" oraz depot redist "ISI"
    Wtedy zależności gry to "ISI,MSVC2017_x64,DirectX"
    Oraz depot redist nie jest pobierany jako część gry
