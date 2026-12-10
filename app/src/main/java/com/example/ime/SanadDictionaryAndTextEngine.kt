package com.example.ime

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

data class KeyHitBox(
    val label: String,
    val centerX: Float,
    val centerY: Float,
)

data class SwipePoint(
    val x: Float,
    val y: Float,
)

/**
 * Pure Kotlin dictionary, autocorrect, next-word context suggestion, Franco-to-Arabic
 * transliteration, and swipe-typing gesture decoder for the Sanad keyboard.
 */
object SanadDictionaryAndTextEngine {

    val ARABIC_WORDS: List<String> = listOf(
        "السلام", "عليكم", "ورحمة", "الله", "وبركاته", "صباح", "الخير", "النور", "مساء",
        "أهلاً", "مرحباً", "كيف", "حالك", "أخبارك", "الحمد", "بخير", "شكراً", "جزيلاً",
        "عفواً", "من", "فضلك", "إن", "شاء", "ما", "تبارك", "جزاك", "خيراً", "بارك", "فيك",
        "أنا", "أنت", "أنتِ", "نحن", "هو", "هي", "هم", "هذا", "هذه", "ذلك", "تلك",
        "اليوم", "غداً", "أمس", "الآن", "هنا", "هناك", "نعم", "لا", "ربما", "طبعاً", "أكيد",
        "تمام", "حاضر", "ممتاز", "جميل", "رائع", "عظيم", "هادئ", "سعيد", "متعب", "مشغول",
        "البيت", "العمل", "الجامعة", "المدرسة", "المسجد", "الشارع", "الطريق", "السيارة",
        "الهاتف", "الجوال", "الرسالة", "المكالمة", "الوقت", "الساعة", "الدقيقة", "الأسبوع",
        "الشهر", "السنة", "الحياة", "الصحة", "العافية", "الأمل", "الصبر", "التعافي", "النجاح",
        "سند", "رحلة", "صديق", "أخي", "أختي", "والدي", "والدتي", "أمي", "أبي", "أسرتي",
        "أريد", "أحتاج", "أستطيع", "أحاول", "أتعلم", "أعمل", "أذهب", "أرجع", "أكتب", "أقرأ",
        "أفهم", "أسمع", "أتكلم", "أساعد", "أشكر", "أدعو", "أحب", "أتمنى", "أفضل", "أبدأ",
        "أكمل", "نبدأ", "نكمل", "نذهب", "نعود", "نتحدث", "نتواصل", "ممكن", "لازم", "ينفع",
        "علشان", "عشان", "لأن", "ولكن", "لكن", "حتى", "قبل", "بعد", "عند", "مع", "بدون",
        "دائماً", "أحياناً", "أبداً", "جداً", "قليلاً", "كثيراً", "سريعاً", "بهدوء", "بإذن",
        "القرآن", "الصلاة", "الذكر", "الاستغفار", "الدعاء", "النية", "القوة", "التركيز",
        "الرياضة", "المشي", "الماء", "النوم", "الراحة", "الكتاب", "القراءة", "المشروع",
        "التطبيق", "البرنامج", "الكتابة", "الترجمة", "الصوت", "الصورة", "الإيموجي", "المؤشر",
        "عاش", "بطل", "استمر", "أحسنت", "مبروك", "تفضل", "تصبح", "على", "خير", "آمين",
        "معذرة", "آسف", "أعتذر", "وصلت", "وصلنا", "جاهز", "جاهزة", "قريب", "بعيد", "فوق",
        "تحت", "يمين", "يسار", "أول", "ثاني", "آخر", "كل", "بعض", "جميع", "واحد", "اثنين",
    )

    val ENGLISH_WORDS: List<String> = listOf(
        "the", "and", "you", "that", "was", "for", "are", "with", "his", "they", "this", "have",
        "from", "one", "had", "word", "but", "not", "what", "all", "were", "when", "your", "can",
        "said", "there", "use", "each", "which", "she", "how", "their", "will", "other", "about",
        "out", "many", "then", "them", "these", "some", "her", "would", "make", "like", "time",
        "look", "more", "write", "number", "way", "could", "people", "than", "first", "water",
        "been", "call", "who", "now", "find", "long", "down", "day", "did", "get", "come", "made",
        "may", "part", "hello", "good", "morning", "evening", "night", "please", "thank", "thanks",
        "sorry", "welcome", "friend", "family", "home", "work", "school", "study", "read", "book",
        "phone", "message", "call", "help", "calm", "breathe", "focus", "peace", "strong", "hope",
        "today", "tomorrow", "yesterday", "great", "awesome", "nice", "happy", "ready", "wait",
        "going", "doing", "working", "talking", "walking", "running", "learning", "thinking",
        "love", "life", "health", "sleep", "rest", "minute", "hour", "week", "month", "year",
        "always", "never", "sometimes", "maybe", "really", "very", "much", "well", "better", "best",
        "need", "want", "start", "finish", "continue", "keep", "stay", "safe", "secure", "privacy",
        "keyboard", "voice", "translate", "smart", "write", "clean", "clear", "simple", "quick",
    )

