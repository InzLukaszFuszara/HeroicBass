# language: pl
Funkcja: Logi gier
  Logi można przejrzeć w aplikacji i udostępnić – kopia nie zawiera sekretów.

  Szablon scenariusza: Usuwanie sekretów z logu
    Kiedy usuwam sekrety z "<linia>"
    Wtedy log wygląda tak "<wynik>"

    Przykłady:
      | linia                                                         | wynik                                         |
      | wine Game.exe -AUTH_LOGIN=unused -AUTH_PASSWORD=abc123 -epicapp=X | wine Game.exe -AUTH_LOGIN=unused -AUTH_PASSWORD=*** -epicapp=X |
      | {"access_token": "eg1~XYZ", "refresh_token":"r1"}             | {"access_token": "***", "refresh_token":"***"} |
      | Authorization: Bearer abc.def                                 | Authorization: Bearer ***                     |
      | err:module:import_dll Library X not found, exit code: 3       | err:module:import_dll Library X not found, exit code: 3 |

  Scenariusz: Podgląd pokazuje koniec dużego logu od pełnej linii
    Zakładając log "epic_Fortnite.log" z 5000 liniami
    Kiedy czytam koniec logu "epic_Fortnite.log" do 1000 bajtów
    Wtedy podgląd zaczyna się od pełnej linii
    Oraz podgląd kończy się linią "linia 5000"

  Scenariusz: Lista logów z rodzajami i porządkowanie
    Zakładając logi "epic_Fortnite.log,epic_Fortnite-setup.log,pulseaudio.log,app-stop.log"
    Kiedy wyświetlam listę logów
    Wtedy log "epic_Fortnite-setup.log" ma rodzaj "SETUP"
    Oraz log "pulseaudio.log" ma rodzaj "AUDIO"
    Oraz log "epic_Fortnite.log" ma rodzaj "GAME"
    Kiedy porządkuję logi zostawiając 2
    Wtedy zostały 2 logi

  Scenariusz: Nagłówek logu z poleceniem bez kodu wymiany
    Kiedy tworzę nagłówek logu dla polecenia "/img/opt/wine/bin/wine Game.exe -AUTH_PASSWORD=sekret"
    Wtedy nagłówek zawiera "Polecenie: /img/opt/wine/bin/wine Game.exe -AUTH_PASSWORD=***"
    Oraz nagłówek nie zawiera "sekret"
