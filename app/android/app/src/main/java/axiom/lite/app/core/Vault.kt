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
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The secret of this phone, locked by a key that lives in the Android Keystore and opens only after the fingerprint (or the phone's PIN); and a second key that
 * signs "he opened the app" for the server, usable only for a moment after his finger. A third one signs the cards he says yes to: one signature for one touch of a strong
 * biometric, never the PIN, and void for ever as soon as another finger is saved on the phone. No key can leave the phone. Nothing here is our own cryptography.
 */
object Vault {
    private const val A = "axiom-phone-a"
    private const val B = "axiom-phone-b"
    private const val AES = "AES/GCM/NoPadding"
    private const val AFTER_FINGER_S = 30
    private const val ACT = "axiom-act"

    /** The secret while the app is open; gone when the app locks or ends. */
    @Volatile
    var secret: String? = null

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** Two names in turn: a connection that is broken off never harms the one that works. */
    private fun next() = if (Store.text("key") == A) B else A
    private fun signer(name: String) = "$name-open"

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

    /** The public half of a new signing key for this connection, as the server wants it; "" when this phone cannot make one (then openings are not proven). */
    fun newSigner(): String = try {
        val spec = KeyGenParameterSpec.Builder(signer(next()), KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) {
            spec.setUserAuthenticationParameters(AFTER_FINGER_S, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        } else {
            @Suppress("DEPRECATION")
            spec.setUserAuthenticationValidityDurationSeconds(AFTER_FINGER_S)
        }
        val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
            initialize(spec.build())
            generateKeyPair()
        }
        Base64.encodeToString(pair.public.encoded, WEB)
    } catch (_: Exception) {
        ""
    }

    private const val WEB = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP

    /** Signs with that key; only within a moment after his finger, otherwise Android refuses. */
    fun sign(text: String): String {
        val key = store().getKey(signer(Store.text("key") ?: A), null) as? PrivateKey ?: error("this phone has no key for it")
        val s = Signature.getInstance("SHA256withECDSA").run {
            initSign(key)
            update(text.toByteArray())
            sign()
        }
        return Base64.encodeToString(s, WEB)
    }

    // ================================================================================ the key for acting
    /** Has this phone a biometric that Android calls strong, and is one saved? */
    fun canAct(): Boolean = newKey("$ACT-try") != null && runCatching { store().deleteEntry("$ACT-try") }.isSuccess

    /** A new key; the one before is gone with it. Its public half as the server wants it, or null when this phone has no strong biometric. */
    fun newActKey(): String? = newKey(ACT)

    private fun newKey(name: String): String? = try {
        val spec = KeyGenParameterSpec.Builder(name, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)      // (before 30 a key for each single use takes only biometrics anyway)
        val pair = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
            initialize(spec.build())
            generateKeyPair()
        }
        if (inHardware(pair.private)) Base64.encodeToString(pair.public.encoded, WEB) else {
            store().deleteEntry(name)
            null
        }
    } catch (_: Exception) {
        null
    }

    /** Does this key really lie in the phone's secure hardware? One that lies in software only is not used for acting. */
    private fun inHardware(k: PrivateKey): Boolean {
        val i = java.security.KeyFactory.getInstance(k.algorithm, "AndroidKeyStore").getKeySpec(k, android.security.keystore.KeyInfo::class.java)
        if (Build.VERSION.SDK_INT >= 31) {
            return i.securityLevel == KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT || i.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX ||
                i.securityLevel == KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE
        }
        @Suppress("DEPRECATION")
        return i.isInsideSecureHardware
    }

    /** The whole SHA-256 of this phone's key for acting, as the server names it. Null: there is no such key. */
    fun actDigest(): String? = try {
        store().getCertificate(ACT)?.publicKey?.encoded?.let { k ->
            java.security.MessageDigest.getInstance("SHA-256").digest(Base64.encodeToString(k, WEB).toByteArray()).joinToString("") { "%02x".format(it) }
        }
    } catch (_: Exception) {
        null
    }

    /** Ready to sign once, after his finger. Null: the key is void (another finger was saved, or none is left) or was never made. */
    fun toAct(): Signature? = try {
        (store().getKey(ACT, null) as? PrivateKey)?.let { k -> Signature.getInstance("SHA256withECDSA").apply { initSign(k) } }
    } catch (_: Exception) {
        runCatching { store().deleteEntry(ACT) }
        null
    }

    fun signed(s: Signature, text: String): String? = try {
        s.update(text.toByteArray())
        Base64.encodeToString(s.sign(), WEB)
    } catch (_: Exception) {
        null
    }

    /** Android's own dialog, for one signature: a strong biometric, no PIN. */
    fun askFinger(a: Activity, title: String, under: String, s: Signature, done: (Signature?, String) -> Unit) {
        val b = BiometricPrompt.Builder(a).setTitle(title).setSubtitle(under).setNegativeButton("Cancel", a.mainExecutor) { _, _ -> done(null, "") }
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        b.build().authenticate(
            BiometricPrompt.CryptoObject(s), CancellationSignal(), a.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = done(r.cryptoObject?.signature, "Android gave no key.")
                override fun onAuthenticationError(code: Int, words: CharSequence?) = done(null, words?.toString() ?: "error $code")
            },
        )
    }

    /** The finger or the PIN: enough to ask, because the yes comes in Telegram. */
    fun askAny(a: Activity, title: String, under: String, done: (Boolean, String) -> Unit) {
        val b = BiometricPrompt.Builder(a).setTitle(title).setSubtitle(under)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            b.setNegativeButton("Cancel", a.mainExecutor) { _, _ -> done(false, "Cancelled.") }
        }
        b.build().authenticate(
            CancellationSignal(), a.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) = done(true, "")
                override fun onAuthenticationError(code: Int, words: CharSequence?) = done(false, words?.toString() ?: "error $code")
            },
        )
    }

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
        if (old != null) {
            runCatching { store().deleteEntry(old) }
            runCatching { store().deleteEntry(signer(old)) }
        }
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
