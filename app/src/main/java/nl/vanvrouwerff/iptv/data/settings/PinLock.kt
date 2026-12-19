package nl.vanvrouwerff.iptv.data.settings

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Hashing and lock-out rules for the parental PIN. Pure logic, so it can be unit tested. */
object PinLock {

    const val FREE_ATTEMPTS = 5
    private const val BASE_LOCK_MS = 30_000L
    private const val MAX_LOCK_MS = 15L * 60_000L
    private const val ITERATIONS = 20_000
    private const val KEY_BITS = 256

    /** `salt:hash` in hex. */
    fun hash(pin: String, salt: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }): String =
        "${salt.toHex()}:${derive(pin, salt).toHex()}"

    fun matches(pin: String, stored: String): Boolean {
        val salt = stored.substringBefore(':').fromHex() ?: return false
        val expected = stored.substringAfter(':', "").fromHex() ?: return false
        return MessageDigest.isEqual(expected, derive(pin, salt))
    }

    /** How long entry is blocked after [failures] wrong PINs: 30 s from the fifth, then doubling. */
    fun lockMs(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0L
        val steps = (failures - FREE_ATTEMPTS).coerceAtMost(10)
        return (BASE_LOCK_MS shl steps).coerceAtMost(MAX_LOCK_MS)
    }

    private fun derive(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS))
            .encoded

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.fromHex(): ByteArray? {
        if (isEmpty() || length % 2 != 0) return null
        return runCatching { chunked(2).map { it.toInt(16).toByte() }.toByteArray() }.getOrNull()
    }
}

sealed interface PinResult {
    data object Correct : PinResult
    data class Wrong(val attemptsLeft: Int) : PinResult
    data class Locked(val remainingMs: Long) : PinResult
}
