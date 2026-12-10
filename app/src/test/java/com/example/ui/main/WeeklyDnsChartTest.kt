package com.example.ui.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.LayoutDirection
import com.example.data.DailyDnsStat
import com.example.data.DailyDnsStatsHelper
import com.example.ui.theme.SanadTheme
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WeeklyDnsChartTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `daily dns helper builds 7 day window merges deltas and prunes stale entries`() {
        val refCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val refMs = refCal.timeInMillis

        val oldCal = Calendar.getInstance().apply {
            timeInMillis = refMs
            add(Calendar.DAY_OF_YEAR, -20)
        }
        val staleKey = DailyDnsStatsHelper.formatDateKey(oldCal.timeInMillis)
        val todayKey = DailyDnsStatsHelper.formatDateKey(refMs)

        val merged = DailyDnsStatsHelper.mergeDailyDelta(
            rawWire = "$staleKey:50:5",
            dateKey = todayKey,
            totalDelta = 120L,
            blockedDelta = 9L,
            referenceTimeMs = refMs,
        )

        assertFalse(merged.contains(staleKey))

        val days = DailyDnsStatsHelper.buildLast7Days(merged, referenceTimeMs = refMs)
        assertEquals(7, days.size)
        assertEquals(todayKey, days.last().dateKey)
        assertEquals("اليوم", days.last().dayLabelAr)
        assertEquals(120L, days.last().totalQueries)
        assertEquals(9L, days.last().blockedQueries)
        assertEquals(111L, days.last().allowedQueries)
    }

    @Test
    fun `weekly dns chart displays empty state when all 7 days are zero`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SanadTheme {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        WeeklyDnsChartCard(dailyStats = emptyList())
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("weekly_dns_chart_card").assertIsDisplayed()
        composeRule.onNodeWithTag("dns_chart_empty_notice").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `weekly dns chart updates detail strip when selecting another day`() {
        val sampleDays = listOf(
            DailyDnsStat("2026-12-03", "الخميس", "3/12", 40L, 4L),
            DailyDnsStat("2026-12-04", "الجمعة", "4/12", 60L, 6L),
            DailyDnsStat("2026-12-05", "السبت", "5/12", 50L, 2L),
            DailyDnsStat("2026-12-06", "الأحد", "6/12", 75L, 5L),
            DailyDnsStat("2026-12-07", "الإثنين", "7/12", 90L, 8L),
            DailyDnsStat("2026-12-08", "أمس", "8/12", 110L, 10L),
            DailyDnsStat("2026-12-09", "اليوم", "9/12", 125L, 15L),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SanadTheme {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        WeeklyDnsChartCard(dailyStats = sampleDays)
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Default selects Today (index 6)
        composeRule.onNodeWithText("اليوم (9/12)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dns_chart_empty_notice").assertDoesNotExist()

        // Select index 0 (الخميس 3/12)
        composeRule.onNodeWithTag("dns_chart_day_0").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("الخميس (3/12)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("مسموحة: 36").performScrollTo().assertIsDisplayed()
    }
}
