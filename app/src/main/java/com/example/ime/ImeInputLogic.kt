package com.example.ime

import android.text.InputType

/**
 * Pure (no Android view / service state) rules deciding how the keyboard behaves in a given
 * text field. Kept separate so they can be unit-tested without an InputMethodService.
 */
object ImeInputLogic {

    private val BOUNDARY_PUNCTUATION = setOf(".", ",", "!", "?", "؟", "،", "؛")
    private const val FRANCO_DIGITS = "2356789"

    /**
     * Suggestions, autocorrect, Franco transliteration and glide typing are only appropriate in
     * ordinary free-text fields. They must never rewrite passwords, e-mail addresses, URLs,
     * person names, numbers, or fields that asked for no suggestions.
     */
    fun suggestionsAllowed(inputType: Int): Boolean {
        if (WaqfaSearchDetector.isPasswordField(inputType)) return false
        if ((inputType and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        if ((inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return false
        return when (inputType and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
            InputType.TYPE_TEXT_VARIATION_FILTER,
            -> false
            else -> true
        }
    }

    /**
     * A page the field itself requires, or null when the user's own choice should apply.
     * Number/phone/date fields get the symbols page; password, e-mail and URL fields get Latin.
     */
    fun forcedPageFor(inputType: Int): KeyboardPage? {
        val klass = inputType and InputType.TYPE_MASK_CLASS
        if (klass == InputType.TYPE_CLASS_NUMBER ||
            klass == InputType.TYPE_CLASS_PHONE ||
            klass == InputType.TYPE_CLASS_DATETIME
        ) {
            return KeyboardPage.SYMBOLS
        }
        if (WaqfaSearchDetector.isPasswordField(inputType)) return KeyboardPage.ENGLISH
        if (klass == InputType.TYPE_CLASS_TEXT) {
            return when (inputType and InputType.TYPE_MASK_VARIATION) {
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_URI,
                -> KeyboardPage.ENGLISH
                else -> null
            }
        }
        return null
    }

    /** Next letters page when the language key is pressed. Franco is skipped when disabled. */
    fun nextLetterPage(current: KeyboardPage, francoEnabled: Boolean): KeyboardPage = when (current) {
        KeyboardPage.ARABIC -> KeyboardPage.ENGLISH
        KeyboardPage.ENGLISH -> if (francoEnabled) KeyboardPage.FRANCO else KeyboardPage.ARABIC
        KeyboardPage.FRANCO -> KeyboardPage.ARABIC
        KeyboardPage.SYMBOLS -> KeyboardPage.ARABIC
    }

    /** True for punctuation that ends a word (so the word gets autocorrected before it). */
    fun isWordBoundaryPunctuation(text: String): Boolean = text in BOUNDARY_PUNCTUATION

    /** True when every character of a key label can be part of a word being typed. */
    fun isWordCharacters(text: String, allowFrancoDigits: Boolean): Boolean =
        text.isNotEmpty() && text.all { isWordChar(it, allowFrancoDigits) }

    /**
     * The word being typed right before the cursor: the trailing run of letters (and Arabic
     * diacritics, and an inner apostrophe). Digits count only on the Franco page, where
     * 3 / 7 / 5 … stand for Arabic letters.
     */
    fun trailingWord(textBeforeCursor: CharSequence, allowFrancoDigits: Boolean): String {
        var start = textBeforeCursor.length
        while (start > 0) {
            val ch = textBeforeCursor[start - 1]
            val isInnerApostrophe = (ch == '\'' || ch == '’') &&
                start >= 2 && Character.isLetter(textBeforeCursor[start - 2])
            if (isWordChar(ch, allowFrancoDigits) || isInnerApostrophe) start-- else break
        }
        return textBeforeCursor.subSequence(start, textBeforeCursor.length).toString()
    }

    /** The whole word before [trailingWord], used as context for next-word prediction. */
    fun previousWord(textBeforeCursor: CharSequence, currentToken: String): String {
        val withoutToken = textBeforeCursor.toString().dropLast(currentToken.length)
        // Only a plain whitespace gap continues a sentence; punctuation starts a new one.
        if (withoutToken.isNotEmpty() && !withoutToken.last().isWhitespace()) return ""
        return trailingWord(withoutToken.trimEnd(), allowFrancoDigits = false)
    }

    private fun isWordChar(ch: Char, allowFrancoDigits: Boolean): Boolean {
        if (Character.isLetter(ch)) return true
        val type = Character.getType(ch)
        if (type == Character.NON_SPACING_MARK.toInt()) return true // Arabic tashkeel
        return allowFrancoDigits && ch in FRANCO_DIGITS
    }
}
