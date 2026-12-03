# Wydania i podpis APK

## Co robi GitHub Actions

| Workflow | Kiedy | Co powstaje |
|---|---|---|
| `CI` (`.github/workflows/ci.yml`) | każdy push i pull request | testy BDD, raport Cucumber, APK do pobrania z zakładki **Actions** |
| `Wydanie` (`.github/workflows/release.yml`) | push taga `vX.Y.Z` | testy, APK podpisane stałym kluczem, wydanie w **Releases** z `SHA256SUMS` |

APK z `CI` jest podpisane kluczem debug z maszyny GitHuba – nadaje się do testów,
ale kolejne takie APK **nie zainstalują się jako aktualizacja** (inny klucz za każdym razem).
Do wydań służy stały klucz z sekretów repozytorium.

## Jednorazowo: klucz podpisu

Na własnym komputerze (keytool jest w każdym JDK):

```bash
keytool -genkeypair -v -keystore heroicbass-release.jks \
  -alias heroicbass -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 heroicbass-release.jks > heroicbass-release.jks.b64
```

Na GitHubie: **Settings → Secrets and variables → Actions → New repository secret**:

| Sekret | Wartość |
|---|---|
| `HEROICBASS_KEYSTORE_BASE64` | zawartość `heroicbass-release.jks.b64` |
| `HEROICBASS_KEYSTORE_PASSWORD` | hasło magazynu kluczy |
| `HEROICBASS_KEY_ALIAS` | `heroicbass` |
| `HEROICBASS_KEY_PASSWORD` | hasło klucza |

Plik `.jks` przechowuj poza repozytorium i zrób kopię zapasową. **Utrata klucza oznacza,
że nowych wersji nie da się zainstalować na istniejącej** – trzeba odinstalować aplikację.

## Wydanie nowej wersji

1. Podnieś `versionCode` i `versionName` w `app/build.gradle.kts` (np. `0.8.0`).
2. Commit i push.
3. Tag zgodny z `versionName`:

```bash
git tag v0.8.0
git push origin v0.8.0
```

Workflow sprawdzi, czy tag pasuje do `versionName`, i opublikuje wydanie.

## Lokalnie

```bash
./gradlew testDebugUnitTest          # testy BDD
./gradlew assembleRelease            # APK (klucz debug)
HEROICBASS_KEYSTORE=/ścieżka/heroicbass-release.jks \
HEROICBASS_KEYSTORE_PASSWORD=… HEROICBASS_KEY_ALIAS=heroicbass HEROICBASS_KEY_PASSWORD=… \
./gradlew assembleRelease            # APK podpisane kluczem wydań
```
