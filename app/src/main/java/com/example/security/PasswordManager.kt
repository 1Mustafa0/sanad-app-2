package com.example.security

import android.content.Context
import android.os.Build
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Pure JVM-testable PBKDF2 + Salt cryptographic password hashing engine.
 * Never stores or logs plaintext passwords.
 */
object Pbkdf2Hasher {

    const val MIN_PASSWORD_LENGTH = 6
    const val ITERATIONS = 120_000
    const val SALT_BYTES = 16
    const val KEY_LENGTH_BITS = 256
    const val ALGORITHM_SHA256 = "PBKDF2WithHmacSHA256"
    const val ALGORITHM_SHA1 = "PBKDF2WithHmacSHA1"

    private val secureRandom = SecureRandom()

    data class HashedCredential(
        val saltHex: String,
        val hashHex: String,
        val iterations: Int,
        val algorithm: String,
    )

    fun createHash(
        password: CharArray,
        algorithm: String = ALGORITHM_SHA256,
        iterations: Int = ITERATIONS,
    ): HashedCredential {
        require(password.size >= MIN_PASSWORD_LENGTH) {
            "كلمة المرور يجب أن تكون $MIN_PASSWORD_LENGTH أحرف على الأقل"
        }
        return try {
            val salt = ByteArray(SALT_BYTES)
            secureRandom.nextBytes(salt)
            val hash = pbkdf2(password, salt, iterations, KEY_LENGTH_BITS, algorithm)
            HashedCredential(
                saltHex = toHex(salt),
                hashHex = toHex(hash),
                iterations = iterations,
                algorithm = algorithm,
            )
        } finally {
            password.fill('\u0000')
        }
    }

    fun verify(password: CharArray, stored: HashedCredential): Boolean {
        return try {
            val salt = fromHex(stored.saltHex)
            val expectedHash = fromHex(stored.hashHex)
            val actualHash = pbkdf2(
                password = password,
                salt = salt,
                iterations = stored.iterations,
                keyLengthBits = expectedHash.size * 8,
                algorithm = stored.algorithm,
            )
            MessageDigest.isEqual(expectedHash, actualHash)
        } catch (_: Exception) {
            false
        } finally {
            password.fill('\u0000')
        }
    }

    private fun pbkdf2(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBits: Int,
        algorithm: String,
    ): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, keyLengthBits)
        return try {
            val factory = SecretKeyFactory.getInstance(algorithm)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun toHex(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hexDigits = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hexDigits[v ushr 4]
            chars[i * 2 + 1] = hexDigits[v and 0x0F]
        }
        return String(chars)
    }

    private fun fromHex(hex: String): ByteArray {
        require(hex.length % 2 == 0) { "Invalid hex length" }
        return ByteArray(hex.length / 2) { i ->
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            require(hi >= 0 && lo >= 0) { "Invalid hex character" }
            ((hi shl 4) or lo).toByte()
        }
    }
}

/**
 * Manages the protection stop-password using PBKDF2 + random 128-bit cryptographic Salt.
 * Never stores or logs the plaintext password.
 */
class PasswordManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isPasswordSet(): Boolean {
        val salt = prefs.getString(KEY_SALT, null)
        val hash = prefs.getString(KEY_HASH, null)
        return !salt.isNullOrBlank() && !hash.isNullOrBlank()
    }

    fun setPassword(password: CharArray): Result<Unit> {
        if (password.size < MIN_PASSWORD_LENGTH) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException("كلمة المرور يجب أن تكون 6 أحرف على الأقل"))
        }
        return try {
            val credential = Pbkdf2Hasher.createHash(
                password = password,
                algorithm = preferredAlgorithm(),
                iterations = ITERATIONS,
            )
            val saved = prefs.edit()
                .putString(KEY_SALT, credential.saltHex)
                .putString(KEY_HASH, credential.hashHex)
                .putInt(KEY_ITERATIONS, credential.iterations)
                .putString(KEY_ALGORITHM, credential.algorithm)
                .commit()

            if (saved) Result.success(Unit)
            else Result.failure(IllegalStateException("تعذر حفظ بصمة كلمة المرور"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun verifyPassword(password: CharArray): Boolean {
        val saltHex = prefs.getString(KEY_SALT, null) ?: run {
            password.fill('\u0000')
            return false
        }
        val hashHex = prefs.getString(KEY_HASH, null) ?: run {
            password.fill('\u0000')
            return false
        }
        val iterations = prefs.getInt(KEY_ITERATIONS, ITERATIONS)
        val algorithm = prefs.getString(KEY_ALGORITHM, preferredAlgorithm()) ?: preferredAlgorithm()
        return Pbkdf2Hasher.verify(
            password = password,
            stored = Pbkdf2Hasher.HashedCredential(
                saltHex = saltHex,
                hashHex = hashHex,
                iterations = iterations,
                algorithm = algorithm,
            ),
        )
    }

    fun isEmergencyPasswordSet(): Boolean {
        val salt = prefs.getString(KEY_EMERGENCY_SALT, null)
        val hash = prefs.getString(KEY_EMERGENCY_HASH, null)
        return !salt.isNullOrBlank() && !hash.isNullOrBlank()
    }

    fun setEmergencyPassword(password: CharArray): Result<Unit> {
        if (password.size < MIN_PASSWORD_LENGTH) {
            password.fill('\u0000')
            return Result.failure(IllegalArgumentException("كلمة مرور الطوارئ يجب أن تكون 6 أحرف على الأقل"))
        }
        return try {
            val credential = Pbkdf2Hasher.createHash(
                password = password,
                algorithm = preferredAlgorithm(),
                iterations = ITERATIONS,
            )
            val saved = prefs.edit()
                .putString(KEY_EMERGENCY_SALT, credential.saltHex)
                .putString(KEY_EMERGENCY_HASH, credential.hashHex)
                .putInt(KEY_EMERGENCY_ITERATIONS, credential.iterations)
                .putString(KEY_EMERGENCY_ALGORITHM, credential.algorithm)
                .commit()

            if (saved) Result.success(Unit)
            else Result.failure(IllegalStateException("تعذر حفظ بصمة كلمة مرور الطوارئ"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun verifyEmergencyPassword(password: CharArray): Boolean {
        val saltHex = prefs.getString(KEY_EMERGENCY_SALT, null) ?: run {
            password.fill('\u0000')
            return false
        }
        val hashHex = prefs.getString(KEY_EMERGENCY_HASH, null) ?: run {
            password.fill('\u0000')
            return false
        }
        val iterations = prefs.getInt(KEY_EMERGENCY_ITERATIONS, ITERATIONS)
        val algorithm = prefs.getString(KEY_EMERGENCY_ALGORITHM, preferredAlgorithm()) ?: preferredAlgorithm()
        return Pbkdf2Hasher.verify(
            password = password,
            stored = Pbkdf2Hasher.HashedCredential(
                saltHex = saltHex,
                hashHex = hashHex,
                iterations = iterations,
                algorithm = algorithm,
            ),
        )
    }

    fun getMetadataSummary(): PasswordHashMetadata? {
        if (!isPasswordSet()) return null
        return PasswordHashMetadata(
            algorithm = prefs.getString(KEY_ALGORITHM, ALGORITHM_SHA256) ?: ALGORITHM_SHA256,
            iterations = prefs.getInt(KEY_ITERATIONS, ITERATIONS),
            saltBytes = SALT_BYTES,
        )
    }

    fun getEmergencyMetadataSummary(): PasswordHashMetadata? {
        if (!isEmergencyPasswordSet()) return null
        return PasswordHashMetadata(
            algorithm = prefs.getString(KEY_EMERGENCY_ALGORITHM, ALGORITHM_SHA256) ?: ALGORITHM_SHA256,
            iterations = prefs.getInt(KEY_EMERGENCY_ITERATIONS, ITERATIONS),
            saltBytes = SALT_BYTES,
        )
    }

    fun clearPasswordForTesting() {
        prefs.edit().clear().commit()
    }

    private fun preferredAlgorithm(): String {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ALGORITHM_SHA256
        } else {
            ALGORITHM_SHA1
        }
    }

    data class PasswordHashMetadata(
        val algorithm: String,
        val iterations: Int,
        val saltBytes: Int,
    )

    companion object {
        const val MIN_PASSWORD_LENGTH = Pbkdf2Hasher.MIN_PASSWORD_LENGTH
        const val ITERATIONS = Pbkdf2Hasher.ITERATIONS
        const val SALT_BYTES = Pbkdf2Hasher.SALT_BYTES
        const val KEY_LENGTH_BITS = Pbkdf2Hasher.KEY_LENGTH_BITS
        const val ALGORITHM_SHA256 = Pbkdf2Hasher.ALGORITHM_SHA256
        const val ALGORITHM_SHA1 = Pbkdf2Hasher.ALGORITHM_SHA1

        private const val PREFS_NAME = "familyblock_auth_lock"
        private const val KEY_SALT = "pbkdf2_salt"
        private const val KEY_HASH = "pbkdf2_hash"
        private const val KEY_ITERATIONS = "pbkdf2_iterations"
        private const val KEY_ALGORITHM = "pbkdf2_algorithm"
        private const val KEY_EMERGENCY_SALT = "emergency_pbkdf2_salt"
        private const val KEY_EMERGENCY_HASH = "emergency_pbkdf2_hash"
        private const val KEY_EMERGENCY_ITERATIONS = "emergency_pbkdf2_iterations"
        private const val KEY_EMERGENCY_ALGORITHM = "emergency_pbkdf2_algorithm"
    }
}
