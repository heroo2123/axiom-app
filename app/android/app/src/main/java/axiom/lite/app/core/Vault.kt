package axiom.lite.app.core

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The secret of this phone, locked by a key that lives in the Android Keystore and opens only after the fingerprint (or the phone's PIN).
 * Nothing here is our own cryptography: AES-GCM and the key are the system's, the dialog is Android's (it knows where the sensor is).
 */
object Vault {
    private const val A = "axiom-phone-a"
    private const val B = "axiom-phone-b"
    private const val AES = "AES/GCM/NoPadding"

    /** The secret while the app is open; gone when the app locks or ends. */
    @Volatile
    var secret: String? = null

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** Two names in turn: a connection that is broken off never harms the one that works. */
    private fun next() = if (Store.text("key") == A) B else A

    private fun fresh(name: String): SecretKey {
        val spec = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) {
            spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(spec.build())
            generateKey()
        }
    }

    /** A new key for a new connection. Fails when the phone has no screen lock. */
    fun toSeal(): Cipher = Cipher.getInstance(AES).apply { init(Cipher.ENCRYPT_MODE, fresh(next())) }

    /** Null: the key is gone or the fingerprints were changed; the phone must be connected again. */
    fun toOpen(): Cipher? {
        val iv = Store.text("iv") ?: return null
        val key = store().getKey(Store.text("key") ?: A, null) as? SecretKey ?: return null
        return try {
            Cipher.getInstance(AES).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))) }
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        }
    }

    fun seal(c: Cipher, text: String) {
        val b = c.doFinal(text.toByteArray())
        val old = Store.text("key")
        Store.put("key", next())
        Store.put("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
        Store.put("sealed", Base64.encodeToString(b, Base64.NO_WRAP))
        secret = text
        if (old != null) runCatching { store().deleteEntry(old) }
    }

    fun unseal(c: Cipher): Boolean = try {
        secret = String(c.doFinal(Base64.decode(Store.text("sealed"), Base64.NO_WRAP)))
        true
    } catch (_: Exception) {
        false
    }

    /** Android's own dialog. done(cipher, how): the opened cipher, or null with the reason. */
    fun ask(a: Activity, title: String, under: String, c: Cipher, done: (Cipher?, String) -> Unit) {
        val b = BiometricPrompt.Builder(a).setTitle(title).setSubtitle(under)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            b.setNegativeButton("Cancel", a.mainExecutor) { _, _ -> done(null, "cancelled") }
        }
        b.build().authenticate(
            BiometricPrompt.CryptoObject(c),
            CancellationSignal(),
            a.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) {
                    val finger = Build.VERSION.SDK_INT < 30 || r.authenticationType == BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC
                    done(r.cryptoObject?.cipher, if (finger) "finger" else "PIN")
                }

                override fun onAuthenticationError(code: Int, words: CharSequence?) = done(null, words?.toString() ?: "error $code")
            },
        )
    }
}
