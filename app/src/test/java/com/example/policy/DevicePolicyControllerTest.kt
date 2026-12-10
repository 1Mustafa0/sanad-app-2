package com.example.policy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Covers only what can be verified without a real Device Owner: the "not owner" paths and the
 * release brute-force lockout. Enforcement of the restrictions themselves can only be verified
 * on a device (see docs/DEVICE_OWNER_SETUP.md). NOT RUN yet: no Android SDK was available.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DevicePolicyControllerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `status reports not device owner with no policy lines`() {
        val status = DevicePolicyController.status(context)
        assertFalse(status.isDeviceOwner)
        assertTrue(status.lines.isEmpty())
        assertFalse(status.fullyActive)
    }

    @Test
    fun `enable lockdown is refused when the app is not device owner`() {
        val result = DevicePolicyController.enableLockdown(context, isEmergencyPasswordSet = true)
        assertTrue(result.isFailure)
        assertFalse(DevicePolicyController.isLockdownRequested(context))
    }

    @Test
    fun `adb command targets this package and the admin receiver`() {
        val command = DevicePolicyController.adbProvisioningCommand(context)
        assertTrue(command.startsWith("adb shell dpm set-device-owner "))
        assertTrue(command.contains(context.packageName))
        assertTrue(command.endsWith("com.example.policy.SanadDeviceAdminReceiver"))
    }

    @Test
    fun `release lockout starts after three wrong tries, doubles, and clears on success`() {
        val now = 1_000_000L
        assertEquals(0L, DevicePolicyController.releaseLockoutRemainingMillis(context, now))

        DevicePolicyController.recordReleaseFailure(context, now)
        DevicePolicyController.recordReleaseFailure(context, now)
        assertEquals(0L, DevicePolicyController.releaseLockoutRemainingMillis(context, now))

        DevicePolicyController.recordReleaseFailure(context, now)
        assertEquals(5 * 60_000L, DevicePolicyController.releaseLockoutRemainingMillis(context, now))

        DevicePolicyController.recordReleaseFailure(context, now)
        assertEquals(10 * 60_000L, DevicePolicyController.releaseLockoutRemainingMillis(context, now))

        val afterWait = now + 10 * 60_000L
        assertEquals(0L, DevicePolicyController.releaseLockoutRemainingMillis(context, afterWait))

        DevicePolicyController.recordReleaseSuccess(context)
        DevicePolicyController.recordReleaseFailure(context, now)
        assertEquals(0L, DevicePolicyController.releaseLockoutRemainingMillis(context, now))
    }
}
