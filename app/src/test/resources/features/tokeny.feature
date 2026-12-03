# language: pl
Funkcja: Szyfrowanie tokenów sklepów
  Tokeny Epic i GOG są zapisane szyfrem AES-GCM z kluczem z Android Keystore.

  Scenariusz: Zapisany token nie jest czytelny w pliku
    Zakładając magazyn z szyfrowaniem tokenów
    Kiedy zapisuję token Epic "tajny-token-123"
    Wtedy plik tokenów zaczyna się od "HBENC1:"
    Oraz plik tokenów nie zawiera "tajny-token-123"
    Oraz odczytany token Epic to "tajny-token-123"

  Scenariusz: Jawny plik z wersji 0.7 jest szyfrowany przy pierwszym odczycie
    Zakładając jawny plik tokenów z wersji 0.7 z tokenem GOG "stary-token"
    Oraz magazyn z szyfrowaniem tokenów
    Kiedy odczytuję token GOG
    Wtedy odczytany token GOG to "stary-token"
    Oraz plik tokenów zaczyna się od "HBENC1:"

  Scenariusz: Po utracie klucza trzeba zalogować się ponownie
    Zakładając magazyn z szyfrowaniem tokenów
    Oraz zapisuję token Epic "tajny-token-123"
    Kiedy klucz szyfrowania zostaje wymieniony
    Wtedy nie ma tokenu Epic

  Scenariusz: Każdy zapis ma inny wektor IV
    Zakładając szyfr tokenów
    Kiedy szyfruję dwa razy tekst "abc"
    Wtedy szyfrogramy się różnią
    Oraz oba odszyfrowują się do "abc"
