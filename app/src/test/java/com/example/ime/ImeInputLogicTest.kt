package com.example.ime

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImeInputLogicTest {

    private val plainText = InputType.TYPE_CLASS_TEXT
    private val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    private val email = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
    private val url = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    private val phone = InputType.TYPE_CLASS_PHONE
    private val noSuggest = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

    @Test
    fun `autocorrect and suggestions are off for passwords emails urls numbers and no-suggestion fields`() {
        assertTrue(ImeInputLogic.suggestionsAllowed(plainText))
        assertFalse(ImeInputLogic.suggestionsAllowed(password))
        assertFalse(ImeInputLogic.suggestionsAllowed(email))
        assertFalse(ImeInputLogic.suggestionsAllowed(url))
        assertFalse(ImeInputLogic.suggestionsAllowed(phone))
        assertFalse(ImeInputLogic.suggestionsAllowed(noSuggest))
    }

    @Test
    fun `fields force the right page`() {
        assertEquals(KeyboardPage.SYMBOLS, ImeInputLogic.forcedPageFor(phone))
        assertEquals(KeyboardPage.SYMBOLS, ImeInputLogic.forcedPageFor(InputType.TYPE_CLASS_NUMBER))
        assertEquals(KeyboardPage.ENGLISH, ImeInputLogic.forcedPageFor(password))
        assertEquals(KeyboardPage.ENGLISH, ImeInputLogic.forcedPageFor(email))
        assertEquals(KeyboardPage.ENGLISH, ImeInputLogic.forcedPageFor(url))
        assertNull(ImeInputLogic.forcedPageFor(plainText))
    }

    @Test
    fun `language key cycles and skips franco when disabled`() {
        assertEquals(KeyboardPage.ENGLISH, ImeInputLogic.nextLetterPage(KeyboardPage.ARABIC, true))
        assertEquals(KeyboardPage.FRANCO, ImeInputLogic.nextLetterPage(KeyboardPage.ENGLISH, true))
        assertEquals(KeyboardPage.ARABIC, ImeInputLogic.nextLetterPage(KeyboardPage.ENGLISH, false))
        assertEquals(KeyboardPage.ARABIC, ImeInputLogic.nextLetterPage(KeyboardPage.FRANCO, true))
    }

    @Test
    fun `trailing word is taken from the text before the cursor`() {
        assertEquals("hello", ImeInputLogic.trailingWord("say hello", false))
        assertEquals("", ImeInputLogic.trailingWord("say hello ", false))
        assertEquals("", ImeInputLogic.trailingWord("end.", false))
        assertEquals("مرحبا", ImeInputLogic.trailingWord("قال مرحبا", false))
        assertEquals("don't", ImeInputLogic.trailingWord("I don't", false))
        // Digits belong to a word only on the Franco page (3amel, 7abibi).
        assertEquals("", ImeInputLogic.trailingWord("call 3", false))
        assertEquals("3amel", ImeInputLogic.trailingWord("ana 3amel", true))
    }

    @Test
    fun `previous word is context only inside one sentence`() {
        assertEquals("السلام", ImeInputLogic.previousWord("السلام ", ""))
        assertEquals("good", ImeInputLogic.previousWord("good mor", "mor"))
        assertEquals("", ImeInputLogic.previousWord("Done. mor", "mor"))
    }

    @Test
    fun `word boundary punctuation and word characters`() {
        assertTrue(ImeInputLogic.isWordBoundaryPunctuation("،"))
        assertTrue(ImeInputLogic.isWordBoundaryPunctuation("."))
        assertFalse(ImeInputLogic.isWordBoundaryPunctuation("-"))
        assertTrue(ImeInputLogic.isWordCharacters("لا", false))
        assertFalse(ImeInputLogic.isWordCharacters("7", false))
        assertTrue(ImeInputLogic.isWordCharacters("7", true))
    }

    @Test
    fun `autocorrect keeps a leading capital`() {
        assertEquals(
            "Hello",
            SanadDictionaryAndTextEngine.autocorrectCompletedWord("Helo", isArabicPage = false, isFrancoMode = false),
        )
    }

    private val swipeKeys = listOf(
        KeyHitBox("h", 100f, 100f),
        KeyHitBox("e", 200f, 50f),
        KeyHitBox("l", 300f, 100f),
        KeyHitBox("o", 400f, 50f),
        KeyHitBox("a", 50f, 100f),
        KeyHitBox("t", 250f, 50f),
    )

    @Test
    fun `swipe decoder finds the word from a sparse fast path`() {
        // Only 4 touch samples: far fewer than the keys flown over.
        val path = listOf(
            SwipePoint(104f, 96f),
            SwipePoint(205f, 55f),
            SwipePoint(296f, 104f),
            SwipePoint(398f, 54f),
        )
        val out = SanadDictionaryAndTextEngine.decodeSwipePath(path, swipeKeys, false, false)
        assertTrue(out.contains("hello"))
        assertTrue(out.size <= SanadDictionaryAndTextEngine.MAX_SWIPE_CANDIDATES)
    }

    @Test
    fun `swipe decoder rejects a path that starts and ends nowhere near a word`() {
        val path = listOf(
            SwipePoint(900f, 900f),
            SwipePoint(950f, 900f),
            SwipePoint(1000f, 900f),
        )
        assertTrue(SanadDictionaryAndTextEngine.decodeSwipePath(path, swipeKeys, false, false).isEmpty())
    }
}
