# language: pl
Funkcja: Pobieranie imagefs z wydań projektu
  Aplikacja wybiera najnowsze imagefs zbudowane w GitHub Actions i sprawdza jego sumę SHA-256.

  Scenariusz: Najnowsza wersja imagefs, a nie najnowsze wydanie aplikacji
    Zakładając wydania na GitHubie "v0.8.0,imagefs-v0.8.0,imagefs-v0.10.1,imagefs-v0.9.2"
    Kiedy wybieram najnowsze imagefs
    Wtedy wybrana wersja imagefs to "0.10.1"
    Oraz archiwum imagefs to "imagefs-0.10.1-x86_64.tar.xz"
    Oraz suma imagefs jest w "imagefs-0.10.1-x86_64.tar.xz.sha256"

  Scenariusz: Brak wydań imagefs
    Zakładając wydania na GitHubie "v0.7.0"
    Kiedy wybieram najnowsze imagefs
    Wtedy nie ma wydania imagefs

  Scenariusz: Odczyt pliku sumy z sha256sum
    Wtedy suma z "4c3a64a2f66b1f793379672afd01b60361f3a0463de2236b012490f772928c8d  imagefs-0.8.0-x86_64.tar.xz" to "4c3a64a2f66b1f793379672afd01b60361f3a0463de2236b012490f772928c8d"
    Oraz suma z "Not Found" jest nieprawidłowa
