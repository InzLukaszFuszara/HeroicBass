package pl.heroicbass.launcher.core.runtime.tools

import java.io.File

/*
 * DXVK / VKD3D-Proton / DXVK-NVAPI w prefiksie – jak backend/tools/index.ts w Heroicu:
 *  - narzędzie pobierane raz do katalogu tools/<nazwa>/<wersja>/{x64,x32|x86},
 *  - przy włączeniu: DLL z x64 -> drive_c/windows/system32, z x32/x86 -> syswow64
 *    (w prefiksie 32-bitowym: x32 -> system32), wersja zapisana w <prefiks>/current_<nazwa>,
 *  - przy wyłączeniu: DLL usuwane, Wine wraca do własnych (builtin).
 * Zamiast "wine reg add ... DllOverrides" ustawiamy WINEDLLOVERRIDES przy starcie gry –
 * efekt ten sam, a nie trzeba uruchamiać Wine tylko po to, by zmienić rejestr.
 */

enum class ToolKind(val dirName: String, val label: String, val x32Dir: String) {
    DXVK("dxvk", "DXVK (DirectX 8–11)", "x32"),
    VKD3D("vkd3d", "VKD3D-Proton (DirectX 12)", "x86"),
    DXVK_NVAPI("dxvk-nvapi", "DXVK-NVAPI (DLSS, Reflex – NVIDIA)", "x32"),
}

/** Wersja Vulkana sterownika (z Mesa w imagefs lub z Androida jako podpowiedź). */
data class VulkanVersion(val major: Int, val minor: Int) : Comparable<VulkanVersion> {
    override fun compareTo(other: VulkanVersion) = compareValuesBy(this, other, { it.major }, { it.minor })
    override fun toString() = "$major.$minor"

    companion object {
        /** Format Androida FEATURE_VULKAN_HARDWARE_VERSION: major<<22 | minor<<12 | patch. */
        fun fromAndroid(v: Int): VulkanVersion? = if (v <= 0) null else VulkanVersion(v ushr 22, (v ushr 12) and 0x3FF)
        fun parse(s: String): VulkanVersion? = Regex("^(\\d+)\\.(\\d+)").find(s.trim())?.let {
            VulkanVersion(it.groupValues[1].toInt(), it.groupValues[2].toInt())
        }
    }
}

object ToolReleases {
    private const val DXVK = "https://api.github.com/repos/doitsujin/dxvk/releases"
    private const val VKD3D = "https://api.github.com/repos/Heroic-Games-Launcher/vkd3d-proton/releases"
    private const val NVAPI = "https://api.github.com/repos/jp7677/dxvk-nvapi/releases"

    /**
     * Wybór wydania zależnie od Vulkana – progi jak getDxvkUrl / getVkd3dUrl w Heroicu:
     * DXVK: ≥1.4 najnowszy, ≥1.3 v2.7.1, starsze v1.10.3; VKD3D: ≥1.3 najnowszy, starsze v2.6.
     * Gdy wersja nieznana – najnowsze (Mesa na Bass OS jest zwykle świeża).
     */
    fun url(kind: ToolKind, vulkan: VulkanVersion?): String = when (kind) {
        ToolKind.DXVK -> when {
            vulkan == null || vulkan >= VulkanVersion(1, 4) -> "$DXVK/latest"
            vulkan >= VulkanVersion(1, 3) -> "$DXVK/tags/v2.7.1"
            else -> "$DXVK/tags/v1.10.3"
        }
        ToolKind.VKD3D -> if (vulkan == null || vulkan >= VulkanVersion(1, 3)) "$VKD3D/latest" else "$VKD3D/tags/v2.6"
        ToolKind.DXVK_NVAPI -> "$NVAPI/latest"
    }

    /** Czy Vulkan w ogóle wystarcza (DXVK i VKD3D wymagają co najmniej 1.1). */
    fun supported(vulkan: VulkanVersion?): Boolean = vulkan == null || vulkan >= VulkanVersion(1, 1)
}

object PrefixTools {

    data class InstallResult(val copied: List<String>, val overrides: List<String>)

