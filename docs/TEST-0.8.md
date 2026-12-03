# Test 0.8 na sprzęcie referencyjnym

Sprzęt: komputer x86_64 z kartą **AMD** (RADV), **Bass OS 14**, aplikacja z APK.
Warunek wydania 0.8: gra GOG z DirectX 11 i darmowa gra Epic działają **z dźwiękiem**.

Wynik każdego punktu: ✅ / ❌ + plik z zakładki **Logi → Udostępnij** (kopie nie zawierają tokenów).

## 1. Instalacja i środowisko

- [ ] APK 0.8.0 instaluje się na Bass OS 14 (aktualizacja z 0.7 zachowuje konta i bibliotekę).
- [ ] Ustawienia → **Pobierz najnowsze z GitHuba** – imagefs pobrane, suma OK, rozpakowane.
- [ ] Diagnostyka: CPU, uruchamianie Wine, GPU (`/dev/dri/renderD128`), imagefs, **loader**, **dźwięk** – OK.
- [ ] Termux:X11 zainstalowany i uruchamia się z aplikacji.

## 2. Logowanie i tokeny

- [ ] Logowanie Epic i GOG działa.
- [ ] Po aktualizacji z 0.7 nadal zalogowany (migracja do zaszyfrowanego pliku).
- [ ] (adb, opcjonalnie) `run-as pl.heroicbass.launcher cat files/data/tokens.json` zaczyna się od `HBENC1:`.

## 3. Gra GOG z DirectX 11

Propozycja: darmowa gra z GOG na DX11 (np. z akcji „GOG Giveaway”) – wpisz tytuł: ____________

- [ ] Instalacja i pierwsze uruchomienie (redist w prefiksie).
- [ ] DXVK włączony, obraz w Termux:X11, licznik FPS (MESA_VK_HUD / DXVK_HUD) pokazuje RADV.
- [ ] **Dźwięk słychać**; brak trzasków przy 60 FPS. Opóźnienie: ______ ms (orientacyjnie).
- [ ] **Zatrzymaj grę** zamyka grę i wszystkie procesy Wine (pasek „Działa” znika).
- [ ] Zapisy w chmurze po wyjściu wysłane.

## 4. Darmowa gra Epic

Tytuł: ____________

- [ ] Instalacja, prereq, uruchomienie z kodem wymiany (gra online/offline).
- [ ] Dźwięk, obraz, zatrzymanie jak wyżej.
- [ ] W logu `-AUTH_PASSWORD=***` (kod wymiany ukryty).

## 5. Wersja Wine z Menedżera Wine

- [ ] Instalacja GE-Proton (najnowszy) – status „Dostosowanie do Androida…”, brak błędu.
- [ ] Gra z punktu 3 uruchomiona na GE-Proton.
- [ ] Wine zainstalowane w 0.7 działa po aktualizacji (poprawka interpretera przy uruchomieniu).

## 6. Logi

- [ ] Zakładka Logi: log gry, log pierwszego uruchomienia, `pulseaudio.log`.
- [ ] Udostępnij → plik trafia do wybranej aplikacji (e-mail, Pliki).

## Znane ograniczenia 0.8

- Obraz tylko przez Termux:X11 (wbudowany serwer X – 0.9).
- Mikrofon w grach – brak (tylko odtwarzanie).
- Dźwięk 48 kHz stereo; wielokanałowy miksowany przez PulseAudio do stereo.
