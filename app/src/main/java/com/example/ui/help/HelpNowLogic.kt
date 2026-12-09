package com.example.ui.help

import android.content.Intent
import android.net.Uri
import java.util.Locale

enum class BreathingPhase(
    val titleAr: String,
    val instructionAr: String,
    val targetScale: Float,
) {
    INHALE(
        titleAr = "شهيق عميق",
        instructionAr = "اسحب النفس بهدوء من أنفك لـ 4 ثوانٍ",
        targetScale = 1.0f,
    ),
    HOLD(
        titleAr = "ثبات هادئ",
        instructionAr = "احبس النفس برفق دون شد لـ 4 ثوانٍ",
        targetScale = 1.0f,
    ),
    EXHALE(
        titleAr = "زفير بطيء",
        instructionAr = "أخرج النفس ببطء من فمك لـ 6 ثوانٍ",
        targetScale = 0.62f,
    ),
}

object HelpNowLogic {
    const val DEFAULT_URGE_TIMER_SECONDS = 15 * 60
    const val BREATHING_CYCLE_SECONDS = 14

    fun formatCountdownSeconds(totalSeconds: Int): String {
        val clamped = totalSeconds.coerceAtLeast(0)
        val minutes = clamped / 60
        val seconds = clamped % 60
        return String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    fun breathingPhaseForElapsedSeconds(elapsedSeconds: Int): BreathingPhase {
        val mod = Math.floorMod(elapsedSeconds, BREATHING_CYCLE_SECONDS)
        return when {
            mod < 4 -> BreathingPhase.INHALE
            mod < 8 -> BreathingPhase.HOLD
            else -> BreathingPhase.EXHALE
        }
    }

    /**
     * Converts Arabic-Indic / Eastern Arabic numerals to ASCII digits and strips formatting
     * characters while preserving a single leading '+'.
     */
    fun sanitizeDialNumber(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder()
        trimmed.forEachIndexed { index, ch ->
            when {
                ch == '+' && index == 0 -> sb.append('+')
                ch in '0'..'9' -> sb.append(ch)
                ch in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
                ch in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
            }
        }
        return sb.toString()
    }

    fun buildDialIntent(rawPhone: String): Intent? {
        val cleaned = sanitizeDialNumber(rawPhone)
        val digitCount = cleaned.count { it in '0'..'9' }
        if (digitCount < 3) return null
        return Intent(Intent.ACTION_DIAL).apply {
            data = Uri.parse("tel:$cleaned")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
