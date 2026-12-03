# Heroic dla Bass OS – wersja 0.8.0

[![CI](https://github.com/InzLukaszFuszara/HeroicBass/actions/workflows/ci.yml/badge.svg)](https://github.com/InzLukaszFuszara/HeroicBass/actions/workflows/ci.yml)
[![Licencja: GPL-3.0](https://img.shields.io/badge/licencja-GPL--3.0-blue.svg)](LICENSE)

**Pobieranie:** APK z zakładki [Releases](https://github.com/InzLukaszFuszara/HeroicBass/releases)
(wydania) albo z [Actions](https://github.com/InzLukaszFuszara/HeroicBass/actions) (każdy commit, klucz testowy).
Docelowo: Bass OS 14 (Android 14) na komputerach x86_64, aplikacja instalowana jako zwykłe APK.

Nieoficjalny, natywny launcher gier z **Epic Games, GOG i Amazon** dla
[Bass OS](https://github.com/Bliss-Bass/bass-os) (Android na komputerach x86_64),
wzorowany na [Heroic Games Launcher](https://heroicgameslauncher.com).
Heroic działa na Electronie, którego nie ma na Androidzie, więc to osobna aplikacja
w **Kotlinie i Jetpack Compose**. Korzysta z tych samych API sklepów co Legendary i gogdl.

## Nowości w 0.8

- **imagefs budowane w GitHub Actions** (Debian trixie, Mesa z RADV dla AMD, PulseAudio, bash, cabextract, Wine 11.0)
  z testem dymnym (PulseAudio, `wineboot`, `wine cmd`) i publikacją jako wydanie `imagefs-vX.Y.Z`;
  w aplikacji przycisk **Pobierz najnowsze z GitHuba** (suma SHA-256 obowiązkowa).
- **Dźwięk w grach**: PulseAudio z imagefs → pipe-sink → FIFO → `AudioTrack` (48 kHz, stereo).
- **Pobrane wersje Wine bez `/lib64` w systemie**: interpreter ELF zmieniany w miejscu na loader z imagefs
  (`ElfInterpreter.kt`, ten sam algorytm co `imagefs/elfinterp.py`; bez nowych segmentów, których nie znosi wine-preloader).
- Wybór sterownika Vulkana wg karty (`/sys/class/drm/renderD128/device/vendor`: AMD → RADV), zmienne imagefs
  (czcionki, gconv, EGL, sterowniki GL, certyfikaty).
- **Zatrzymaj grę**: `wineserver -k` w prefiksie gry, potem SIGTERM, na końcu SIGKILL; pasek działających gier.
- **Zakładka Logi**: podgląd końca logu, usuwanie, udostępnianie kopii bez sekretów (kod wymiany Epic, tokeny);
  nagłówek logu z poleceniem, wersją Wine, kartą i dźwiękiem; najstarsze logi ponad 50 usuwane.
- **Tokeny szyfrowane** AES-256-GCM kluczem z Android Keystore (jawny plik z 0.7 przepisywany przy pierwszym odczycie),
  kopie zapasowe aplikacji wyłączone.
- Diagnostyka: nowe sprawdzenie dźwięku, sprawdzenie loadera nie wymaga już zmian w obrazie Bass OS.
- Gradle 9.9.3, AGP 9.5.3, Kotlin 2.5.0. Lista testów na sprzęcie: [docs/TEST-0.8.md](docs/TEST-0.8.md).

## Nowości w 0.7

- **Ulubione, ukryte i własne kategorie** (jak w Heroicu): półki „Wszystkie / Ulubione / kategorie / Bez kategorii”,
  zarządzanie kategoriami (dodawanie, zmiana nazwy z zachowaniem gier i kolejności, usuwanie), pokazywanie ukrytych.
  Ustawienia gier, których już nie ma, są czyszczone tylko gdy wszystkie sklepy odpowiedziały.
- **Ostatnio grane i czas gry**: pasek „Ostatnio grane” nad biblioteką, czas gry, liczba sesji i data ostatniej gry,
  sortowanie: alfabetycznie, ostatnio grane, czas gry, zainstalowane najpierw (ulubione zawsze na górze).
- **Tryb konsoli** na telewizor: półki z dużymi okładkami, sterowanie padem (krzyżak, gałka z martwą strefą
  i powtarzaniem, L1/R1 – przewijanie o 5 gier), Y/△ – ulubiona, Start – szczegóły, pilot i klawiatura też działają.
  Wykrywanie pada (Xbox, PS4, PS5, Nintendo, Steam Deck) i opisy przycisków jak na padzie; na Nintendo potwierdzenie
  prawym przyciskiem (można zmienić w Ustawieniach). Skrót **Select + Start** włącza/wyłącza tryb konsoli,
  opcja „Uruchamiaj w trybie konsoli”.

## Nowości w 0.6

- **Zapisy gier w chmurze**
  - *Epic* – jak Legendary: zapis pakowany w manifest + chunki Epic (własny zapis manifestu v18, rolling hash
    CRC-64-ECMA), wysyłanie przez `datastorage…/savesync`, pobieranie najnowszego manifestu, filtry
    `CloudIncludeList`/`CloudExcludeList`, porównanie czasów z tolerancją 60 s.
  - *GOG* – jak gogdl: token klienta gry (`clientId` z manifestu buildu), lokalizacje z `remote-config.gog.com`,
    pliki wysyłane pojedynczo jako gzip do `cloudstorage.gog.com`, klasyfikacja zmian względem ostatniej synchronizacji,
    konflikt rozwiązywany przyciskiem „Wyślij” / „Pobierz”.
  - Ścieżki `{AppData}`, `{UserDir}`, `{UserSavedGames}`, `{InstallDir}`, `{EpicId}` oraz `<?DOCUMENTS?>`, `<?SAVED_GAMES?>`,
    `<?APPLICATION_DATA_LOCAL(_LOW)?>`, `<?APPLICATION_DATA_ROAMING?>`, `<?INSTALL?>` rozwiązywane w prefiksie Wine
    (stały użytkownik `xuser`).
  - Automatycznie: pobranie nowszego zapisu przed grą, wysłanie po jej zamknięciu (przełącznik w grze).
- **Zmienne środowiskowe** gry (pole „NAZWA=wartość”, rozwijanie `$PATH`, ostrzeżenia) i **nakładki** (wrappery) przed Wine.
- **Narzędzia Wine**: winecfg, regedit, explorer, taskmgr, wiersz poleceń, uruchomienie dowolnego `.exe`/`.msi` w prefiksie gry.
- **Winetricks**: pobierany skrypt, szybki wybór popularnych komponentów, lista zainstalowanych.
  Wymaga w imagefs: `bash`, `cabextract`, `unzip`, `curl` lub `wget` (docs/IMAGEFS.md).

## Nowości w 0.5

- **Okno instalacji** (jak DownloadDialog w Heroicu): wybór języka (domyślnie język systemu, potem angielski),
  **DLC GOG** (tylko posiadane – `user/data/games`, każde DLC z własnym `secure_link`), komponenty gier Epic
  (tagi instalacji), katalog instalacji, rozmiar pobierania i na dysku, ostrzeżenie o braku miejsca.
- **Aktualizacje**: „Sprawdź aktualizacje” – Epic jednym zapytaniem o wersje „Live” (jak `get_assets` w Legendary),
  GOG – najnowszy publiczny build. Plakietka „Aktualizacja” na okładce, przycisk „Aktualizuj”.
  Pobierane są tylko zmienione pliki/fragmenty, pliki usunięte w nowej wersji są kasowane.
- **Weryfikacja i naprawa**: indeks plików zapisywany przy instalacji (SHA-1 dla Epic, MD5 pliku lub fragmentów dla GOG);
  raport brakujących i uszkodzonych plików, „Napraw” pobiera tylko je.
- **Import** gry już zainstalowanej (np. skopiowanej z Windowsa): GOG po `goggame-<id>.info`,
  Epic po pliku startowym z manifestu – potem automatyczna weryfikacja.

## Nowości w 0.4

- **Menedżer Wine** (nowa zakładka „Wine”): wersje z GitHuba – GE-Proton, Proton-CachyOS,
  Wine Kron4ek WoW64 (zalecane: bez 32-bitowych bibliotek), Wine Staging WoW64, Wine-Lutris;
  pobieranie z postępem, kontrola SHA-512 (`.sha512sum`), wersja domyślna, usuwanie,
  własne archiwum z adresu. Filtry plików jak `isCompatibleDownload` w Heroicu (tylko x86_64).
- **Wersja Wine dla każdej gry** (ustawienia gry): domyślna / wbudowana w imagefs / dowolna zainstalowana.
- **DXVK, VKD3D-Proton i DXVK-NVAPI w prefiksie**: pobierane raz, kopiowane do `system32`/`syswow64`
  (prefiks 32-bitowy: x32 do `system32`), wersja zapisana w `current_<narzędzie>`, wyłączenie usuwa DLL.
  Wydanie dobierane do wersji Vulkana jak w Heroicu (≥1.4 najnowszy DXVK, 1.3 → 2.7.1, 1.1–1.2 → 1.10.3; VKD3D ≥1.3 najnowszy, starsze → 2.6).
  Zamiast `wine reg add` ustawiamy `WINEDLLOVERRIDES` przy starcie.
- **Automatyczne tworzenie prefiksu** (`wineboot --init`) przed pierwszym uruchomieniem.
- **Bezpieczne rozpakowywanie** `.tar.gz`/`.tar.xz` (prawa wykonywania, dowiązania, ochrona przed wyjściem poza katalog).
- **Integracja z Bass OS**: `bass-os/BoardConfig-heroicbass.mk` dodaje dowiązanie `/lib64` → glibc z imagefs,
  dzięki czemu zwykłe buildy Wine/Proton dla Linuksa działają bez przerabiania. Diagnostyka pokazuje, czy jest.

## Nowości w 0.3

- **Pobieranie gier z Epic**: binarny manifest Epic w wersjach do 24 (w tym **szyfrowany AES-GCM**),
  chunki zlib/AES, składanie plików z kontrolą SHA-1, cache współdzielonych chunków, wznawianie,
  tagi instalacji (selektywne pobieranie). Format przeniesiony z Legendary (`models/manifest.py`, `chunk.py`).
- **Uruchamianie gier Epic**: jednorazowy kod wymiany (`-AUTH_PASSWORD`), `-epicapp`, `-epicuserid`,
  `-epiclocale`, `-epicsandboxid`, parametry z manifestu; bez sieci – tryb offline.
- **Pakiety redystrybuowalne GOG** (DirectX, Visual C++, PhysX…): repozytorium `dependencies/repository`,
  podział na wspólne (`__redist`) i kopiowane do gry, pobieranie przez `open_link`.
- **Pierwsze uruchomienie**: instalacja redist (GOG) i wymagań z manifestu (Epic, np. UE4PrereqSetup)
  w prefiksie Wine, wykonywana raz.

## Co działa

| Obszar | Stan |
|---|---|
| Wspólna biblioteka (scalanie, sortowanie po polsku, filtry, wyszukiwanie bez ogonków) | ✅ |
| Logowanie Epic i GOG bez WebView (wklejenie kodu / adresu) | ✅ |
| Biblioteka Epic (library-service + catalog) i GOG (getFilteredProducts) | ✅ |
| Kolejka pobierania (jedna gra naraz, wstrzymaj/wznów/anuluj, usługa w tle) | ✅ |
| **Pobieranie gier z GOG** (content-system v2: buildy → depoty → fragmenty zlib, MD5, wznawianie) | ✅ |
| Wykrywanie pliku .exe z `goggame-*.info` | ✅ |
| Ustawienia gry: DXVK, VKD3D-Proton, esync, licznik FPS, wirtualny pulpit, parametry | ✅ |
| Budowanie polecenia Wine i uruchamianie procesu z logiem | ✅ |
| Diagnostyka: CPU x86_64, execve (targetSdk), GPU `/dev/dri`, imagefs, Termux:X11 | ✅ |
| Instalator imagefs (tar.xz + SHA-256, ochrona przed path traversal) | ✅ |
| **Pobieranie i uruchamianie gier z Epic** (manifest v≤24, szyfrowanie, kod wymiany) | ✅ |
| **Redist GOG + pierwsze uruchomienie** (DirectX, VC++, prereq Epic) | ✅ |
| **Okno instalacji** (język, DLC GOG, komponenty Epic, katalog, rozmiary) | ✅ |
| **Aktualizacje, weryfikacja i naprawa, import gier** | ✅ |
| DLC gier Epic (osobne aplikacje) | ⏳ TODO |
| Token własności Epic (`-epicovt`, nieliczne gry) | ⏳ TODO |
| Stary format manifestu Epic w JSON (bardzo stare gry) | ⏳ TODO |
| Amazon Games (Nile, rejestracja urządzenia PKCE) | ⏳ TODO |
| **Menedżer Wine** (GE-Proton, Proton-CachyOS, Kron4ek, Lutris; wersja na grę) | ✅ |
| **DXVK / VKD3D-Proton / DXVK-NVAPI w prefiksie** (dobór do Vulkana) | ✅ |
| **Kategorie, ulubione, ukryte, ostatnio grane, czas gry** | ✅ |
| **Tryb konsoli z obsługą pada** | ✅ |
| Wbudowany serwer X (na razie Termux:X11) | ⏳ TODO |
| **Zapisy w chmurze Epic i GOG** (automatycznie przy starcie/zamknięciu gry) | ✅ |
| **Zmienne środowiskowe, nakładki, winetricks, winecfg/regedit/.exe** | ✅ |

## Architektura

```
core/        czysty Kotlin bez Androida – testowany BDD
  model/       Game, Store, GameConfig, AuthTokens
  library/     scalanie i filtrowanie biblioteki
  auth/        odczyt kodów logowania Epic/GOG
  download/    kolejka pobierania + gog/ (manifesty v2, składanie fragmentów)
  runtime/     LaunchCommandBuilder (Wine), SystemDiagnostics
data/        klienci sklepów (OkHttp), GogDownloader, magazyn JSON
android/     AppContainer, DownloadService, GameLauncher, ImageFsInstaller
ui/          Compose: Biblioteka, Pobieranie, Konta, Ustawienia (NavigationRail pod PC)
bass-os/     szkic wbudowania w obraz: Android.bp, privapp-permissions, SELinux
docs/        IMAGEFS.md – jak zbudować środowisko Wine
```

### Dlaczego targetSdk 28
Od targetSdk 29 Android blokuje `execve()` plików z katalogu danych aplikacji,
a Wine z imagefs musi się stamtąd uruchamiać (Winlator robi tak samo).
Po wbudowaniu w obraz Bass OS jako aplikacja systemowa z własną domeną SELinux
(`bass-os/sepolicy`) to ograniczenie da się obejść.

### Pobrane wersje Wine a Android
Zwykłe buildy Wine/Proton dla Linuksa oczekują interpretera `/lib64/ld-linux-x86-64.so.2`.
Na Androidzie go nie ma, więc od 0.8 aplikacja przy instalacji wpisuje w programy Wine ścieżkę loadera
z imagefs (zmiana w miejscu, `docs/IMAGEFS.md`). Dowiązanie `/lib64` w obrazie Bass OS
(`bass-os/BoardConfig-heroicbass.mk`) nie jest już potrzebne, ale nadal działa.

### GPU
Zwykła aplikacja nie ma dostępu do `/dev/dri/renderD128`, więc zostaje llvmpipe.
Szkic reguł w `bass-os/sepolicy/heroicbass.te` daje dostęp do Vulkana przez Mesa
(Intel ANV, AMD RADV). Reguły trzeba sprawdzić na konkretnym buildzie (`audit2allow`).

## Budowanie

```bash
echo "sdk.dir=/ścieżka/do/android-sdk" > local.properties
./gradlew testDebugUnitTest      # testy BDD (Cucumber, po polsku)
./gradlew assembleRelease        # app/build/outputs/apk/release/app-release.apk
```

Raport testów: `app/build/reports/cucumber/raport.html`.

GitHub Actions uruchamia testy i buduje APK przy każdym pushu; tag `vX.Y.Z` publikuje wydanie
podpisane stałym kluczem – szczegóły i konfiguracja sekretów: [docs/RELEASES.md](docs/RELEASES.md).

## Testy BDD

`app/src/test/resources/features/` – 23 funkcje, 198 scenariuszy w języku polskim:
biblioteka, logowanie, kolejka pobierania, pobieranie GOG, redist GOG, manifest Epic (v18/21/22/24), uruchamianie Epic, pierwsze uruchomienie, menedżer Wine, DXVK/VKD3D w prefiksie, rozpakowywanie archiwów, okno instalacji, aktualizacje, weryfikacja, import, zapisy Epic i GOG, zmienne/nakładki/winetricks, kategorie, czas gry, tryb konsoli, uruchamianie, diagnostyka.
Manifesty i chunki testowe generuje `EpicFixtures.kt` – zapis w tym samym układzie co `Manifest.write()` w Legendary; ścieżki chunków na CDN sprawdzone na wartościach policzonych niezależnie.

## Pierwsze uruchomienie

1. Zainstaluj APK na Bass OS oraz aplikację **Termux:X11**.
2. **Ustawienia** → wklej adres `imagefs.tar.xz` (patrz `docs/IMAGEFS.md`) → Pobierz.
3. **Konta** → zaloguj się do GOG i/lub Epic.
4. **Biblioteka** → odśwież → wybierz grę GOG lub Epic → Zainstaluj → Graj
   (pierwsze uruchomienie zainstaluje DirectX/VC++ w prefiksie – to może potrwać kilka minut).

## Licencja
GPL-3.0 (plik [LICENSE](LICENSE)), tak jak Heroic, Legendary i gogdl, z których pochodzą endpointy i publiczne identyfikatory klientów.
Projekt nie jest powiązany z zespołem Heroic Games Launcher, Epic Games, GOG ani Amazon.
