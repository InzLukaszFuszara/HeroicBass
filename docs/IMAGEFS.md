# imagefs – środowisko Wine dla Bass OS

Aplikacja nie zawiera Wine w APK. Przy pierwszym uruchomieniu pobiera archiwum imagefs
(**Ustawienia → Pobierz najnowsze z GitHuba**), sprawdza sumę SHA-256 i rozpakowuje je do:

```
/data/data/pl.heroicbass.launcher/files/imagefs
```

Można też podać adres własnego archiwum.

## Dlaczego własny rootfs

Android używa biblioteki C *bionic*, a Wine, Mesa i PulseAudio wymagają *glibc*.
Dlatego, podobnie jak Winlator, wozimy własny minimalny rootfs (Debian trixie).
Na Bass OS (x86_64) **nie potrzeba Box64 ani FEX** – procesor sam wykonuje kod x86_64.

## Zawartość (imagefs 0.8)

| Ścieżka                                   | Zawartość                                                     |
|-------------------------------------------|---------------------------------------------------------------|
| `lib64/ld-linux-x86-64.so.2`              | loader glibc – wpisany jako interpreter we wszystkich programach |
| `usr/lib/x86_64-linux-gnu`                | glibc, libX11, libvulkan, Mesa (RADV, ANV, lavapipe), PulseAudio |
| `usr/share/vulkan/icd.d/`                 | `radeon_icd`, `intel_icd`, `lvp_icd` (aplikacja wybiera ICD wg karty) |
| `usr/bin/pulseaudio`, `pactl`, `pacat`    | serwer dźwięku z pipe-sink do FIFO czytanego przez AudioTrack |
| `usr/bin/bash`, `cabextract`, `7z`, `curl` | dla winetricks                                               |
| `usr/bin/vulkaninfo`                      | diagnostyka                                                   |
| `opt/wine`                                | Wine Kron4ek WoW64 (domyślnie 11.0)                           |
| `heroicbass-imagefs.json`                 | manifest: wersja, Debian, Mesa, Wine, data budowy             |

## Budowanie – GitHub Actions

Workflow `.github/workflows/imagefs.yml`:

- **tag `imagefs-vX.Y.Z`** – buduje, testuje i publikuje wydanie z `imagefs-X.Y.Z-x86_64.tar.xz` i `.sha256`;
- **ręcznie** (Actions → imagefs → Run workflow) – z wyborem wersji Wine, wynik jako artefakt;
- **pull request** zmieniający `imagefs/**` – budowa i test bez publikacji.

```bash
git tag imagefs-v0.8.0 && git push origin imagefs-v0.8.0
```

Lokalnie (Linux x86_64, root, `debootstrap`, `patchelf`):

```bash
sudo WINE_VERSION=11.0 imagefs/build.sh out 0.8.0
sudo imagefs/smoke-test.sh out/imagefs-0.8.0-x86_64.tar.xz
```

## Ścieżki wkompilowane w pliki

Interpreter ELF jest zapisany w każdym programie. `fixup.py` zmienia go na loader z imagefs
**w miejscu** (`elfinterp.py`): nowa ścieżka zajmuje miejsce `.interp` i sąsiednich notatek
(build-id, ABI-tag), bez nowych segmentów. `patchelf` jest tylko zapasowy – dokłada segment
PT_LOAD, czego nie znosi `wine-preloader` („ELF load command address/offset not properly aligned”).

Ten sam algorytm jest w aplikacji (`ElfInterpreter.kt`): wersje Wine pobierane w Menedżerze Wine
(GE-Proton, Kron4ek, Proton-CachyOS…) dostają loader z imagefs przy instalacji, więc
**Bass OS nie potrzebuje dowiązania `/lib64`**.

Pozostałe ścieżki (biblioteki, sterowniki, czcionki, moduły gconv) aplikacja podaje
w zmiennych środowiska – patrz `ImageFsEnv.kt` i `imagefs/smoke-test.sh`.

## Dźwięk

```
gra (winepulse.drv) → PulseAudio z imagefs → module-pipe-sink → FIFO tmp/audio.fifo
                                                                    ↓
                                              AudioBridge.kt → AudioTrack (48 kHz, stereo, s16le)
```

Serwer startuje przy uruchomieniu gry (`PULSE_SERVER=unix:…/tmp/pulse.sock`) i kończy się po ostatniej grze.
Log: zakładka **Logi** → `pulseaudio.log`.

## Test dymny w Actions

`smoke-test.sh` rozpakowuje archiwum w ścieżce urządzenia i sprawdza: interpreter programów, bash, cabextract,
patchelf, start PulseAudio i dane w FIFO, `vulkaninfo` (lavapipe), `wine --version`, `wineboot -i`
(prefiks z `kernel32.dll`) oraz `wine cmd /c echo`.
