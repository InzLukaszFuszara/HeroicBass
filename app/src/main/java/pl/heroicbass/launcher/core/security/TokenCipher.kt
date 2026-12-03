package pl.heroicbass.launcher.core.security

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Szyfrowanie pliku z tokenami sklepów. */
interface TokenCipher {
    fun encrypt(plain: String): String
    fun decrypt(stored: String): String
    /** Czy zapis jest już zaszyfrowany (stary, jawny plik JSON trzeba przepisać). */
    fun isEncrypted(stored: String): Boolean = stored.startsWith(AesGcmTokenCipher.MAGIC)
}

/** Bez szyfrowania – testy i awaryjnie, gdy Keystore nie działa. */
object PlainTokenCipher : TokenCipher {
    override fun encrypt(plain: String) = plain
    override fun decrypt(stored: String) = stored
    override fun isEncrypted(stored: String) = true
}

/**
 * AES-256-GCM. Klucz w aplikacji pochodzi z Android Keystore (nie da się go wyjąć
 * z urządzenia, kopia zapasowa pliku bez klucza jest bezużyteczna).
 * Zapis: "HBENC1:" + Base64(IV 12 B + szyfrogram z tagiem 16 B).
 */
class AesGcmTokenCipher(private val key: () -> SecretKey, private val random: SecureRandom = SecureRandom()) : TokenCipher {
    override fun encrypt(plain: String): String {
        val c = Cipher.getInstance(TRANSFORMATION)
        // Keystore sam losuje IV (losowanie po stronie aplikacji bywa zabronione), dlatego bierzemy c.iv
        runCatching { c.init(Cipher.ENCRYPT_MODE, key()) }.getOrElse {
            val iv = ByteArray(IV_BYTES).also(random::nextBytes)
            c.init(Cipher.ENCRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        }
        val iv = c.iv
        require(iv.size == IV_BYTES) { "Nieoczekiwana długość IV: ${iv.size}" }
        return MAGIC + Base64.getEncoder().encodeToString(iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    override fun decrypt(stored: String): String {
        require(stored.startsWith(MAGIC)) { "To nie jest zaszyfrowany zapis tokenów" }
        val raw = Base64.getDecoder().decode(stored.removePrefix(MAGIC).trim())
        require(raw.size > IV_BYTES) { "Uszkodzony zapis tokenów" }
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, raw.copyOfRange(0, IV_BYTES)))
        return c.doFinal(raw, IV_BYTES, raw.size - IV_BYTES).toString(Charsets.UTF_8)
    }

    companion object {
        const val MAGIC = "HBENC1:"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
