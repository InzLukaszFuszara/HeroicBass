# language: pl
Funkcja: Zmienne środowiskowe, nakładki i narzędzia Wine
  Jak w Heroicu: własne zmienne środowiskowe i nakładki dla gry,
  winetricks, winecfg i uruchamianie programów w prefiksie.

  Scenariusz: Zmienne z pola tekstowego
    Kiedy wpisuję zmienne:
      """
      # komentarz
      DXVK_HUD=fps,memory
      MESA_SHADER_CACHE_MAX_SIZE=4G
      WYRAZ=a=b

      """
    Wtedy odczytane zmienne to "DXVK_HUD=fps,memory;MESA_SHADER_CACHE_MAX_SIZE=4G;WYRAZ=a=b"

  Scenariusz: Sprawdzanie zmiennych
    Kiedy wpisuję zmienne:
      """
      1ZLA=x
      WINEPREFIX=/inny
      DOBRA=1
      """
    Wtedy problemy to "1ZLA: Nieprawidłowa nazwa zmiennej;WINEPREFIX: Nadpisuje zmienną ustawianą przez aplikację"

  Scenariusz: Zmienne i nakładki w poleceniu gry
    Zakładając, że imagefs jest w "/img"
    Oraz zainstalowana gra GOG "1207" "Wiedźmin 3" w "/gry/W3" z plikiem "w3.exe"
    Oraz gra ma zmienne "DXVK_HUD=fps" i "PATH=$PATH:/moje"
    Oraz gra ma nakładki "/img/usr/bin/strace -f -o /tmp/log" i "/moj/skrypt.sh"
    Kiedy buduję polecenie uruchomienia
    Wtedy argumenty polecenia to "/img/usr/bin/strace -f -o /tmp/log /moj/skrypt.sh /img/opt/wine/bin/wine /gry/W3/w3.exe"
    Oraz zmienna "DXVK_HUD" ma wartość "fps"
    Oraz zmienna "PATH" ma wartość "/img/opt/wine/bin:/img/usr/bin:/img/bin:/moje"
    Oraz zmienna "USER" ma wartość "xuser"

  Scenariusz: Instalator w prefiksie nie używa nakładek
    Zakładając, że imagefs jest w "/img"
    Oraz zainstalowana gra GOG "1207" "Wiedźmin 3" w "/gry/W3" z plikiem "w3.exe"
    Oraz gra ma nakładki "/moj/skrypt.sh" i "/inny.sh"
    Kiedy buduję polecenie narzędzia "winecfg"
    Wtedy argumenty polecenia to "/img/opt/wine/bin/wine winecfg"

  Scenariusz: Polecenie winetricks
    Kiedy buduję polecenie winetricks "vcrun2022 d3dcompiler_47" dla Wine "/runners/kron/bin/wine" i prefiksu "/pfx/gog_1207"
    Wtedy argumenty winetricks to "/img/usr/bin/bash /tools/winetricks -q vcrun2022 d3dcompiler_47"
    Oraz zmienna winetricks "WINE" to "/runners/kron/bin/wine"
    Oraz zmienna winetricks "WINESERVER" to "/runners/kron/bin/wineserver"
    Oraz zmienna winetricks "WINEPREFIX" to "/pfx/gog_1207"
    Oraz zmienna winetricks "PATH" to "/runners/kron/bin:/img/usr/bin:/img/bin"

  Scenariusz: Niebezpieczna nazwa komponentu jest odrzucana
    Kiedy buduję polecenie winetricks "vcrun2022 ;rm" dla Wine "/w/bin/wine" i prefiksu "/pfx"
    Wtedy winetricks odrzuca komponent ";rm"

  Scenariusz: Lista zainstalowanych komponentów
    Wtedy z wyjścia winetricks "vcrun2022\nd3dcompiler_47\n\nwarning: You are using a 64-bit WINEPREFIX\nvcrun2022" odczytane komponenty to "vcrun2022,d3dcompiler_47"
