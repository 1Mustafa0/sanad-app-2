package com.example.ui.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
    fun `onboarding renders three Arabic RTL paths and completes with selected parental path`() {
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

        composeRule.onNodeWithTag("path_option_recovery").assertIsDisplayed()
        composeRule.onNodeWithTag("path_option_parental").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("path_option_manager").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("تعافي شخصي").assertIsDisplayed()
        composeRule.onNodeWithText("رقابة أبوية").assertIsDisplayed()
        composeRule.onNodeWithText("مدير").assertIsDisplayed()

        // Select parental control path and proceed to permissions step
        composeRule.onNodeWithTag("path_option_parental").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_next_to_permissions_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_back_to_path_button").assertIsDisplayed()
        composeRule.onNodeWithTag("onboarding_continue_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertNotNull(capturedDecision)
        assertEquals(SanadPath.PARENTAL_CHILD, capturedDecision?.path)
    }

    @Test
    fun `onboarding enforces RTL layout direction and allows selecting manager path`() {
        var capturedDecision: StartupPermissionDecision? = null

        composeRule.setContent {
            SanadTheme {
                OnboardingScreen(
                    onCompleteOnboarding = { capturedDecision = it },
                )
            }
        }
        composeRule.waitForIdle()

        val nodeLayoutDirection = composeRule
            .onNodeWithTag("path_option_recovery")
            .fetchSemanticsNode()
            .layoutInfo
            .layoutDirection
        assertEquals(LayoutDirection.Rtl, nodeLayoutDirection)

        composeRule.onNodeWithTag("path_option_manager").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_next_to_permissions_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_refuse_all_button").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(SanadPath.MANAGER_PARTNER, capturedDecision?.path)
        assertEquals(true, capturedDecision?.vpnRefused)
        assertEquals(true, capturedDecision?.notificationsRefused)
        assertEquals(true, capturedDecision?.waqfaRefused)
    }
}
