package pl.heroicbass.launcher.core.runtime

/** Dane o systemie – w aplikacji z Androida, w testach podstawiane. */
interface SystemProbe {
    val supportedAbis: List<String>
    val sdkInt: Int
    val targetSdk: Int
    val isSystemApp: Boolean
    val osName: String
    fun canAccess(path: String): Boolean
    fun isPackageInstalled(pkg: String): Boolean
    fun imageFsInstalled(): Boolean
    /** Czy plik istnieje (bez wymagania zapisu) – do sprawdzenia /lib64 z Bass OS. */
    fun exists(path: String): Boolean = false
    /** Czy imagefs ma serwer PulseAudio (od imagefs 0.8). */
    fun pulseAudioInstalled(): Boolean = false
}

enum class CheckStatus { OK, WARNING, ERROR }

data class Check(val id: String, val title: String, val status: CheckStatus, val message: String)

object SystemDiagnostics {
    const val GPU_RENDER_NODE = "/dev/dri/renderD128"
    const val TERMUX_X11_PACKAGE = "com.termux.x11"
    /** Interpreter ELF, którego oczekują zwykłe buildy Wine/Proton dla Linuksa. */
    const val SYSTEM_LOADER = "/lib64/ld-linux-x86-64.so.2"

    fun run(p: SystemProbe, backend: DisplayBackend = DisplayBackend.TERMUX_X11): List<Check> = buildList {
        val primary = p.supportedAbis.firstOrNull() ?: "?"
        add(
            if (primary == "x86_64") Check("cpu", "Procesor", CheckStatus.OK, "x86_64 – gry działają bez emulacji CPU")
            else Check("cpu", "Procesor", CheckStatus.ERROR,
                "Architektura $primary nie jest obsługiwana. Ta aplikacja jest dla Bass OS na komputerach x86_64.")
        )

        add(
            if (p.targetSdk <= 28 || p.isSystemApp) Check("exec", "Uruchamianie Wine", CheckStatus.OK, "Można uruchamiać pliki z imagefs")
            else Check("exec", "Uruchamianie Wine", CheckStatus.ERROR,
                "targetSdk ${p.targetSdk} blokuje execve() z danych aplikacji. Ustaw targetSdk 28 albo wbuduj aplikację w obraz Bass OS.")
        )

        add(
            if (p.canAccess(GPU_RENDER_NODE)) Check("gpu", "Karta graficzna", CheckStatus.OK, "Dostęp do $GPU_RENDER_NODE (Vulkan przez Mesa)")
            else Check("gpu", "Karta graficzna", CheckStatus.WARNING,
                "Brak dostępu do $GPU_RENDER_NODE – zostaje render programowy (llvmpipe), gry 3D będą bardzo wolne. " +
                    "Dodaj regułę SELinux z katalogu bass-os/sepolicy.")
        )

        add(
            if (p.imageFsInstalled()) Check("imagefs", "Środowisko Wine", CheckStatus.OK, "imagefs zainstalowany")
            else Check("imagefs", "Środowisko Wine", CheckStatus.WARNING, "Pobierz środowisko Wine w Ustawieniach")
        )

        add(
            when {
                p.exists(SYSTEM_LOADER) -> Check("loader", "Pobierane wersje Wine", CheckStatus.OK,
                    "Bass OS ma $SYSTEM_LOADER – pobrane wersje Wine działają bez zmian")
                p.imageFsInstalled() -> Check("loader", "Pobierane wersje Wine", CheckStatus.OK,
                    "Pobrane wersje Wine (GE-Proton, Kron4ek…) dostają przy instalacji loader z imagefs")
                else -> Check("loader", "Pobierane wersje Wine", CheckStatus.WARNING,
                    "Najpierw pobierz środowisko Wine (imagefs) – pobrane wersje Wine korzystają z jego loadera, " +
                        "bo Android nie ma $SYSTEM_LOADER")
            }
        )

        add(
            if (p.pulseAudioInstalled()) Check("audio", "Dźwięk", CheckStatus.OK, "PulseAudio z imagefs → AudioTrack")
            else Check("audio", "Dźwięk", CheckStatus.WARNING,
                "Brak PulseAudio w imagefs – gry będą bez dźwięku. Pobierz imagefs 0.8 lub nowszy.")
        )

        when (backend) {
            DisplayBackend.TERMUX_X11 -> add(
                if (p.isPackageInstalled(TERMUX_X11_PACKAGE)) Check("display", "Ekran (X11)", CheckStatus.OK, "Termux:X11 zainstalowany")
                else Check("display", "Ekran (X11)", CheckStatus.WARNING, "Zainstaluj Termux:X11, żeby gry miały gdzie się wyświetlić")
            )
            DisplayBackend.BUILTIN_X -> add(
                Check("display", "Ekran (X11)", CheckStatus.WARNING, "Wbudowany serwer X nie jest jeszcze gotowy")
            )
        }
    }

    fun canPlay(checks: List<Check>): Boolean = checks.none { it.status == CheckStatus.ERROR }
}
