package com.disastermesh.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.disastermesh.app.BuildConfig
import com.disastermesh.app.crypto.DisasterCrypto
import java.util.UUID

/**
 * Stores device identity, cryptographic key material, authentication tokens, and configurable
 * server base URL using Keystore-backed EncryptedSharedPreferences.
 */
class SecurePrefs(context: Context) {

    private val prefs: SharedPreferences = createEncryptedPrefs(context)

    private fun createEncryptedPrefs(context: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "disastermesh_secure_prefs",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Exception) {
            // Fallback only if Keystore hardware is unavailable on exotic test devices
            context.getSharedPreferences("disastermesh_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = "dm-${UUID.randomUUID().toString().take(12)}"
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun getDeviceName(): String {
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        return model.ifBlank { "Android Mesh Node" }
    }

    fun getOrCreateDeviceKeyPair(): DisasterCrypto.EcKeyPairEncoded {
        val pub = prefs.getString(KEY_DEVICE_PUB, null)
        val priv = prefs.getString(KEY_DEVICE_PRIV, null)
        if (!pub.isNullOrBlank() && !priv.isNullOrBlank()) {
            return DisasterCrypto.EcKeyPairEncoded(pub, priv)
        }
        val generated = DisasterCrypto.generateEcP256KeyPair()
        prefs.edit()
            .putString(KEY_DEVICE_PUB, generated.publicKeyBase64)
            .putString(KEY_DEVICE_PRIV, generated.privateKeyBase64)
            .apply()
        return generated
    }

    var apiBaseUrl: String
        get() = prefs.getString(KEY_API_BASE_URL, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.API_BASE_URL
        set(value) {
            val normalized = value.trim().trimEnd('/')
            prefs.edit().putString(KEY_API_BASE_URL, normalized).apply()
        }

    var serverPublicKey: String
        get() = prefs.getString(KEY_SERVER_PUB_KEY, null)
            ?.takeIf { it.isNotBlank() }
            ?: BuildConfig.DEFAULT_SERVER_PUBLIC_KEY
        set(value) {
            prefs.edit().putString(KEY_SERVER_PUB_KEY, value.trim()).apply()
        }

    var areaPublicKey: String?
        get() = prefs.getString(KEY_AREA_PUB_KEY, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_AREA_PUB_KEY, value?.trim()).apply()
        }

    var areaPrivateKey: String?
        get() = prefs.getString(KEY_AREA_PRIV_KEY, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_AREA_PRIV_KEY, value?.trim()).apply()
        }

    var deviceToken: String?
        get() = prefs.getString(KEY_DEVICE_TOKEN, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_DEVICE_TOKEN, value).apply()
        }

    var userJwt: String?
        get() = prefs.getString(KEY_USER_JWT, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_USER_JWT, value).apply()
        }

    var userRole: UserRole
        get() = UserRole.fromApi(prefs.getString(KEY_USER_ROLE, UserRole.EMERGENCY_USER.apiValue))
        set(value) {
            prefs.edit().putString(KEY_USER_ROLE, value.apiValue).apply()
        }

    var userName: String?
        get() = prefs.getString(KEY_USER_NAME, null)
        set(value) {
            prefs.edit().putString(KEY_USER_NAME, value).apply()
        }

    var areaCode: String?
        get() = prefs.getString(KEY_AREA_CODE, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_AREA_CODE, value?.trim()?.uppercase()).apply()
        }

    fun clearAdminSession() {
        prefs.edit()
            .remove(KEY_USER_JWT)
            .remove(KEY_USER_NAME)
            .remove(KEY_AREA_PRIV_KEY)
            .putString(KEY_USER_ROLE, UserRole.EMERGENCY_USER.apiValue)
            .apply()
    }

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_DEVICE_PUB = "device_pub_key"
        private const val KEY_DEVICE_PRIV = "device_priv_key"
        private const val KEY_API_BASE_URL = "api_base_url"
        private const val KEY_SERVER_PUB_KEY = "server_pub_key"
        private const val KEY_AREA_PUB_KEY = "area_pub_key"
        private const val KEY_AREA_PRIV_KEY = "area_priv_key"
        private const val KEY_DEVICE_TOKEN = "device_token"
        private const val KEY_USER_JWT = "user_jwt"
        private const val KEY_USER_ROLE = "user_role"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_AREA_CODE = "area_code"
    }
}
