# language: pl
Funkcja: Diagnostyka systemu przed graniem
  Aplikacja sprawdza, czy Bass OS spełnia warunki uruchamiania gier.

  Scenariusz: Poprawnie przygotowany Bass OS
    Zakładając system z procesorem "x86_64" i targetSdk 28
    Oraz dostępem do GPU
    Oraz zainstalowanym imagefs i Termux:X11
    Oraz dowiązaniem /lib64 w obrazie Bass OS
    Kiedy uruchamiam diagnostykę
    Wtedy wszystkie sprawdzenia są OK
    Oraz można grać

  Scenariusz: Procesor ARM jest nieobsługiwany
    Zakładając system z procesorem "arm64-v8a" i targetSdk 28
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "cpu" ma status "ERROR"
    Oraz nie można grać

  Scenariusz: Brak dostępu do GPU to tylko ostrzeżenie
    Zakładając system z procesorem "x86_64" i targetSdk 28
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "gpu" ma status "WARNING"
    Oraz komunikat "gpu" wspomina "bass-os/sepolicy"
    Oraz można grać

  Scenariusz: Nowy targetSdk blokuje Wine, chyba że to aplikacja systemowa
    Zakładając system z procesorem "x86_64" i targetSdk 35
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "exec" ma status "ERROR"
    Zakładając, że aplikacja jest wbudowana w obraz systemu
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "exec" ma status "OK"

  Scenariusz: Bez imagefs pobrane wersje Wine nie mają loadera
    Zakładając system z procesorem "x86_64" i targetSdk 28
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "loader" ma status "WARNING"
    Oraz komunikat "loader" wspomina "imagefs"
    Oraz można grać

  Scenariusz: Z imagefs pobrane wersje Wine działają bez /lib64 w systemie
    Zakładając system z procesorem "x86_64" i targetSdk 28
    Oraz zainstalowanym imagefs i Termux:X11
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "loader" ma status "OK"
    Oraz komunikat "loader" wspomina "loader z imagefs"

  Scenariusz: Stary imagefs bez PulseAudio – gry bez dźwięku
    Zakładając system z procesorem "x86_64" i targetSdk 28
    Oraz imagefs bez PulseAudio
    Kiedy uruchamiam diagnostykę
    Wtedy sprawdzenie "audio" ma status "WARNING"
    Oraz komunikat "audio" wspomina "imagefs 0.8"
    Oraz można grać