    private val ARABIC_BIGRAMS: Map<String, List<String>> = mapOf(
        "السلام" to listOf("عليكم", "ورحمة", "للجميع"),
        "عليكم" to listOf("ورحمة", "أهلاً", "جميعاً"),
        "صباح" to listOf("الخير", "النور", "السعادة"),
        "مساء" to listOf("الخير", "النور", "الهدوء"),
        "كيف" to listOf("حالك", "أخبارك", "الأمور"),
        "الحمد" to listOf("لله", "دائماً"),
        "إن" to listOf("شاء", "أمكن"),
        "شاء" to listOf("الله", "الرحمن"),
        "ما" to listOf("شاء", "أخبارك", "رأيك"),
        "جزاك" to listOf("الله", "خيراً"),
        "بارك" to listOf("الله", "فيك"),
        "شكراً" to listOf("جزيلاً", "لك", "أخي"),
        "تصبح" to listOf("على", "بخير"),
        "على" to listOf("خير", "طول", "الموعد"),
        "بإذن" to listOf("الله", "تعالى"),
    )

    private val ENGLISH_BIGRAMS: Map<String, List<String>> = mapOf(
        "good" to listOf("morning", "evening", "night", "work"),
        "how" to listOf("are", "is", "much"),
        "are" to listOf("you", "we", "they"),
        "thank" to listOf("you", "so"),
        "please" to listOf("wait", "help", "call"),
        "i" to listOf("am", "need", "want", "will"),
        "in" to listOf("the", "peace", "time"),
        "stay" to listOf("strong", "calm", "safe"),
    )

    private val FRANCO_WORD_MAP: Map<String, String> = mapOf(
        "salam" to "سلام",
        "alsalam" to "السلام",
        "3alekom" to "عليكم",
        "3alikom" to "عليكم",
        "azayak" to "إزيك",
        "ezzayak" to "إزيك",
        "3amel" to "عامل",
        "3amla" to "عاملة",
        "eh" to "إيه",
        "eih" to "إيه",
        "el7" to "الحمد لله",
        "elhamdolilah" to "الحمد لله",
        "bakhair" to "بخير",
        "bekheir" to "بخير",
        "kheir" to "خير",
        "shokran" to "شكراً",
        "3afwan" to "عفواً",
        "sabah" to "صباح",
        "masa" to "مساء",
        "mar7aba" to "مرحباً",
        "marhaba" to "مرحباً",
        "ahlan" to "أهلاً",
        "ana" to "أنا",
        "enta" to "أنت",
        "enti" to "أنتِ",
        "e7na" to "إحنا",
        "ehna" to "إحنا",
        "howa" to "هو",
        "heya" to "هي",
        "aywa" to "أيوه",
        "na3am" to "نعم",
        "la" to "لا",
        "la2" to "لأ",
        "mesh" to "مش",
        "msh" to "مش",
        "keda" to "كده",
        "khalas" to "خلاص",
        "5alas" to "خلاص",
        "tayeb" to "طيب",
        "6ayeb" to "طيب",
        "tamam" to "تمام",
        "7ader" to "حاضر",
        "inshallah" to "إن شاء الله",
        "insha2allah" to "إن شاء الله",
        "mashallah" to "ما شاء الله",
        "ya3ni" to "يعني",
        "3ashan" to "عشان",
        "3shan" to "عشان",
        "2oly" to "قولي",
        "2ol" to "قول",
        "7abibi" to "حبيبي",
        "sa7bi" to "صاحبي",
        "sa7eb" to "صاحب",
        "sanad" to "سَنَد",
        "rabbana" to "ربنا",
        "yostor" to "يستر",
        "bokra" to "بكرة",
        "delwa2ty" to "دلوقتي",
        "fain" to "فين",
        "feen" to "فين",
        "leih" to "ليه",
        "leh" to "ليه",
        "ezay" to "إزاي",
        "ma3lesh" to "معلش",
        "yalla" to "يلا",
        "7elw" to "حلو",
        "gamed" to "جامد",
        "ba3d" to "بعد",
        "b3d" to "بعد",
        "2abl" to "قبل",
        "mabrouk" to "مبروك",
        "3ash" to "عاش",
    )

