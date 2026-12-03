# language: pl
Funkcja: DXVK, VKD3D-Proton i DXVK-NVAPI w prefiksie gry
  Biblioteki tłumaczące DirectX na Vulkan są pobierane raz i kopiowane
  do prefiksu każdej gry – tak jak robi to Heroic.

  Szablon scenariusza: Wybór wydania zależnie od Vulkana
    Wtedy dla Vulkana "<vulkan>" narzędzie "<narzędzie>" pobierane jest z "<adres>"

    Przykłady:
      | vulkan  | narzędzie  | adres                                                                          |
      | 1.4     | DXVK       | https://api.github.com/repos/doitsujin/dxvk/releases/latest                    |
      | 1.3     | DXVK       | https://api.github.com/repos/doitsujin/dxvk/releases/tags/v2.7.1               |
      | 1.2     | DXVK       | https://api.github.com/repos/doitsujin/dxvk/releases/tags/v1.10.3              |
      | nieznany| DXVK       | https://api.github.com/repos/doitsujin/dxvk/releases/latest                    |
      | 1.3     | VKD3D      | https://api.github.com/repos/Heroic-Games-Launcher/vkd3d-proton/releases/latest |
      | 1.2     | VKD3D      | https://api.github.com/repos/Heroic-Games-Launcher/vkd3d-proton/releases/tags/v2.6 |
      | 1.0     | DXVK_NVAPI | https://api.github.com/repos/jp7677/dxvk-nvapi/releases/latest                 |

  Scenariusz: Wersja Vulkana z Androida
    Wtedy wartość Androida 4206592 oznacza Vulkan "1.3"
    Oraz Vulkan "1.0" nie wystarcza dla DXVK

  Scenariusz: Instalacja DXVK w prefiksie 64-bitowym
    Zakładając, że prefiks gry jest 64-bitowy
    Oraz pobrano "DXVK" w wersji "dxvk-2.7.1" z plikami x64 "d3d11.dll,dxgi.dll" i x32 "d3d11.dll,dxgi.dll,d3d9.dll"
    Kiedy instaluję "DXVK" w prefiksie
    Wtedy w prefiksie są pliki "system32/d3d11.dll,system32/dxgi.dll,syswow64/d3d11.dll,syswow64/d3d9.dll,syswow64/dxgi.dll"
    Oraz prefiks ma "DXVK" w wersji "dxvk-2.7.1"
    Oraz nadpisania DLL to "d3d11,d3d9,dxgi"

  Scenariusz: VKD3D używa katalogu x86 dla 32 bitów
    Zakładając, że prefiks gry jest 64-bitowy
    Oraz pobrano "VKD3D" w wersji "vkd3d-proton-3.1" z plikami x64 "d3d12.dll,d3d12core.dll" i x32 "d3d12.dll"
    Kiedy instaluję "VKD3D" w prefiksie
    Wtedy w prefiksie są pliki "system32/d3d12.dll,system32/d3d12core.dll,syswow64/d3d12.dll"

  Scenariusz: Prefiks 32-bitowy dostaje biblioteki x32 do system32
    Zakładając, że prefiks gry jest 32-bitowy
    Oraz pobrano "DXVK" w wersji "dxvk-2.7.1" z plikami x64 "d3d11.dll" i x32 "d3d11.dll,d3d9.dll"
    Kiedy instaluję "DXVK" w prefiksie
    Wtedy w prefiksie są pliki "system32/d3d11.dll,system32/d3d9.dll"

  Scenariusz: Ponowna instalacja tylko przy zmianie wersji
    Zakładając, że prefiks gry jest 64-bitowy
    Oraz pobrano "DXVK" w wersji "dxvk-2.7.1" z plikami x64 "d3d11.dll" i x32 "d3d11.dll"
    Kiedy instaluję "DXVK" w prefiksie
    Wtedy wersja "dxvk-2.7.1" nie wymaga instalacji
    Oraz wersja "dxvk-2.8" wymaga instalacji

  Scenariusz: Wyłączenie DXVK usuwa biblioteki
    Zakładając, że prefiks gry jest 64-bitowy
    Oraz pobrano "DXVK" w wersji "dxvk-2.7.1" z plikami x64 "d3d11.dll,dxgi.dll" i x32 "d3d11.dll"
    Kiedy instaluję "DXVK" w prefiksie
    Oraz usuwam "DXVK" z prefiksu
    Wtedy w prefiksie nie ma plików narzędzia
    Oraz prefiks nie ma zapisanej wersji "DXVK"

  Scenariusz: Prefiks musi być utworzony przed instalacją
    Zakładając, że prefiks gry nie istnieje
    Oraz pobrano "DXVK" w wersji "dxvk-2.7.1" z plikami x64 "d3d11.dll" i x32 "d3d11.dll"
    Kiedy instaluję "DXVK" w prefiksie
    Wtedy instalacja narzędzia kończy się błędem "nie jest jeszcze utworzony"

  Scenariusz: Zmienna WINEDLLOVERRIDES
    Wtedy nadpisania dla DXVK "d3d11,dxgi", VKD3D "d3d12" i NVAPI "nvapi,nvapi64" to "d3d11,dxgi=n,b;d3d12=n,b;nvapi,nvapi64=n"

  Scenariusz: Archiwum DXVK-NVAPI bez katalogu głównego
    Zakładając, że po rozpakowaniu istnieją pliki "x64/nvapi64.dll,x32/nvapi.dll"
    Wtedy katalog narzędzia to "."
    Zakładając, że po rozpakowaniu istnieją pliki "dxvk-2.7.1/x64/d3d11.dll"
    Wtedy katalog narzędzia to "dxvk-2.7.1"
