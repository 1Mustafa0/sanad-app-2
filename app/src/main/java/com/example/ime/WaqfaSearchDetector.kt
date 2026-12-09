package com.example.ime

import android.text.InputType

/**
 * Purely in-memory search and input detector for the Sanad Waqfa keyboard.
 * - Skips all password, PIN, and sensitive input fields.
 * - Never writes keystrokes to disk, logs, or network.
 * - Includes medical/therapy/recovery allowlist terms to minimize false positives.
 */
object WaqfaSearchDetector {

    private val ARABIC_DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val NON_WORD_SPACE_REGEX = Regex("[^\\p{L}\\p{N}\\s]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")

    private val ALLOWLIST_TERMS = setOf(
        // Arabic medical, recovery, educational, religious-ruling terms
        "علاج", "تعافي", "دكتور", "طبيب", "استشاره", "نفسي", "نفسيه",
        "حكم", "اضرار", "اقلاع", "ترك", "توبه", "تشخيص", "ابحاث",
        "دراسه", "وقايه", "مساعده", "ادمان", "سند",
        // English recovery & clinical terms
        "recovery", "therapy", "treatment", "doctor", "counseling",
        "quit", "stop", "research", "medical", "health", "addiction",
    )

    private val ARABIC_EXACT_TOKENS = setOf(
        "سكس", "اباحي", "اباحيه", "الاباحيه", "اباحيات",
        "بورن", "بورنو", "نيك", "سحاق", "لواط", "دياثه",
        "شرموطه", "شرموط", "عري", "ملط", "بزاز", "كس", "زب", "طيز",
        "افلام سكس", "مقاطع سكس", "مواقع سكس", "افلام اباحيه",
        "مواقع اباحيه", "افلام للكبار", "للكبار فقط", "ممارسه الجنس",
        "صور عاريه", "فيديو سكس", "فيديوهات سكس",
    )

    private val ARABIC_STEMS = listOf(
        "سكس", "اباح", "بورن", "شرموط", "نيك", "سحاق", "لواط", "دياث", "عري",
    )

    private val LATIN_EXACT_TOKENS = setOf(
        "porn", "porno", "pornhub", "xvideos", "xnxx", "xhamster", "brazzers",
        "redtube", "youporn", "chaturbate", "onlyfans", "hentai", "nsfw",
        "xxx", "milf", "blowjob", "handjob", "gangbang", "hardcore",
        "nude", "nudes", "erotica", "sex", "sexy", "sexvideo",
        "seks", "siks", "neek", "nik", "sharmoota", "sharmota",
        "ebahy", "ebahi", "ibahi", "aflam seks", "aflam kobar",
    )

    private val LATIN_COMPOUND_PHRASES = listOf(
        "free sex", "sex video", "porn video", "adult video", "hot girls nude",
        "anal sex", "oral sex", "live cam sex",
    )

    fun isPasswordField(inputType: Int): Boolean {
        val klass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (klass) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val withoutDiacritics = ARABIC_DIACRITICS_REGEX.replace(raw, "")
        val normalizedChars = StringBuilder(withoutDiacritics.length)
        for (ch in withoutDiacritics.lowercase()) {
            val mapped = when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ى' -> 'ي'
                'ة' -> 'ه'
                'ؤ' -> 'و'
                'ئ' -> 'ي'
                else -> ch
            }
            normalizedChars.append(mapped)
        }
        val cleaned = NON_WORD_SPACE_REGEX.replace(normalizedChars.toString(), " ")
        return MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
    }

    private fun collapseRepeats(token: String): String {
        if (token.length <= 2) return token
        val out = StringBuilder(token.length)
        var prev = '\u0000'
        for (ch in token) {
            if (ch != prev) {
                out.append(ch)
                prev = ch
            }
        }
        return out.toString()
    }

    private fun mapLatinLeet(token: String): String {
        val sb = StringBuilder(token.length)
        for (ch in token) {
            val mapped = when (ch) {
                '0' -> 'o'
                '1' -> 'i'
                '3' -> 'e'
                '4' -> 'a'
                '5' -> 's'
                '$' -> 's'
                '@' -> 'a'
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun matchesAllowlist(token: String): Boolean {
        val candidates = listOf(
            token,
            collapseRepeats(token),
            token.removePrefix("ال"),
            collapseRepeats(token.removePrefix("ال")),
            token.removePrefix("وال").removePrefix("بال").removePrefix("لل"),
        )
        return candidates.any { it.isNotBlank() && ALLOWLIST_TERMS.contains(it) }
    }

    fun containsSensitiveSearchIntent(rawText: String): Boolean {
        val norm = normalize(rawText)
        if (norm.length < 2) return false

        val tokens = norm.split(' ').filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false

        // Respect recovery / medical / educational queries
        if (tokens.any { matchesAllowlist(it) }) {
            return false
        }

        // Check multi-word phrases directly
        if (ARABIC_EXACT_TOKENS.any { it.contains(' ') && norm.contains(it) }) return true
        if (LATIN_COMPOUND_PHRASES.any { norm.contains(it) }) return true

        val collapsedNorm = tokens.joinToString(" ") { collapseRepeats(it) }
        if (ARABIC_EXACT_TOKENS.any { it.contains(' ') && collapsedNorm.contains(it) }) return true
        if (LATIN_EXACT_TOKENS.any { it.contains(' ') && collapsedNorm.contains(it) }) return true

        // Check single tokens (both raw normalized and repeat-collapsed / leet-normalized)
        for (token in tokens) {
            val collapsed = collapseRepeats(token)
            val leet = collapseRepeats(mapLatinLeet(token))

            if (ARABIC_EXACT_TOKENS.contains(token) || ARABIC_EXACT_TOKENS.contains(collapsed)) {
                return true
            }
            if (ARABIC_STEMS.any { stem ->
                    (token.startsWith(stem) || collapsed.startsWith(stem)) &&
                        token.length <= stem.length + 5
                }
            ) {
                return true
            }
            if (LATIN_EXACT_TOKENS.contains(token) ||
                LATIN_EXACT_TOKENS.contains(collapsed) ||
                LATIN_EXACT_TOKENS.contains(leet)
            ) {
                return true
            }
        }
        return false
    }
}
