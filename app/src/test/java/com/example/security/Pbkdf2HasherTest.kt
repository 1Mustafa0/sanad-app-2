package com.example.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Pbkdf2HasherTest {

    @Test
    fun `creates salted PBKDF2WithHmacSHA256 hash and verifies correctly`() {
        val secret = "ParentLock#2026"
        val cred = Pbkdf2Hasher.createHash(secret.toCharArray())

        assertEquals(Pbkdf2Hasher.ALGORITHM_SHA256, cred.algorithm)
        assertEquals(Pbkdf2Hasher.ITERATIONS, cred.iterations)
        assertEquals(Pbkdf2Hasher.SALT_BYTES * 2, cred.saltHex.length)
        assertEquals(Pbkdf2Hasher.KEY_LENGTH_BITS / 4, cred.hashHex.length)
        assertFalse(cred.hashHex.contains(secret))

        assertTrue(Pbkdf2Hasher.verify(secret.toCharArray(), cred))
        assertFalse(Pbkdf2Hasher.verify("WrongPass123".toCharArray(), cred))
    }

    @Test
    fun `different calls generate different salts and hashes for same password`() {
        val cred1 = Pbkdf2Hasher.createHash("SamePassword1".toCharArray())
        val cred2 = Pbkdf2Hasher.createHash("SamePassword1".toCharArray())
        assertNotEquals(cred1.saltHex, cred2.saltHex)
        assertNotEquals(cred1.hashHex, cred2.hashHex)
    }
}
