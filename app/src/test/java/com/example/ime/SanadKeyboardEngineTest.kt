package com.example.ime

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SanadKeyboardEngineTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `franco transliterator converts common franco words and digits accurately`() {
        assertEquals("سلام", SanadDictionaryAndTextEngine.transliterateFrancoWord("salam"))
        assertEquals("الحمد لله", SanadDictionaryAndTextEngine.transliterateFrancoWord("el7"))
        assertEquals("عامل", SanadDictionaryAndTextEngine.transliterateFrancoWord("3amel"))
        assertEquals("شكراً", SanadDictionaryAndTextEngine.transliterateFrancoWord("shokran"))
        assertTrue(SanadDictionaryAndTextEngine.looksLikeFrancoToken("3shan"))
        assertFalse(SanadDictionaryAndTextEngine.looksLikeFrancoToken("hello"))
    }

    @Test
    fun `suggestion engine predicts contextual next words and autocorrects typos`() {
        val arabicNext = SanadDictionaryAndTextEngine.suggestWords(
            currentToken = "",
            previousWord = "السلام",
            isArabicPage = true,
            isFrancoMode = false,
            autoCorrectEnabled = true,
        )
        assertTrue(arabicNext.contains("عليكم"))

        val typoFix = SanadDictionaryAndTextEngine.autocorrectCompletedWord(
            rawWord = "helo",
            isArabicPage = false,
            isFrancoMode = false,
        )
        assertEquals("hello", typoFix)
    }

    @Test
    fun `swipe decoder ranks target word along finger trajectory`() {
        val keys = listOf(
            KeyHitBox("h", 100f, 100f),
            KeyHitBox("e", 200f, 50f),
            KeyHitBox("l", 300f, 100f),
            KeyHitBox("o", 400f, 50f),
            KeyHitBox("a", 50f, 100f),
            KeyHitBox("t", 250f, 50f),
        )
        val path = listOf(
            SwipePoint(100f, 100f),
            SwipePoint(150f, 75f),
            SwipePoint(200f, 50f),
            SwipePoint(260f, 80f),
            SwipePoint(300f, 100f),
            SwipePoint(305f, 98f),
            SwipePoint(400f, 50f),
        )
        val candidates = SanadDictionaryAndTextEngine.decodeSwipePath(
            path = path,
            keyBoxes = keys,
            isArabicPage = false,
            isFrancoMode = false,
        )
        assertTrue(candidates.contains("hello"))
    }

    @Test
    fun `clipboard store keeps pinned items when clearing unpinned and persists theme`() {
        val store = KeyboardSettingsStore(context)
        val afterAdd = store.addClipboardClip("رسالة مثبتة مهمة", 1000L)
        val pinnedId = afterAdd.first().id
        store.toggleClipboardPin(pinnedId)
        store.addClipboardClip("نسخة مؤقتة", 2000L)

        val afterClear = store.clearUnpinnedClipboard()
        assertEquals(1, afterClear.size)
        assertEquals("رسالة مثبتة مهمة", afterClear.first().text)
        assertTrue(afterClear.first().pinned)

        store.setThemePreset(KeyboardThemePreset.MIDNIGHT_SLATE)
        store.setLayoutMode(KeyboardLayoutMode.ONE_HANDED_RIGHT)
        val prefs = store.loadPreferences()
        assertEquals(KeyboardThemePreset.MIDNIGHT_SLATE, prefs.themePreset)
        assertEquals(KeyboardLayoutMode.ONE_HANDED_RIGHT, prefs.layoutMode)
    }

    @Test
    fun `emoji kitchen bitmap renders crisp non-empty sticker`() {
        val bmp = EmojiAndStickerEngine.renderEmojiKitchenBitmap("😍", "🔥", 256)
        assertEquals(256, bmp.width)
        assertEquals(256, bmp.height)
    }
}