    fun transliterateFrancoWord(rawToken: String): String {
        val cleaned = rawToken.trim().lowercase()
        if (cleaned.isEmpty()) return rawToken
        FRANCO_WORD_MAP[cleaned]?.let { return it }

        val out = StringBuilder()
        var i = 0
        while (i < cleaned.length) {
            if (i + 1 < cleaned.length) {
                val two = cleaned.substring(i, i + 2)
                val mappedTwo = when (two) {
                    "sh" -> "ش"
                    "kh" -> "خ"
                    "gh" -> "غ"
                    "th" -> "ث"
                    "dh" -> "ذ"
                    "ch" -> "تش"
                    "3'" -> "غ"
                    "6'" -> "ظ"
                    "7'" -> "خ"
                    "ee", "ei" -> "ي"
                    "oo", "ou" -> "و"
                    else -> null
                }
                if (mappedTwo != null) {
                    out.append(mappedTwo)
                    i += 2
                    continue
                }
            }
            val ch = cleaned[i]
            val mappedOne = when (ch) {
                '2' -> if (i == 0) "أ" else "ئ"
                '3' -> "ع"
                '5' -> "خ"
                '6' -> "ط"
                '7' -> "ح"
                '8' -> "ق"
                '9' -> "ص"
                'a' -> if (i == 0) "أ" else "ا"
                'b' -> "ب"
                'c' -> "ك"
                'd' -> "د"
                'e' -> if (i == 0) "إ" else ""
                'f' -> "ف"
                'g' -> "ج"
                'h' -> if (i == cleaned.lastIndex) "ة" else "ه"
                'i' -> "ي"
                'j' -> "ج"
                'k' -> "ك"
                'l' -> "ل"
                'm' -> "م"
                'n' -> "ن"
                'o' -> "و"
                'p' -> "ب"
                'q' -> "ق"
                'r' -> "ر"
                's' -> "س"
                't' -> "ت"
                'u' -> "و"
                'v' -> "ف"
                'w' -> "و"
                'x' -> "كس"
                'y' -> "ي"
                'z' -> "ز"
                else -> ch.toString()
            }
            out.append(mappedOne)
            i++
        }
        return out.toString().ifBlank { rawToken }
    }

    fun looksLikeFrancoToken(token: String): Boolean {
        if (token.isBlank()) return false
        val lower = token.lowercase()
        if (FRANCO_WORD_MAP.containsKey(lower)) return true
        val hasLatin = lower.any { it in 'a'..'z' }
        val hasFrancoDigit = lower.any { it in setOf('2', '3', '5', '6', '7', '8', '9') }
        return hasLatin && hasFrancoDigit
    }

    fun suggestWords(
        currentToken: String,
        previousWord: String,
        isArabicPage: Boolean,
        isFrancoMode: Boolean,
        autoCorrectEnabled: Boolean,
    ): List<String> {
        val token = currentToken.trim()
        val prev = previousWord.trim()

        if (token.isEmpty()) {
            if (isArabicPage) {
                return ARABIC_BIGRAMS[prev] ?: listOf("السلام", "إن شاء", "شكراً", "صباح")
            }
            return ENGLISH_BIGRAMS[prev.lowercase()] ?: listOf("hello", "thank", "please", "good")
        }

        val results = LinkedHashSet<String>()

        if (isFrancoMode && token.any { it in 'a'..'z' || it in '2'..'9' }) {
            val francoConverted = transliterateFrancoWord(token)
            if (francoConverted != token) {
                results.add(francoConverted)
            }
            FRANCO_WORD_MAP.entries
                .filter { it.key.startsWith(token.lowercase()) }
                .take(3)
                .forEach { results.add(it.value) }
        }

        val dictionary = if (isArabicPage) ARABIC_WORDS else ENGLISH_WORDS
        val lowerToken = token.lowercase()

        // Exact prefix completions first
        dictionary.filter { word ->
            val cmp = word.lowercase()
            cmp.startsWith(lowerToken) && cmp != lowerToken
        }.sortedBy { it.length }
            .take(4)
            .forEach { results.add(it) }

        // Fuzzy autocorrect candidates if enabled and few prefix matches found
        if (autoCorrectEnabled && token.length >= 3 && results.size < 4) {
            dictionary.asSequence()
                .filter { abs(it.length - token.length) <= 2 }
                .map { it to editDistance(lowerToken, it.lowercase()) }
                .filter { it.second in 1..2 }
                .sortedBy { it.second }
                .take(3)
                .forEach { results.add(it.first) }
        }

        return results.take(4).toList()
    }

