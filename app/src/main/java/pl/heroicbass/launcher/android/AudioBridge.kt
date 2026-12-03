package pl.heroicbass.launcher.android

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.system.Os
import pl.heroicbass.launcher.core.runtime.ImageFsEnv
import pl.heroicbass.launcher.core.runtime.PulseAudioSetup
import java.io.File
import java.io.FileInputStream
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties

/**
 * Most dźwięku: PulseAudio z imagefs pisze PCM (48 kHz, stereo, s16le) do FIFO,
 * a ten wątek czyta FIFO i gra przez AudioTrack. Działa, dopóki gra jest uruchomiona.
 */
class AudioBridge(private val imageFs: String, private val logDir: File) {
    @Volatile private var running = false
    private var pulse: Process? = null
    private var reader: Thread? = null

    val isRunning get() = running

    /** Zwraca adres serwera (PULSE_SERVER) albo null, gdy imagefs nie ma PulseAudio. */
    @Synchronized fun start(): String? {
        if (running) return PulseAudioSetup.serverAddress(imageFs)
        val usrLib = File(imageFs, "usr/lib").list()?.toList() ?: return null
        val modules = PulseAudioSetup.modulesDir(imageFs, usrLib) ?: return null
        if (!File(imageFs, "usr/bin/pulseaudio").exists()) return null
        val p = PulseAudioSetup.paths(imageFs)
        File(p.socket).delete()
        File(p.fifo).apply { delete(); parentFile?.mkdirs() }
        Os.mkfifo(p.fifo, "600".toInt(8))

        running = true
        // czytelnik FIFO musi istnieć przed startem pipe-sink, inaczej PulseAudio zablokuje się na open()
        reader = Thread({ pump(File(p.fifo)) }, "audio-bridge").apply { isDaemon = true; start() }
        pulse = ProcessBuilder(PulseAudioSetup.command(imageFs, modules))
            .redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.to(File(logDir.apply { mkdirs() }, "pulseaudio.log")))
            .apply {
                // moduły mają RUNPATH /usr/lib/pulse-*/modules (libprotocol-native.so itd.)
                environment()["LD_LIBRARY_PATH"] = ImageFsEnv.libraryPath(imageFs, listOf(modules))
                environment()["HOME"] = "$imageFs/home/xuser"
                environment()["TMPDIR"] = "$imageFs/tmp"
                environment()["XDG_RUNTIME_DIR"] = "$imageFs/tmp"
            }
            .start()
        // czekamy na gniazdo serwera (do 3 s)
        repeat(30) { if (File(p.socket).exists()) return PulseAudioSetup.serverAddress(imageFs); Thread.sleep(100) }
        return if (pulse?.isAlive == true) PulseAudioSetup.serverAddress(imageFs) else { stop(); null }
    }

    @Synchronized fun stop() {
        running = false
        pulse?.destroy(); pulse = null
        // odblokowanie czytelnika czekającego na open()/read()
        // (O_NONBLOCK – bez czytelnika open() zwróci ENXIO zamiast zawiesić wątek)
        runCatching {
            Os.close(Os.open(PulseAudioSetup.paths(imageFs).fifo, android.system.OsConstants.O_WRONLY or android.system.OsConstants.O_NONBLOCK, 0))
        }
        reader?.join(1000); reader = null
    }

    private fun pump(fifo: File) {
        val minBuf = AudioTrack.getMinBufferSize(PulseAudioSetup.RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(PulseAudioSetup.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(minBuf * 2)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        try {
            track.play()
            val buf = ByteArray(minBuf)
            while (running) {
                FileInputStream(fifo).use { input ->
                    while (running) {
                        val n = input.read(buf)
                        if (n < 0) break // PulseAudio zamknął FIFO – otwieramy ponownie
                        if (n > 0) track.write(buf, 0, n and 3.inv())
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            runCatching { track.stop() }; track.release()
        }
    }
}

/** Klucz AES-256 w Android Keystore do szyfrowania tokenów. */
object KeystoreTokenKey {
    private const val ALIAS = "heroicbass-tokens"

    fun get(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }
}
