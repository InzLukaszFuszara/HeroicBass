package pl.heroicbass.launcher.core.runtime

/** Producent karty graficznej – z /sys/class/drm/renderD128/device/vendor. */
enum class GpuVendor(val pciId: String, val icdPrefix: String?) {
    AMD("0x1002", "radeon"),
    INTEL("0x8086", "intel"),
    NVIDIA("0x10de", "nouveau"),
    UNKNOWN("", null);

    companion object {
        fun fromPciId(id: String?): GpuVendor = entries.firstOrNull { it.pciId.isNotEmpty() && it.pciId.equals(id?.trim(), true) } ?: UNKNOWN
    }
}

/**
 * Zmienne środowiska, dzięki którym programy z imagefs znajdują swoje biblioteki,
 * sterowniki Mesa, czcionki i serwer dźwięku – wszystko pod ścieżką aplikacji
 * zamiast /usr i /etc. Ten sam zestaw ustawia imagefs/smoke-test.sh.
 */
object ImageFsEnv {
    const val MULTIARCH = "x86_64-linux-gnu"

    fun libraryPath(imageFs: String, extra: List<String> = emptyList()): String =
        (extra + listOf(
            "$imageFs/lib/$MULTIARCH",
            "$imageFs/usr/lib/$MULTIARCH",
            "$imageFs/usr/lib/$MULTIARCH/pulseaudio",
            "$imageFs/usr/lib",
        )).distinct().joinToString(":")

    /**
     * Wybór sterowników Vulkana: dla znanej karty tylko jej sterownik (RADV dla AMD),
     * bo loader z kilkoma ICD potrafi wybrać lavapipe. Bez sterownika karty – lavapipe.
     */
    fun selectIcds(icdFiles: List<String>, vendor: GpuVendor): List<String> {
        val sorted = icdFiles.filter { it.endsWith(".json") }.sorted()
        val own = vendor.icdPrefix?.let { p -> sorted.filter { it.substringAfterLast('/').startsWith(p) } }.orEmpty()
        if (own.isNotEmpty()) return own
        val software = sorted.filter { it.substringAfterLast('/').startsWith("lvp") }
        return if (vendor == GpuVendor.UNKNOWN) sorted else software.ifEmpty { sorted }
    }

    fun base(imageFs: String, icdFiles: List<String> = emptyList(), vendor: GpuVendor = GpuVendor.UNKNOWN, pulseServer: String? = null): Map<String, String> =
        buildMap {
            put("FONTCONFIG_PATH", "$imageFs/etc/fonts")
            put("FONTCONFIG_FILE", "$imageFs/etc/fonts/fonts.conf")
            put("GCONV_PATH", "$imageFs/usr/lib/$MULTIARCH/gconv")
            put("LIBGL_DRIVERS_PATH", "$imageFs/usr/lib/$MULTIARCH/dri")
            put("__EGL_VENDOR_LIBRARY_DIRS", "$imageFs/usr/share/glvnd/egl_vendor.d")
            put("SSL_CERT_FILE", "$imageFs/etc/ssl/certs/ca-certificates.crt")
            selectIcds(icdFiles, vendor).takeIf { it.isNotEmpty() }?.let { put("VK_DRIVER_FILES", it.joinToString(":")) }
            pulseServer?.let { put("PULSE_SERVER", it) }
        }
}

/**
 * Serwer PulseAudio z imagefs: gry (przez winepulse) grają do pipe-sink, a aplikacja
 * czyta FIFO i przekazuje próbki do AudioTrack. Format stały: 48 kHz, stereo, s16le.
 */
object PulseAudioSetup {
    const val RATE = 48_000
    const val CHANNELS = 2
    const val SINK = "android"

    data class Paths(val socket: String, val fifo: String, val log: String)

    fun paths(imageFs: String) = Paths("$imageFs/tmp/pulse.sock", "$imageFs/tmp/audio.fifo", "$imageFs/tmp/pulse.log")

    fun serverAddress(imageFs: String) = "unix:${paths(imageFs).socket}"

    /** Katalog modułów zależy od wersji Debiana (np. usr/lib/pulse-17.0+dfsg1/modules). */
    fun modulesDir(imageFs: String, usrLibEntries: List<String>): String? =
        usrLibEntries.filter { it.startsWith("pulse-") }.maxOrNull()?.let { "$imageFs/usr/lib/$it/modules" }

    fun command(imageFs: String, modulesDir: String): List<String> {
        val p = paths(imageFs)
        return listOf(
            "$imageFs/usr/bin/pulseaudio", "-n", "--daemonize=no", "--exit-idle-time=-1", "--disable-shm=yes",
            "--use-pid-file=no", "--dl-search-path=$modulesDir",
            "-L", "module-native-protocol-unix socket=${p.socket} auth-anonymous=1",
            "-L", "module-pipe-sink file=${p.fifo} format=s16le rate=$RATE channels=$CHANNELS sink_name=$SINK",
        )
    }
}
