package cx.hein.wishlist.core

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Keeps the session token encrypted with a key that never leaves the Android Keystore. */
class TokenStore(private val prefs: SharedPreferences) {
  /** Null when signed out, or when the key is gone (e.g. after moving to a new phone). */
  fun read(): String? = runCatching {
    val stored = Base64.decode(prefs.getString(PREF, null) ?: return null, Base64.NO_WRAP)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, stored, 0, IV_BYTES))
    String(cipher.doFinal(stored, IV_BYTES, stored.size - IV_BYTES))
  }.getOrNull()

  fun write(token: String?) {
    if (token == null) {
      prefs.edit { remove(PREF) }
      return
    }
    // If the keystore is broken the session just isn't kept beyond this run.
    runCatching {
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, key())
      Base64.encodeToString(cipher.iv + cipher.doFinal(token.toByteArray()), Base64.NO_WRAP)
    }.onSuccess { value -> prefs.edit { putString(PREF, value) } }
      .onFailure { prefs.edit { remove(PREF) } }
  }

  private fun key(): SecretKey {
    val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
    (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
      init(spec)
      generateKey()
    }
  }

  private companion object {
    const val PREF = "wishlist.token"
    const val PROVIDER = "AndroidKeyStore"
    const val ALIAS = "wishlist.token"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val IV_BYTES = 12
  }
}
