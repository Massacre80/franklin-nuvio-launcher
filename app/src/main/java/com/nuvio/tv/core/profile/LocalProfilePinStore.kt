package com.nuvio.tv.core.profile

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/** Seconds to wait after [failures] wrong PINs in a row; 0 lets the next try through at once. */
internal fun pinLockoutSeconds(failures: Int): Int = when {
    failures < 5 -> 0
    failures < 10 -> 30
    failures < 15 -> 60
    else -> 300
}

/**
 * Profile PINs kept on this TV, for when nobody is signed in: the account server, which otherwise
 * keeps and checks them, can't be asked then. Only a salted hash is stored.
 */
@Singleton
class LocalProfilePinStore @Inject constructor(
    @ApplicationContext context: Context
) {
    data class Check(val unlocked: Boolean, val retryAfterSeconds: Int = 0)

    private val preferences = context.getSharedPreferences("profile_local_pins", Context.MODE_PRIVATE)
    private val lock = Any()

    fun hasPin(profileId: Int): Boolean = preferences.contains(pinKey(profileId))

    fun lockedProfiles(): Map<Int, Boolean> = preferences.all.keys
        .filter { it.startsWith(PIN_PREFIX) }
        .mapNotNull { it.removePrefix(PIN_PREFIX).toIntOrNull() }
        .associateWith { true }

    fun set(profileId: Int, pin: String) = synchronized(lock) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val saved = preferences.edit()
            .putString(pinKey(profileId), "${encode(salt)}.${encode(hash(pin, salt))}")
            .remove(failuresKey(profileId))
            .remove(lockedUntilKey(profileId))
            .commit()
        if (!saved) throw IOException("Unable to save profile PIN")
    }

    /** A PIN that can't be read stays locked: a damaged entry must never open the profile. */
    fun check(profileId: Int, pin: String): Check = synchronized(lock) {
        val now = System.currentTimeMillis()
        val failures = preferences.getInt(failuresKey(profileId), 0)
        // Capped at the longest wait, so a clock that was set back can't lock the profile for days.
        val waitMs = (preferences.getLong(lockedUntilKey(profileId), 0L) - now)
            .coerceAtMost(pinLockoutSeconds(Int.MAX_VALUE) * 1000L)
        if (waitMs > 0) return@synchronized Check(false, ((waitMs + 999) / 1000).toInt())

        if (matches(profileId, pin)) {
            preferences.edit().remove(failuresKey(profileId)).remove(lockedUntilKey(profileId)).commit()
            return@synchronized Check(true)
        }
        val wait = pinLockoutSeconds(failures + 1)
        preferences.edit()
            .putInt(failuresKey(profileId), failures + 1)
            .putLong(lockedUntilKey(profileId), if (wait > 0) now + wait * 1000L else 0L)
            .commit()
        Check(false, wait)
    }

    fun remove(profileId: Int) = synchronized(lock) {
        val removed = preferences.edit()
            .remove(pinKey(profileId))
            .remove(failuresKey(profileId))
            .remove(lockedUntilKey(profileId))
            .commit()
        if (!removed) throw IOException("Unable to remove profile PIN")
    }

    fun clearAll() = synchronized(lock) {
        if (!preferences.edit().clear().commit()) throw IOException("Unable to clear profile PINs")
    }

    private fun matches(profileId: Int, pin: String): Boolean = runCatching {
        val (salt, expected) = preferences.getString(pinKey(profileId), null)!!.split('.').map(::decode)
        MessageDigest.isEqual(expected, hash(pin, salt))
    }.getOrDefault(false)

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, 20_000, 256))
            .encoded

    private fun pinKey(profileId: Int) = "$PIN_PREFIX$profileId"
    private fun failuresKey(profileId: Int) = "failures.$profileId"
    private fun lockedUntilKey(profileId: Int) = "locked_until.$profileId"
    private fun encode(value: ByteArray): String = Base64.encodeToString(value, Base64.NO_WRAP)
    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.NO_WRAP)

    private companion object {
        const val PIN_PREFIX = "pin."
    }
}