    fun autocorrectCompletedWord(
        rawWord: String,
        isArabicPage: Boolean,
        isFrancoMode: Boolean,
    ): String {
        val clean = rawWord.trim()
        if (clean.length < 2) return rawWord

        if (isFrancoMode && looksLikeFrancoToken(clean)) {
            return transliterateFrancoWord(clean)
        }

        val dictionary = if (isArabicPage) ARABIC_WORDS else ENGLISH_WORDS
        val lower = clean.lowercase()
        if (dictionary.any { it.equals(clean, ignoreCase = true) }) {
            return rawWord
        }

        if (clean.length < 3) return rawWord
        val best = dictionary.asSequence()
            .filter { abs(it.length - clean.length) <= 1 }
            .map { it to editDistance(lower, it.lowercase()) }
            .filter { it.second == 1 }
            .minByOrNull { it.second }
            ?.first

        if (best == null) return rawWord
        // Keep a leading capital: "Helo" -> "Hello", not "hello".
        return if (clean.first().isUpperCase()) best.replaceFirstChar { it.uppercase() } else best
    }

    /**
     * Decodes a continuous finger swipe path across key centers into ranked candidate words.
     */
    fun decodeSwipePath(
        path: List<SwipePoint>,
        keyBoxes: List<KeyHitBox>,
        isArabicPage: Boolean,
        isFrancoMode: Boolean,
    ): List<String> {
        if (path.size < 3 || keyBoxes.isEmpty()) return emptyList()

        // Map each path sample to nearest key label, deduplicating consecutive repeats
        val sampledKeys = ArrayList<String>(path.size)
        val sampledBoxes = ArrayList<KeyHitBox>(path.size)
        for (pt in path) {
            val nearest = keyBoxes.minByOrNull { box -> hypot(pt.x - box.centerX, pt.y - box.centerY) } ?: continue
            val label = nearest.label.lowercase()
            if (sampledKeys.lastOrNull() != label) {
                sampledKeys.add(label)
                sampledBoxes.add(nearest)
            }
        }
        if (sampledKeys.size < 2) return emptyList()

        val startBox = sampledBoxes.first()
        val endBox = sampledBoxes.last()
        val boxMap = keyBoxes.associateBy { it.label.lowercase() }
        val spanX = (keyBoxes.maxOf { it.centerX } - keyBoxes.minOf { it.centerX }).coerceAtLeast(350f)
        val maxEndpointDist = (spanX * 0.48f).coerceAtLeast(165f)

        val candidatesPool: List<Pair<String, String>> = when {
            isArabicPage -> ARABIC_WORDS.map { it to normalizeForArabicSwipe(it) }
            isFrancoMode -> (ENGLISH_WORDS.map { it to it.lowercase() }) +
                FRANCO_WORD_MAP.entries.map { (k, v) -> v to k.filter { ch -> ch in 'a'..'z' } }
            else -> ENGLISH_WORDS.map { it to it.lowercase() }
        }

        val scored = ArrayList<Pair<String, Float>>()
        for ((displayWord, keyStream) in candidatesPool) {
            if (keyStream.length < 2) continue
            val collapsedStream = buildString(keyStream.length) {
                for (ch in keyStream) {
                    if (isEmpty() || last() != ch) append(ch)
                }
            }
            if (collapsedStream.length < 2) continue

            val firstKey = collapsedStream.first().toString()
            val lastKey = collapsedStream.last().toString()
            val firstBox = boxMap[firstKey] ?: continue
            val lastBox = boxMap[lastKey] ?: continue

            val startDist = hypot(startBox.centerX - firstBox.centerX, startBox.centerY - firstBox.centerY)
            val endDist = hypot(endBox.centerX - lastBox.centerX, endBox.centerY - lastBox.centerY)
            if (startDist > maxEndpointDist || endDist > maxEndpointDist) continue

            // Subsequence alignment along sampledKeys (collapsed double letters match single key swipe)
            var pathIdx = 0
            var matched = 0
            for (ch in collapsedStream) {
                val target = ch.toString()
                var searchIdx = pathIdx
                while (searchIdx < sampledKeys.size && sampledKeys[searchIdx] != target) {
                    searchIdx++
                }
                if (searchIdx < sampledKeys.size) {
                    matched++
                    pathIdx = searchIdx + 1
                }
            }
            val matchRatio = matched.toFloat() / collapsedStream.length.toFloat()
            if (matchRatio < 0.65f) continue

            val lengthPenalty = abs(sampledKeys.size - collapsedStream.length) * 0.08f
            val score = (matchRatio * 10f) - ((startDist + endDist) / 140f) - lengthPenalty
            scored.add(displayWord to score)
        }

        return scored
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(3)
    }

    private fun normalizeForArabicSwipe(word: String): String {
        val sb = StringBuilder(word.length)
        for (ch in word) {
            if (ch in '\u064B'..'\u065F' || ch == '\u0640') continue
            val mapped = when (ch) {
                'أ', 'إ', 'آ' -> 'ا'
                else -> ch
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private fun editDistance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = min(min(dp[j] + 1, dp[j - 1] + 1), prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
