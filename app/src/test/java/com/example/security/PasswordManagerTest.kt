package com.example.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PasswordManagerTest {

    private lateinit var context: Context
    private lateinit var passwordManager: PasswordManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        passwordManager = PasswordManager(context)
        passwordManager.clearPasswordForTesting()
    }

    @Test
    fun `stores PBKDF2 hash with random salt and never stores plaintext`() {
        val secret = "FamilyPass#2026"
        val result = passwordManager.setPassword(secret.toCharArray())
        assertTrue(result.isSuccess)
        assertTrue(passwordManager.isPasswordSet())

        val prefs = context.getSharedPreferences("familyblock_auth_lock", Context.MODE_PRIVATE)
        val storedValues = prefs.all.values.joinToString("|")
        assertFalse(storedValues.contains(secret))

        assertTrue(passwordManager.verifyPassword(secret.toCharArray()))
        assertFalse(passwordManager.verifyPassword("WrongPassword".toCharArray()))
    }

    @Test
    fun `generates unique salt per setPassword call`() {
        val secret = "SamePass123"
        val prefs = context.getSharedPreferences("familyblock_auth_lock", Context.MODE_PRIVATE)

        passwordManager.setPassword(secret.toCharArray())
        val salt1 = prefs.getString("pbkdf2_salt", null)
        val hash1 = prefs.getString("pbkdf2_hash", null)

        passwordManager.setPassword(secret.toCharArray())
        val salt2 = prefs.getString("pbkdf2_salt", null)
        val hash2 = prefs.getString("pbkdf2_hash", null)

        assertNotEquals(salt1, salt2)
        assertNotEquals(hash1, hash2)
        assertEquals(PasswordManager.ITERATIONS, prefs.getInt("pbkdf2_iterations", 0))
    }

    @Test
    fun `rejects short passwords under 6 characters`() {
        val result = passwordManager.setPassword("12345".toCharArray())
        assertTrue(result.isFailure)
        assertFalse(passwordManager.isPasswordSet())
    }

    @Test
    fun `stores independent emergency password with unique PBKDF2 hash and salt`() {
        val localSecret = "LocalPass#123"
        val emergencySecret = "ManagerEmergency#999"

        assertTrue(passwordManager.setPassword(localSecret.toCharArray()).isSuccess)
        assertTrue(passwordManager.setEmergencyPassword(emergencySecret.toCharArray()).isSuccess)
        assertTrue(passwordManager.isEmergencyPasswordSet())

        assertTrue(passwordManager.verifyPassword(localSecret.toCharArray()))
        assertFalse(passwordManager.verifyPassword(emergencySecret.toCharArray()))

        assertTrue(passwordManager.verifyEmergencyPassword(emergencySecret.toCharArray()))
        assertFalse(passwordManager.verifyEmergencyPassword(localSecret.toCharArray()))
        assertFalse(passwordManager.verifyEmergencyPassword("WrongEmergency".toCharArray()))

        val prefs = context.getSharedPreferences("familyblock_auth_lock", Context.MODE_PRIVATE)
        val storedValues = prefs.all.values.joinToString("|")
        assertFalse(storedValues.contains(emergencySecret))
        assertNotEquals(
            prefs.getString("pbkdf2_salt", null),
            prefs.getString("emergency_pbkdf2_salt", null),
        )
    }
}
