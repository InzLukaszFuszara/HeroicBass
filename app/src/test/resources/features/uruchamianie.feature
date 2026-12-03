# language: pl
Funkcja: Uruchamianie gier przez Wine na Bass OS
  Bass OS działa na x86_64, więc Wine uruchamia gry bez emulacji CPU.

  Założenia:
    Zakładając, że imagefs jest w "/data/data/pl.heroicbass.launcher/files/imagefs"
    Oraz zainstalowana gra GOG "1207" "Wiedźmin 3" w "/gry/Witcher3" z plikiem "bin\x64\witcher3.exe"

  Scenariusz: Domyślne uruchomienie z DXVK i VKD3D
    Kiedy buduję polecenie uruchomienia
    Wtedy program to "/data/data/pl.heroicbass.launcher/files/imagefs/opt/wine/bin/wine"
    Oraz ostatni argument to "/gry/Witcher3/bin/x64/witcher3.exe"
    Oraz zmienna "WINEDLLOVERRIDES" zawiera "dxgi=n,b"
    Oraz zmienna "WINEDLLOVERRIDES" zawiera "d3d12"
    Oraz zmienna "WINEPREFIX" kończy się na "prefixes/gog_1207"
    Oraz zmienna "WINEESYNC" ma wartość "1"
    Oraz katalog roboczy to "/gry/Witcher3/bin/x64"

  Scenariusz: Bez DXVK gra korzysta z WineD3D
    Zakładając, że wyłączam DXVK
    Kiedy buduję polecenie uruchomienia
    Wtedy zmienna "WINEDLLOVERRIDES" nie zawiera "dxgi"

  Scenariusz: Wirtualny pulpit i parametry
    Zakładając, że ustawiam wirtualny pulpit "1920x1080" i parametry "-skipIntro -dx12"
    Kiedy buduję polecenie uruchomienia
    Wtedy argumenty to "explorer /desktop=heroic,1920x1080 /gry/Witcher3/bin/x64/witcher3.exe -skipIntro -dx12"

  Scenariusz: Licznik FPS
    Zakładając, że włączam licznik FPS
    Kiedy buduję polecenie uruchomienia
    Wtedy zmienna "DXVK_HUD" ma wartość "fps,frametimes"

  Scenariusz: Niezainstalowanej gry nie da się uruchomić
    Zakładając, że gra nie jest zainstalowana
    Kiedy buduję polecenie uruchomienia
    Wtedy pojawia się błąd "nie jest zainstalowana"

  Scenariusz: Zła rozdzielczość pulpitu jest odrzucana
    Zakładając, że ustawiam wirtualny pulpit "duży" i parametry ""
    Kiedy buduję polecenie uruchomienia
    Wtedy pojawia się błąd "Zła rozdzielczość"

  Scenariusz: Gra z wersją Wine z Menedżera Wine
    Zakładając, że gra używa Wine "GE-Proton10-25" z katalogu "/runners/ge/GE-Proton10-25/files/bin/wine"
    Kiedy buduję polecenie uruchomienia
    Wtedy program to "/runners/ge/GE-Proton10-25/files/bin/wine"
    Oraz zmienna "PATH" zawiera "/runners/ge/GE-Proton10-25/files/bin"
    Oraz zmienna "LD_LIBRARY_PATH" zawiera "/runners/ge/GE-Proton10-25/files/lib64"

  Scenariusz: Nadpisania DLL z bibliotek skopiowanych do prefiksu
    Zakładając, że w prefiksie są narzędzia z nadpisaniami "d3d11,dxgi=n,b;nvapi,nvapi64=n"
    Oraz włączam DXVK-NVAPI
    Kiedy buduję polecenie uruchomienia
    Wtedy zmienna "WINEDLLOVERRIDES" ma wartość "d3d11,dxgi=n,b;nvapi,nvapi64=n;winemenubuilder.exe=d"
    Oraz zmienna "DXVK_ENABLE_NVAPI" ma wartość "1"
