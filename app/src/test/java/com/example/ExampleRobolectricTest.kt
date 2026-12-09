package com.example

import android.app.Notification
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppRole
import com.example.data.LocalPrefsRepository
import com.example.data.SanadPath
import com.example.remote.CommandExecutionResult
import com.example.remote.PairingStatus
import com.example.remote.RemoteCommand
import com.example.vpn.NotificationHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name and tagline match Sanad branding`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("سَنَد", context.getString(R.string.app_name))
        assertEquals("مش لوحدك في رحلتك", context.getString(R.string.app_tagline))
    }

    @Test
    fun `persistent notification uses discreet wording and discloses status`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val notification = NotificationHelper.buildStatusNotification(
            context = context,
            blockingActive = true,
            remoteControlLinked = true,
            managerName = "صديقي",
        )
        val title = notification.extras.getString(Notification.EXTRA_TITLE) ?: ""
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        assertTrue(title.contains("سَنَد"))
        assertTrue(text.contains("1.1.1.3"))
        assertTrue(text.contains("عن بُعد"))
        assertFalse(title.contains("إباحية"))
        assertFalse(title.contains("إدمان"))
        assertFalse(text.contains("إباحية"))
        assertFalse(text.contains("إدمان"))
    }

    @Test
    fun `onboarding path persists selection and syncs default role`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalPrefsRepository(context)

        repo.setOnboardingPath(SanadPath.RECOVERY_PERSONAL)
        var config = repo.configFlow.first()
        assertTrue(config.onboardingCompleted)
        assertEquals(SanadPath.RECOVERY_PERSONAL, config.sanadPath)
        assertEquals(AppRole.PROTECTED_DEVICE, config.appRole)

        repo.setOnboardingPath(SanadPath.MANAGER_PARTNER)
        config = repo.configFlow.first()
        assertEquals(SanadPath.MANAGER_PARTNER, config.sanadPath)
        assertEquals(AppRole.MANAGER, config.appRole)

        repo.reopenOnboarding()
        config = repo.configFlow.first()
        assertFalse(config.onboardingCompleted)
    }

    @Test
    fun `startup permission refusals persist and can be voluntarily granted later`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalPrefsRepository(context)

        repo.completeOnboardingWithPermissions(
            path = SanadPath.RECOVERY_PERSONAL,
            notificationsRefused = true,
            vpnRefused = true,
            waqfaRefused = true,
            waqfaConsentAccepted = false,
        )
        val refusedConfig = repo.configFlow.first()
        assertTrue(refusedConfig.onboardingCompleted)
        assertTrue(refusedConfig.startupPermissionsReviewed)
        assertTrue(refusedConfig.notificationsRefused)
        assertTrue(refusedConfig.vpnRefused)
        assertTrue(refusedConfig.waqfaRefused)
        assertFalse(refusedConfig.waqfaConsentAccepted)

        repo.clearNotificationsRefusal()
        repo.clearVpnRefusal()
        repo.setWaqfaConsent(true)
        val updatedConfig = repo.configFlow.first()
        assertFalse(updatedConfig.notificationsRefused)
        assertFalse(updatedConfig.vpnRefused)
        assertFalse(updatedConfig.waqfaRefused)
        assertTrue(updatedConfig.waqfaConsentAccepted)
    }

    @Test
    fun `remote enum wire parsers fall back safely on unknown values`() {
        assertEquals(PairingStatus.PENDING, PairingStatus.fromWire("UNKNOWN"))
        assertEquals(RemoteCommand.NONE, RemoteCommand.fromWire("UNKNOWN"))
        assertEquals(CommandExecutionResult.IDLE, CommandExecutionResult.fromWire("UNKNOWN"))
        assertEquals(CommandExecutionResult.APPLIED_ACTIVE, CommandExecutionResult.fromWire("APPLIED_ACTIVE"))
        assertEquals(SanadPath.RECOVERY_PERSONAL, SanadPath.fromWire("UNKNOWN"))
    }
}