    /** Katalog zawierający x64 (sam katalog albo jeden poziom niżej). */
    fun findToolRoot(dir: File): File? {
        if (File(dir, "x64").isDirectory) return dir
        return dir.listFiles { f -> f.isDirectory }?.firstOrNull { File(it, "x64").isDirectory }
    }

    fun is64bit(prefix: File) = File(prefix, "drive_c/windows/syswow64").isDirectory
    fun isInitialized(prefix: File) = File(prefix, "drive_c/windows/system32").isDirectory

    fun currentVersion(prefix: File, kind: ToolKind): String? =
        File(prefix, "current_${kind.dirName}").takeIf { it.isFile }?.readLines()?.firstOrNull()

    /** Czy trzeba (ponownie) kopiować – brak w prefiksie albo inna wersja niż pobrana. */
    fun needsInstall(prefix: File, kind: ToolKind, version: String) = currentVersion(prefix, kind) != version

    private fun dlls(dir: File): List<File> =
        dir.listFiles { f -> f.isFile && f.name.endsWith(".dll", ignoreCase = true) }?.sortedBy { it.name } ?: emptyList()

    /** [toolDir]: katalog konkretnej wersji, np. tools/dxvk/dxvk-2.7.1 (zawiera x64 i x32/x86). */
    fun install(prefix: File, kind: ToolKind, toolDir: File, version: String): InstallResult {
        require(isInitialized(prefix)) { "Prefiks Wine nie jest jeszcze utworzony" }
        val x64 = dlls(File(toolDir, "x64"))
        val x32 = dlls(File(toolDir, kind.x32Dir))
        require(x64.isNotEmpty() || x32.isNotEmpty()) { "W ${toolDir.name} nie ma bibliotek DLL" }
        val sys32 = File(prefix, "drive_c/windows/system32")
        val wow = File(prefix, "drive_c/windows/syswow64")
        val copied = mutableListOf<String>()
        if (is64bit(prefix)) {
            x64.forEach { it.copyTo(File(sys32, it.name), overwrite = true); copied += "system32/${it.name}" }
            x32.forEach { it.copyTo(File(wow, it.name), overwrite = true); copied += "syswow64/${it.name}" }
        } else {
            x32.forEach { it.copyTo(File(sys32, it.name), overwrite = true); copied += "system32/${it.name}" }
        }
        File(prefix, "current_${kind.dirName}").writeText(version + "\n")
        return InstallResult(copied, overridesFor(x64 + x32))
    }

    /** Usuwa DLL narzędzia z prefiksu (Heroic: action "restore"). */
    fun remove(prefix: File, kind: ToolKind, toolDir: File): List<String> {
        val names = (dlls(File(toolDir, "x64")) + dlls(File(toolDir, kind.x32Dir))).map { it.name }.toSet()
        val removed = mutableListOf<String>()
        listOf("system32", "syswow64").forEach { d ->
            names.forEach { n -> val f = File(prefix, "drive_c/windows/$d/$n"); if (f.delete()) removed += "$d/$n" }
        }
        File(prefix, "current_${kind.dirName}").delete()
        return removed
    }

    /** Nazwy do WINEDLLOVERRIDES (bez .dll, bez powtórzeń). */
    fun overridesFor(files: List<File>): List<String> =
        files.map { it.name.substringBeforeLast('.').lowercase() }.distinct().sorted()

    /**
     * Łączy nadpisania w format WINEDLLOVERRIDES: "a,b=n,b;c=n;…".
     * DXVK-NVAPI wymaga samego "n" (natywny), reszta "n,b".
     */
    fun overridesEnv(byTool: Map<ToolKind, List<String>>, extra: List<String> = emptyList()): String {
        val parts = mutableListOf<String>()
        listOf(ToolKind.DXVK, ToolKind.VKD3D).forEach { k -> byTool[k]?.takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(",") + "=n,b" } }
        byTool[ToolKind.DXVK_NVAPI]?.takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(",") + "=n" }
        return (parts + extra).joinToString(";")
    }
}
