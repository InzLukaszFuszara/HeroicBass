# language: pl
Funkcja: Logowanie bez WebView
  Użytkownik loguje się w przeglądarce i wkleja wynik do aplikacji.

  Szablon scenariusza: Odczyt kodu Epic Games
    Kiedy wklejam dla Epic "<tekst>"
    Wtedy odczytany kod to "<kod>"

    Przykłady:
      | tekst                                                                                  | kod                              |
      | 0123456789abcdef0123456789abcdef                                                       | 0123456789abcdef0123456789abcdef |
      | {"redirectUrl":"https://localhost/launcher/authorized?code=abc","authorizationCode":"f00dfeedf00dfeedf00dfeedf00dfeed","sid":null} | f00dfeedf00dfeedf00dfeedf00dfeed |
      | https://www.epicgames.com/id/api/redirect?code=deadbeefdeadbeefdeadbeefdeadbeef         | deadbeefdeadbeefdeadbeefdeadbeef |

  Szablon scenariusza: Błędne dane Epic są odrzucane
    Kiedy wklejam dla Epic "<tekst>"
    Wtedy kod nie zostaje odczytany

    Przykłady:
      | tekst                                 |
      | hasło123                              |
      | {"authorizationCode":null}            |
      |                                       |

  Scenariusz: Odczyt kodu GOG z adresu przekierowania
    Kiedy wklejam dla GOG "https://embed.gog.com/on_login_success?origin=client&code=Xy7_kodGOG-1234567890abcdef"
    Wtedy odczytany kod to "Xy7_kodGOG-1234567890abcdef"

  Scenariusz: Adres GOG bez kodu jest odrzucany
    Kiedy wklejam dla GOG "https://embed.gog.com/on_login_success?origin=client"
    Wtedy kod nie zostaje odczytany
