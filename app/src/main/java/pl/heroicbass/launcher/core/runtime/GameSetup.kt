package pl.heroicbass.launcher.core.runtime

import pl.heroicbass.launcher.core.download.epic.EpicLaunch
import pl.heroicbass.launcher.core.download.gog.RedistCommand
import pl.heroicbass.launcher.core.model.Game
import pl.heroicbass.launcher.core.model.Store

/** Krok pierwszego uruchomienia gry – program Windows uruchamiany w prefiksie i czekający na koniec. */
data class SetupStep(val label: String, val argv: List<String>, val workDir: String)

/**
 * Pierwsze uruchomienie (odpowiednik setup.ts w Heroicu):
 *  - GOG: instalatory redist (DirectX, VC++…) ze wspólnego katalogu redist,
 *  - Epic: "prerequisite" z manifestu (np. UE4PrereqSetup_x64.exe /quiet).
 * Po udanym przejściu gra dostaje setupDone=true i kroki się nie powtarzają.
 */
object GameSetup {
    fun steps(game: Game, redistCommands: List<RedistCommand> = emptyList(), redistDir: String = ""): List<SetupStep> {
        if (game.setupDone || !game.installed) return emptyList()
        val install = game.installPath ?: return emptyList()
        return when (game.store) {
            Store.GOG -> redistCommands.map { SetupStep("Instalacja: ${it.name}", it.argv, redistDir.ifBlank { install }) }
            Store.EPIC -> {
                val p = game.prerequisite ?: return emptyList()
                if (p.path.isBlank()) return emptyList()
                val exe = "$install/${p.path.replace('\\', '/').trimStart('/')}"
                listOf(SetupStep("Instalacja: ${p.name.ifBlank { "wymagania gry" }}", listOf(exe) + EpicLaunch.splitArgs(p.args), exe.substringBeforeLast('/')))
            }
            else -> emptyList()
        }
    }
}
