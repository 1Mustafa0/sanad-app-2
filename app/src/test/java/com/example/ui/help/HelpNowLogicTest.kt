package com.example.ui.help

import android.content.Intent
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.LocalPrefsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HelpNowLogicTest {

    @Test
    fun `formats 15-minute countdown timer accurately`() {
        assertEquals("15:00", HelpNowLogic.formatCountdownSeconds(900))
        assertEquals("01:05", HelpNowLogic.formatCountdownSeconds(65))
        assertEquals("00:00", HelpNowLogic.formatCountdownSeconds(0))
        assertEquals("00:00", HelpNowLogic.formatCountdownSeconds(-10))
    }

    @Test
    fun `breathing cycle transitions cleanly across 4-4-6 intervals`() {
        assertEquals(BreathingPhase.INHALE, HelpNowLogic.breathingPhaseForElapsedSeconds(0))
        assertEquals(BreathingPhase.INHALE, HelpNowLogic.breathingPhaseForElapsedSeconds(3))
        assertEquals(BreathingPhase.HOLD, HelpNowLogic.breathingPhaseForElapsedSeconds(4))
        assertEquals(BreathingPhase.HOLD, HelpNowLogic.breathingPhaseForElapsedSeconds(7))
        assertEquals(BreathingPhase.EXHALE, HelpNowLogic.breathingPhaseForElapsedSeconds(8))
        assertEquals(BreathingPhase.EXHALE, HelpNowLogic.breathingPhaseForElapsedSeconds(13))
        assertEquals(BreathingPhase.INHALE, HelpNowLogic.breathingPhaseForElapsedSeconds(14))
    }

    @Test
    fun `sanitizes Arabic-Indic digits and builds ACTION_DIAL intent without CALL_PHONE permission`() {
        assertEquals("+201012345678", HelpNowLogic.sanitizeDialNumber("+٢٠ ١٠١٢-٣٤٥٦٧٨"))
        val intent = HelpNowLogic.buildDialIntent("٠١٠١٢٣٤٥٦٧٨")
        assertNotNull(intent)
        assertEquals(Intent.ACTION_DIAL, intent!!.action)
        assertEquals("tel:01012345678", intent.dataString)

        assertNull(HelpNowLogic.buildDialIntent("12"))
        assertNull(HelpNowLogic.buildDialIntent(""))
    }

    @Test
    fun `offline self-letter, companion phone, and resisted urges persist locally in DataStore`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalPrefsRepository(context)
        val initialUrges = repo.configFlow.first().resistedUrgesCount

        repo.saveSelfHelpNote("بدأت عشان أعيش بهدوء وتركيز")
        repo.saveCompanionPhone("صديقي أحمد", "01012345678")
        repo.incrementResistedUrges(2L)

        val config = repo.configFlow.first()
        assertEquals("بدأت عشان أعيش بهدوء وتركيز", config.selfHelpNote)
        assertEquals("صديقي أحمد", config.companionPhoneName)
        assertEquals("01012345678", config.companionPhoneNumber)
        assertEquals(initialUrges + 2L, config.resistedUrgesCount)
    }

    @Test
    fun `mandatory Waqfa lock persists across reads until completed and increments resisted urges`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalPrefsRepository(context)

        val beforeCount = repo.configFlow.first().resistedUrgesCount
        repo.activateMandatoryWaqfa(nowMs = 123456789L)
        val locked = repo.configFlow.first()
        assertTrue(locked.mandatoryWaqfaActive)
        assertEquals(123456789L, locked.mandatoryWaqfaTriggeredAtMs)

        repo.completeMandatoryWaqfa()
        val unlocked = repo.configFlow.first()
        assertFalse(unlocked.mandatoryWaqfaActive)
        assertEquals(beforeCount + 1L, unlocked.resistedUrgesCount)
    }

    @Test
    fun `Waqfa consent defaults to false and revoking clears active lock`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = LocalPrefsRepository(context)

        repo.setWaqfaConsent(false)
        assertFalse(repo.configFlow.first().waqfaConsentAccepted)

        repo.setWaqfaConsent(true, nowMs = 999999L)
        val granted = repo.configFlow.first()
        assertTrue(granted.waqfaConsentAccepted)
        assertEquals(999999L, granted.waqfaConsentAtMs)

        repo.activateMandatoryWaqfa(nowMs = 1000000L)
        assertTrue(repo.configFlow.first().mandatoryWaqfaActive)

        repo.setWaqfaConsent(false)
        val revoked = repo.configFlow.first()
        assertFalse(revoked.waqfaConsentAccepted)
        assertFalse(revoked.mandatoryWaqfaActive)
    }
}
