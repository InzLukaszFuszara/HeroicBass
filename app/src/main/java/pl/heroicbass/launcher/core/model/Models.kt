package pl.heroicbass.launcher.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class Store(val label: String) {
    EPIC("Epic Games"),
    GOG("GOG"),
    AMAZON("Amazon Games"),
    LOCAL("Lokalne");

    companion object {
        fun fromLabel(label: String): Store =
            entries.firstOrNull { it.label.equals(label, ignoreCase = true) || it.name.equals(label, ignoreCase = true) }
                ?: error("Nieznany sklep: $label")
    }
}

@Serializable
enum class Platform { WINDOWS, LINUX }

@Serializable
data class Prerequisite(val name: String, val path: String, val args: String = "")

@Serializable
data class Game(
    val id: String,
    val store: Store,
    val title: String,
    val developer: String = "",
    val coverUrl: String? = null,
    val installed: Boolean = false,
    val installPath: String? = null,
    /** Ścieżka do .exe względem installPath. */
    val executable: String? = null,
    val sizeBytes: Long = 0,
    val platform: Platform = Platform.WINDOWS,
    /** Epic: namespace z katalogu, potrzebny do pobrania metadanych. */
    val namespace: String? = null,
    /** Epic: identyfikator w katalogu (do API manifestów). */
    val catalogItemId: String? = null,
    /** Parametry wymagane przez sklep (Epic: launchCommand z manifestu). */
    val storeLaunchArgs: String = "",
    /** GOG: identyfikatory pakietów redystrybuowalnych. */
    val dependencies: List<String> = emptyList(),
    /** Epic: instalator wymagań (np. vcredist) z manifestu. */
    val prerequisite: Prerequisite? = null,
    /** Czy pierwsze uruchomienie (redist/prereq) zostało już wykonane. */
    val setupDone: Boolean = false,
    val version: String = "",
    /** GOG: język i DLC wybrane przy instalacji (używane przy aktualizacji). */
    val installLanguage: String? = null,
    val dlcIds: List<String> = emptyList(),
    /** Epic: wybrane komponenty (tagi instalacji); null = wszystkie. */
    val epicTags: List<String>? = null,
    /** Epic: CloudSaveFolder / CloudIncludeList / CloudExcludeList z katalogu. */
    val cloudSaveFolder: String? = null,
    val cloudInclude: List<String>? = null,
    val cloudExclude: List<String>? = null,
    /** GOG: identyfikator i sekret klienta gry (z manifestu buildu) – do chmury zapisów. */
    val gogClientId: String? = null,
    val gogClientSecret: String? = null,
) {
    val key: String get() = "${store.name}:$id"
}

/** Ustawienia uruchamiania pojedynczej gry (odpowiednik "Game settings" w Heroicu). */
@Serializable
data class GameConfig(
    val dxvk: Boolean = true,
    val vkd3d: Boolean = true,
    /** DXVK-NVAPI (DLSS/Reflex) – tylko dla kart NVIDIA. */
    val dxvkNvapi: Boolean = false,
    /** Wersja Wine dla tej gry; null = domyślna z Menedżera Wine. */
    val runnerId: String? = null,
    /** Nakładki uruchamiające grę (np. skrypt), w kolejności. */
    val wrappers: List<pl.heroicbass.launcher.core.runtime.Wrapper> = emptyList(),
    /** Synchronizacja zapisów przed uruchomieniem i po zamknięciu gry. */
    val autoSyncSaves: Boolean = true,
    val esync: Boolean = true,
    val showFpsHud: Boolean = false,
    val virtualDesktop: String? = null, // np. "1920x1080"
    val launchArgs: List<String> = emptyList(),
    val extraEnv: Map<String, String> = emptyMap(),
)

@Serializable
data class AuthTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    /** Czas wygaśnięcia w ms od epoki. */
    val expiresAt: Long = 0,
    val accountId: String? = null,
    val displayName: String? = null,
)
