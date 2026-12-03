# language: pl
Funkcja: Rozpakowywanie archiwów Wine i narzędzi
  Archiwa .tar.gz i .tar.xz rozpakowujemy z prawami wykonywania i dowiązaniami,
  ale nie pozwalamy im zapisywać poza katalogiem docelowym.

  Szablon scenariusza: Rozpakowanie <format>
    Zakładając, że archiwum "<format>" zawiera wykonywalny "wine/bin/wine", plik "wine/lib/libwine.so" i dowiązanie "wine/bin/wine64" do "wine"
    Kiedy rozpakowuję archiwum
    Wtedy plik "wine/bin/wine" jest wykonywalny
    Oraz "wine/bin/wine64" jest dowiązaniem do "wine"
    Oraz plik "wine/lib/libwine.so" ma zawartość "lib"

    Przykłady:
      | format |
      | tar.gz |
      | tar.xz |

  Scenariusz: Pomijanie katalogu głównego
    Zakładając, że archiwum "tar.gz" zawiera wykonywalny "dxvk-2.7.1/x64/d3d11.dll", plik "dxvk-2.7.1/x32/d3d11.dll" i dowiązanie "dxvk-2.7.1/x64/link" do "d3d11.dll"
    Kiedy rozpakowuję archiwum pomijając 1 poziom
    Wtedy plik "x64/d3d11.dll" jest wykonywalny

  Scenariusz: Ścieżka wychodząca poza katalog jest blokowana
    Zakładając, że archiwum "tar.gz" zawiera plik "../../zly.sh"
    Kiedy rozpakowuję archiwum
    Wtedy rozpakowanie kończy się błędem bezpieczeństwa

  Scenariusz: Dowiązanie bezwzględne lub wychodzące poza katalog jest pomijane
    Zakładając, że archiwum "tar.gz" zawiera wykonywalny "a/bin/wine", plik "a/x" i dowiązanie "a/etc" do "/etc"
    Oraz archiwum ma też dowiązanie "a/up" do "../../.."
    Kiedy rozpakowuję archiwum
    Wtedy nie powstało dowiązanie "a/etc"
    Oraz nie powstało dowiązanie "a/up"
