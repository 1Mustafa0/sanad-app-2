package com.example.ui.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.SanadPath
import com.example.ui.theme.SanadTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `onboarding shows sequential explainer cards then permissions one by one in unified path`() {
        var capturedDecision: StartupPermissionDecision? = null

        composeRule.setContent {
            SanadTheme {
                OnboardingScreen(
                    initialPath = SanadPath.RECOVERY_PERSONAL,
                    onCompleteOnboarding = { capturedDecision = it },
                )
            }
        }
        composeRule.waitForIdle()

        // Card 1 of 3
        composeRule.onNodeWithTag("onboarding_intro_card_1").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_intro_card_2").assertDoesNotExist()
        val rtlCheck = composeRule
            .onNodeWithTag("onboarding_intro_card_1")
            .fetchSemanticsNode()
            .layoutInfo
            .layoutDirection
        assertEquals(LayoutDirection.Rtl, rtlCheck)

        composeRule.onNodeWithTag("onboarding_intro_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Card 2 of 3 (+ back navigation works)
        composeRule.onNodeWithTag("onboarding_intro_card_2").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_intro_back_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_intro_card_1").assertIsDisplayed()

        // Forward through Card 2 -> Card 3 -> directly to Permission 1 (no multi-path selector)
        composeRule.onNodeWithTag("onboarding_intro_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_intro_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("onboarding_intro_card_3").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_intro_next_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("path_option_parental").assertDoesNotExist()
        composeRule.onNodeWithTag("path_option_manager").assertDoesNotExist()

        // Permission 1 ONLY: Notifications + reason box & stepper
        composeRule.onNodeWithTag("permission_sequence_stepper").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_step_notifications_card").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_reason_box_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("perm_step_vpn_card").assertDoesNotExist()
        composeRule.onNodeWithTag("perm_step_waqfa_card").assertDoesNotExist()
        composeRule.onNodeWithTag("perm_refuse_notifications_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Permission 2 ONLY: VPN + reason box
        composeRule.onNodeWithTag("permission_sequence_stepper").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_step_vpn_card").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_reason_box_2").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("perm_step_notifications_card").assertDoesNotExist()
        composeRule.onNodeWithTag("perm_step_waqfa_card").assertDoesNotExist()
        composeRule.onNodeWithTag("perm_refuse_vpn_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        // Permission 3 ONLY: Waqfa + reason box
        composeRule.onNodeWithTag("permission_sequence_stepper").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_step_waqfa_card").assertIsDisplayed()
        composeRule.onNodeWithTag("perm_reason_box_3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("perm_step_notifications_card").assertDoesNotExist()
        composeRule.onNodeWithTag("perm_step_vpn_card").assertDoesNotExist()
        composeRule.onNodeWithTag("perm_grant_waqfa_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_ime_settings_onboarding_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_continue_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertNotNull(capturedDecision)
        assertEquals(SanadPath.RECOVERY_PERSONAL, capturedDecision?.path)
        assertEquals(true, capturedDecision?.notificationsRefused)
        assertEquals(true, capturedDecision?.vpnRefused)
        assertEquals(false, capturedDecision?.waqfaRefused)
        assertEquals(true, capturedDecision?.waqfaConsentAccepted)
    }

    @Test
    fun `skipping intro reaches first permission directly and refusing remaining completes onboarding`() {
        var capturedDecision: StartupPermissionDecision? = null

        composeRule.setContent {
            SanadTheme {
                OnboardingScreen(
                    onCompleteOnboarding = { capturedDecision = it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_skip_intro_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("perm_step_notifications_card").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_refuse_all_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(SanadPath.RECOVERY_PERSONAL, capturedDecision?.path)
        assertEquals(true, capturedDecision?.notificationsRefused)
        assertEquals(true, capturedDecision?.vpnRefused)
        assertEquals(true, capturedDecision?.waqfaRefused)
        assertEquals(false, capturedDecision?.waqfaConsentAccepted)
    }
}
