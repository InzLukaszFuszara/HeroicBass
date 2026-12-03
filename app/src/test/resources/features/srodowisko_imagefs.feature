# language: pl
Funkcja: Środowisko imagefs – grafika i dźwięk
  Programy z imagefs muszą znaleźć sterowniki Mesa, czcionki i serwer dźwięku
  pod ścieżką aplikacji, a nie w /usr i /etc.

  Szablon scenariusza: Wybór sterownika Vulkana dla karty
    Zakładając sterowniki Vulkana w imagefs "radeon_icd.x86_64.json,intel_icd.x86_64.json,lvp_icd.x86_64.json"
    Kiedy karta graficzna ma identyfikator PCI "<pci>"
    Wtedy producent karty to "<producent>"
    Oraz wybrane sterowniki Vulkana to "<icd>"

    Przykłady:
      | pci      | producent | icd                                                                |
      | 0x1002\n | AMD       | radeon_icd.x86_64.json                                             |
      | 0x8086   | INTEL     | intel_icd.x86_64.json                                              |
      | 0x10de   | NVIDIA    | lvp_icd.x86_64.json                                                |
      |          | UNKNOWN   | intel_icd.x86_64.json,lvp_icd.x86_64.json,radeon_icd.x86_64.json   |

  Scenariusz: Gra dostaje zmienne imagefs, RADV i serwer dźwięku
    Zakładając imagefs jest w "/img"
    Oraz zainstalowana gra GOG "1207664663" "Wiedźmin 3" w "/gry/W3" z plikiem "w3.exe"
    Oraz środowisko imagefs dla karty AMD z dźwiękiem
    Kiedy buduję polecenie uruchomienia
    Wtedy zmienna "VK_DRIVER_FILES" ma wartość "/img/usr/share/vulkan/icd.d/radeon_icd.x86_64.json"
    Oraz zmienna "PULSE_SERVER" ma wartość "unix:/img/tmp/pulse.sock"
    Oraz zmienna "FONTCONFIG_PATH" ma wartość "/img/etc/fonts"
    Oraz zmienna "LD_LIBRARY_PATH" zawiera "/img/usr/lib/x86_64-linux-gnu/pulseaudio"
    Oraz zmienna "LD_LIBRARY_PATH" zawiera "/img/lib/x86_64-linux-gnu"

  Scenariusz: Serwer PulseAudio gra do FIFO czytanego przez AudioTrack
    Zakładając katalog usr/lib w imagefs zawiera "pulse-17.0+dfsg1,x86_64-linux-gnu"
    Kiedy buduję polecenie serwera PulseAudio dla "/img"
    Wtedy katalog modułów PulseAudio to "/img/usr/lib/pulse-17.0+dfsg1/modules"
    Oraz polecenie PulseAudio zaczyna się od "/img/usr/bin/pulseaudio"
    Oraz polecenie PulseAudio zawiera "module-pipe-sink file=/img/tmp/audio.fifo format=s16le rate=48000 channels=2 sink_name=android"
    Oraz polecenie PulseAudio zawiera "module-native-protocol-unix socket=/img/tmp/pulse.sock auth-anonymous=1"

  Scenariusz: Stary imagefs bez PulseAudio
    Zakładając katalog usr/lib w imagefs zawiera "x86_64-linux-gnu"
    Kiedy buduję polecenie serwera PulseAudio dla "/img"
    Wtedy nie ma katalogu modułów PulseAudio
