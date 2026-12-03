# language: pl
Funkcja: Pobrane wersje Wine dostają loader z imagefs
  Android nie ma /lib64/ld-linux-x86-64.so.2, a aplikacja nie może go dodać.
  Interpreter ELF jest zmieniany w miejscu – bez nowych segmentów, których nie znosi wine-preloader.

  Scenariusz: Ścieżka loadera zajmuje miejsce .interp i sąsiednich notatek
    Zakładając program ELF z interpreterem "/lib64/ld-linux-x86-64.so.2" i notatkami o rozmiarach "32,36,32"
    Kiedy zmieniam interpreter na "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Wtedy wynik zmiany interpretera to "OK"
    Oraz program ma interpreter "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Oraz liczba i położenie segmentów programu się nie zmieniły
    Oraz zużyte notatki mają typ PT_NULL
    Oraz kod programu za notatkami jest nietknięty

  Scenariusz: Notatki przed .interp – układ programów z Debiana trixie
    Zakładając program ELF z notatkami "32,36" przed interpreterem "/lib64/ld-linux-x86-64.so.2"
    Kiedy zmieniam interpreter na "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Wtedy wynik zmiany interpretera to "OK"
    Oraz program ma interpreter "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Oraz segment PT_INTERP zaczyna się tam, gdzie pierwsza notatka
    Oraz zużyte notatki mają typ PT_NULL
    Oraz kod programu za notatkami jest nietknięty

  Scenariusz: Za mało miejsca – plik zostaje nietknięty
    Zakładając program ELF z interpreterem "/lib64/ld-linux-x86-64.so.2" i notatkami o rozmiarach ""
    Kiedy zmieniam interpreter na "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Wtedy wynik zmiany interpretera to "NO_ROOM"
    Oraz plik programu jest nietknięty

  Scenariusz: Ponowne dostosowanie niczego nie psuje
    Zakładając program ELF z interpreterem "/lib64/ld-linux-x86-64.so.2" i notatkami o rozmiarach "32,36,32"
    Kiedy zmieniam interpreter na "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Oraz zmieniam interpreter na "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Wtedy wynik zmiany interpretera to "ALREADY"
    Oraz program ma interpreter "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"

  Scenariusz: W katalogu Wine zmieniane są tylko programy
    Zakładając katalog Wine z programem "bin/wine", programem "bin/wineserver", biblioteką "lib/wine/x86_64-unix/ntdll.so" i skryptem "bin/winetricks"
    Kiedy dostosowuję katalog Wine do loadera "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Wtedy interpreter zmieniono w "bin/wine,bin/wineserver"
    Oraz żaden plik nie zgłosił braku miejsca

  Scenariusz: Biblioteka bez miejsca nie blokuje instalacji, program – tak
    Zakładając katalog Wine z programem "bin/wine", programem "bin/wineserver", biblioteką "lib/wine/x86_64-unix/ntdll.so" i skryptem "bin/winetricks"
    Oraz katalog Wine zawiera "lib/libc.so.6" z interpreterem bez miejsca na nową ścieżkę
    Oraz katalog Wine zawiera "bin/wine-preloader-x" z interpreterem bez miejsca na nową ścieżkę
    Kiedy dostosowuję katalog Wine do loadera "/data/data/pl.heroicbass.launcher/files/imagefs/lib64/ld-linux-x86-64.so.2"
    Wtedy plik "bin/wine-preloader-x" zgłosił brak miejsca
    Oraz interpreter zmieniono w "bin/wine,bin/wineserver"
