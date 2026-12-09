package com.example.ime

import android.text.InputType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaqfaSearchDetectorTest {

    @Test
    fun `detects Arabic English and Franco adult search queries including diacritics and repeats`() {
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("افلام سكس"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("سِكْسْ"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("اباحية"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("مواقع اباحيه"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("pornhub"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("pooorrnn"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("p0rn"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("aflam seks"))
        assertTrue(WaqfaSearchDetector.containsSensitiveSearchIntent("xvideos free"))
    }

    @Test
    fun `allows medical therapy recovery and normal Arabic words without false positives`() {
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("علاج ادمان الاباحية"))
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("التعافي من الاباحية"))
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("دكتور نفسي لعلاج الادمان"))
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("porn addiction recovery therapy"))
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("اكسبلور انستقرام"))
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("زبون المحل والمكسب"))
        assertFalse(WaqfaSearchDetector.containsSensitiveSearchIntent("السلام عليكم كيف حالك"))
    }

    @Test
    fun `identifies all password and sensitive input variations for complete bypass`() {
        assertTrue(
            WaqfaSearchDetector.isPasswordField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        )
        assertTrue(
            WaqfaSearchDetector.isPasswordField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
        )
        assertTrue(
            WaqfaSearchDetector.isPasswordField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        )
        assertTrue(
            WaqfaSearchDetector.isPasswordField(
                InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )
        assertFalse(
            WaqfaSearchDetector.isPasswordField(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            )
        )
    }
}
