package nl.vanvrouwerff.iptv.data.settings

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Seals a secret so that it can be stored. */
interface SecretBox {
    /** Null when this device can't do it. */
    fun seal(secret: String): String?

    /** Null when the seal can't be opened (any more), for instance because the key is gone. */
    fun open(sealed: String): String?
}

/** Seals with a key that never leaves the Android Keystore; a copy of the app's files is useless without it. */
class KeystoreBox : SecretBox {

    // The keystore is slow and the source is read all the time.
    @Volatile private var last: Pair<String, String>? = null

    @Synchronized
    override fun seal(secret: String): String? =
        trySeal(secret) ?: run {
            // An unusable key stays unusable. What it sealed is lost already, so start afresh.
            runCatching { keystore().deleteEntry(ALIAS) }
            trySeal(secret)
        }

    private fun trySeal(secret: String): String? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key() ?: newKey())
        val sealed = Base64.encodeToString(cipher.iv + cipher.doFinal(secret.toByteArray()), Base64.NO_WRAP)
        // Some boxes have a broken keystore. Better to know now than at the next start.
        check(decrypt(sealed) == secret)
        last = sealed to secret
        sealed
    }.onFailure { Log.w(TAG, "Sealing failed: ${it.javaClass.simpleName}") }.getOrNull()

    @Synchronized
    override fun open(sealed: String): String? {
        last?.let { (from, secret) -> if (from == sealed) return secret }
        repeat(ATTEMPTS) { attempt ->
            runCatching { decrypt(sealed) }
                .onSuccess { secret ->
                    if (secret != null) last = sealed to secret
                    return secret
                }
                // Right after booting the keystore isn't always ready.
                .onFailure {
                    Log.w(TAG, "Opening failed: ${it.javaClass.simpleName}")
                    if (attempt < ATTEMPTS - 1) Thread.sleep(RETRY_MS)
                }
        }
        return null
    }

    private fun decrypt(sealed: String): String? {
        val key = key() ?: return null
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        return String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    }

    private fun keystore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun key(): SecretKey? = keystore().getKey(ALIAS, null) as? SecretKey

    private fun newKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply {
        init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
    }.generateKey()

    private companion object {
        const val TAG = "KeystoreBox"
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "source_login"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val IV_BYTES = 12
        const val ATTEMPTS = 3
        const val RETRY_MS = 150L
    }
}
