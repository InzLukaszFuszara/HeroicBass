package pl.heroicbass.launcher.core.download.gog

import kotlinx.serialization.Serializable
import pl.heroicbass.launcher.core.download.epic.EpicLaunch

/*
 * Pakiety redystrybuowalne GOG (DirectX, VC++, .NET, PhysX…), jak w gogdl
 * (dl/managers/dependencies.py) i Heroicu (storeManagers/gog/setup.ts):
 *  - repozytorium: content-system.gog.com/dependencies/repository?generation=2
 *    -> repository_manifest (JSON zlib) -> lista depotów z dependencyId,
 *  - depot z executable.path zaczynającym się od "__redist" trafia do wspólnego
 *    katalogu redist i jest instalowany w prefiksie Wine przy pierwszym uruchomieniu,
 *  - pozostałe są kopiowane do katalogu gry (gra sama ich używa).
 */

@Serializable
data class GogRedistRepoPointer(val build_id: String = "", val repository_manifest: String)

@Serializable
data class GogRedistExecutable(val path: String = "", val arguments: String = "")

@Serializable
data class GogRedistDepot(
    val dependencyId: String,
    val manifest: String,
    val readableName: String = "",
    val executable: GogRedistExecutable = GogRedistExecutable(),
    val size: Long = 0,
    val compressedSize: Long = 0,
) {
    val isShared: Boolean get() = executable.path.startsWith("__redist")
}

@Serializable
data class GogRedistRepository(val depots: List<GogRedistDepot> = emptyList())

data class RedistCommand(val dependencyId: String, val name: String, val argv: List<String>)

object GogRedist {

    fun parseRepository(data: ByteArray): GogRedistRepository =
        GogManifests.json.decodeFromString(GogRedistRepository.serializer(), GogManifests.decodeMaybeZlib(data))

    /** Depoty potrzebne grze: [shared] – wspólny katalog redist, [inGameDir] – do katalogu gry. */
    data class Split(val shared: List<GogRedistDepot>, val inGameDir: List<GogRedistDepot>, val unknown: List<String>)

    fun split(repo: GogRedistRepository, dependencyIds: Collection<String>): Split {
        val byId = repo.depots.associateBy { it.dependencyId }
        val found = dependencyIds.distinct().mapNotNull { byId[it] }
        return Split(
            shared = found.filter { it.isShared },
            inGameDir = found.filterNot { it.isShared },
            unknown = dependencyIds.distinct().filter { it !in byId },
        )
    }

    /**
     * Polecenia do uruchomienia przez Wine w prefiksie gry (ścieżki Linuksa,
     * Wine sam je przetłumaczy). Kolejność jak w liście zależności gry.
     */
    fun installCommands(repo: GogRedistRepository, dependencyIds: List<String>, redistDir: String): List<RedistCommand> {
        val byId = repo.depots.associateBy { it.dependencyId }
        return dependencyIds.distinct().mapNotNull { id ->
            val d = byId[id] ?: return@mapNotNull null
            if (!d.isShared || d.executable.path.isBlank()) return@mapNotNull null
            val exe = "${redistDir.trimEnd('/')}/${d.executable.path.replace('\\', '/')}"
            var argv = listOf(exe) + EpicLaunch.splitArgs(d.executable.arguments)
            // Tak samo jak Heroic: PhysX Legacy to .msi – instalacja bez pytań przez msiexec.
            if (id == "PHYSXLEGACY") argv = listOf("msiexec", "/i") + argv + "/qb"
            RedistCommand(id, d.readableName.ifBlank { id }, argv)
        }
    }

    /** Zależności z manifestu buildu: lista "dependencies" + pole "redist" w depotach. */
    fun dependenciesOf(manifest: GogBuildManifest): List<String> =
        (manifest.depots.mapNotNull { it.redist } + manifest.dependencies).distinct()
}
