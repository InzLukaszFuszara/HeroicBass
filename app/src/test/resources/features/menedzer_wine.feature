# language: pl
Funkcja: Menedżer Wine
  Jak w Heroicu: lista wersji Wine/Proton z wydań na GitHubie, pobieranie,
  sprawdzanie sumy SHA-512 i wybór wersji dla gry. Na Bass OS tylko buildy x86_64.

  Scenariusz: GE-Proton – archiwum x86_64 z sumą SHA-512
    Zakładając, że GitHub zwraca dla "GE_PROTON" wydania:
      """
      [{"tag_name":"GE-Proton10-25","published_at":"2026-11-20T10:00:00Z","assets":[
         {"name":"GE-Proton10-25.sha512sum","browser_download_url":"https://g/GE-Proton10-25.sha512sum","size":120},
         {"name":"GE-Proton10-25.tar.gz","browser_download_url":"https://g/GE-Proton10-25.tar.gz","size":480000000},
         {"name":"GE-Proton10-25-aarch64.tar.gz","browser_download_url":"https://g/GE-Proton10-25-aarch64.tar.gz","size":470000000}]},
       {"tag_name":"GE-Proton10-24","published_at":"2026-11-01T10:00:00Z","assets":[
         {"name":"GE-Proton10-24.tar.gz","browser_download_url":"https://g/GE-Proton10-24.tar.gz","size":479000000}]}]
      """
    Kiedy odczytuję listę wersji
    Wtedy dostępne wersje to "GE-Proton10-25,GE-Proton10-24"
    Oraz wersja "GE-Proton10-25" pobiera się z "https://g/GE-Proton10-25.tar.gz" z sumą "https://g/GE-Proton10-25.sha512sum"
    Oraz wersja "GE-Proton10-24" nie ma sumy kontrolnej

  Scenariusz: Kron4ek – tylko WoW64 bez Staging
    Zakładając, że GitHub zwraca dla "WINE_KRON4EK_WOW64" wydania:
      """
      [{"tag_name":"11.20","assets":[
        {"name":"wine-11.20-amd64.tar.xz","browser_download_url":"https://k/a.tar.xz"},
        {"name":"wine-11.20-amd64-wow64.tar.xz","browser_download_url":"https://k/b.tar.xz"},
        {"name":"wine-11.20-staging-amd64-wow64.tar.xz","browser_download_url":"https://k/c.tar.xz"},
        {"name":"wine-11.20-x86.tar.xz","browser_download_url":"https://k/d.tar.xz"}]}]
      """
    Kiedy odczytuję listę wersji
    Wtedy dostępne wersje to "wine-11.20-amd64-wow64"

  Scenariusz: Kron4ek Staging WoW64
    Zakładając, że GitHub zwraca dla "WINE_KRON4EK_STAGING_WOW64" wydania:
      """
      [{"tag_name":"11.20","assets":[
        {"name":"wine-11.20-amd64-wow64.tar.xz","browser_download_url":"https://k/b.tar.xz"},
        {"name":"wine-11.20-staging-amd64-wow64.tar.xz","browser_download_url":"https://k/c.tar.xz"}]}]
      """
    Kiedy odczytuję listę wersji
    Wtedy dostępne wersje to "wine-11.20-staging-amd64-wow64"

  Scenariusz: Proton-CachyOS – tylko x86_64
    Zakładając, że GitHub zwraca dla "PROTON_CACHYOS" wydania:
      """
      [{"tag_name":"cachyos-10.0","assets":[
        {"name":"proton-cachyos-10.0-arm64.tar.xz","browser_download_url":"https://c/arm.tar.xz"},
        {"name":"proton-cachyos-10.0-x86_64_v3.tar.xz","browser_download_url":"https://c/v3.tar.xz"},
        {"name":"proton-cachyos-10.0-x86_64.tar.xz","browser_download_url":"https://c/x.tar.xz"}]}]
      """
    Kiedy odczytuję listę wersji
    Wtedy dostępne wersje to "proton-cachyos-10.0-x86_64"

  Scenariusz: Wersje szkice i bez archiwum są pomijane
    Zakładając, że GitHub zwraca dla "WINE_LUTRIS" wydania:
      """
      [{"tag_name":"x","draft":true,"assets":[{"name":"wine-lutris-x-x86_64.tar.xz","browser_download_url":"https://l/x"}]},
       {"tag_name":"y","assets":[{"name":"notes.txt","browser_download_url":"https://l/y"}]},
       {"tag_name":"z","assets":[{"name":"wine-lutris-GE-Proton8-26-x86_64.tar.xz","browser_download_url":"https://l/z"}]}]
      """
    Kiedy odczytuję listę wersji
    Wtedy dostępne wersje to "wine-lutris-GE-Proton8-26-x86_64"

  Scenariusz: Odczyt pliku .sha512sum
    Wtedy suma z tekstu "{128 x a}  GE-Proton10-25.tar.gz" to 128 znaków "a"
    Oraz tekst "zepsuty plik" nie zawiera sumy

  Szablon scenariusza: Szukanie pliku wine w rozpakowanym archiwum
    Zakładając, że po rozpakowaniu istnieją pliki "<pliki>"
    Wtedy Wine to "<wine>"

    Przykłady:
      | pliki                                                       | wine                           |
      | GE-Proton10-25/files/bin/wine,GE-Proton10-25/proton         | GE-Proton10-25/files/bin/wine  |
      | wine-11.20-amd64-wow64/bin/wine,wine-11.20-amd64-wow64/bin/wineserver | wine-11.20-amd64-wow64/bin/wine |
      | stare/bin/wine64                                            | stare/bin/wine64               |
      | pusty/README                                                | brak                           |

  Scenariusz: Gra używa własnej wersji, inaczej domyślnej, inaczej imagefs
    Zakładając, że zainstalowane są wersje Wine "ge-10-25,kron-11-20"
    Wtedy dla gry z ustawieniem "ge-10-25" i domyślną "kron-11-20" wybrana jest "ge-10-25"
    Oraz dla gry z ustawieniem "" i domyślną "kron-11-20" wybrana jest "kron-11-20"
    Oraz dla gry z ustawieniem "" i domyślną "" wybrana jest "imagefs"
    Oraz dla gry z ustawieniem "usunieta" i domyślną "kron-11-20" wybrana jest "kron-11-20"
    Oraz dla gry z ustawieniem "imagefs" i domyślną "kron-11-20" wybrana jest "imagefs"
