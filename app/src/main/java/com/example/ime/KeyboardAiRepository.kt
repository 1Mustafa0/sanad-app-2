package com.example.ime

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

enum class AiWritingMode(val labelAr: String, val instruction: String) {
    POLISH("تحسين الصياغة", "أعد صياغة النص التالي بأسلوب طبيعي سلس وواضح مع الحفاظ على معناه ولغته الأصلية:"),
    FIX_GRAMMAR("تصحيح إملائي", "صحح الأخطاء الإملائية والنحوية وعلامات الترقيم في النص التالي فقط دون تغيير أسلوبه:"),
    FORMAL("أسلوب رسمي", "حوّل النص التالي إلى صياغة رسمية مهذبة واحترافية:"),
    WARM_FRIENDLY("أسلوب دافئ", "أعد كتابة النص التالي بنبرة ودية ولطيفة ومشجعة:"),
    SHORTEN("اختصار", "اختصر النص التالي في جملة أو جملتين واضحتين مع حفظ الفكرة الأساسية:"),
}

sealed interface KeyboardAiResult {
    data class Success(val text: String) : KeyboardAiResult
    data class BlockedByWaqfa(val reason: String) : KeyboardAiResult
    data class Error(val message: String) : KeyboardAiResult
}

/**
 * Authentically powers Sanad Keyboard AI features via Firebase AI Logic (`Firebase.ai`):
 * - AI Writing Tools (rewrite, grammar fix, tone adjustments, concise summary)
 * - Rambler (AI dictation cleanup & structuring from natural spoken thoughts)
 * - Integrated AI Translation (Arabic / English / French / Spanish / Turkish / German)
 * - Handwriting & Camera/Photo OCR extraction via multimodal Gemini Vision
 */
class KeyboardAiRepository {

    private val model by lazy {
        Firebase.ai.generativeModel(MODEL_NAME)
    }

    suspend fun rewriteText(
        sourceText: String,
        mode: AiWritingMode,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        val clean = sourceText.trim()
        if (clean.isEmpty()) {
            return KeyboardAiResult.Error("اكتب بعض الكلمات أولاً لاستخدام أدوات الكتابة.")
        }
        if (enforceWaqfaFilter && WaqfaSearchDetector.containsSensitiveSearchIntent(clean)) {
            return KeyboardAiResult.BlockedByWaqfa("تم حظر النص بواسطة حماية وقفة.")
        }

        val prompt = buildString {
            append(mode.instruction)
            append("\nأخرج النص النهائي فقط بدون مقدمات أو علامات اقتباس.\n\n")
            append(clean)
        }
        return executeTextGeneration(prompt, enforceWaqfaFilter)
    }

    suspend fun formatRamblerTranscript(
        rawTranscript: String,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        val clean = rawTranscript.trim()
        if (clean.isEmpty()) {
            return KeyboardAiResult.Error("لم يُلتقط كلام لتحويله. تحدّث بوضوح ثم جرّب مجدداً.")
        }
        if (enforceWaqfaFilter && WaqfaSearchDetector.containsSensitiveSearchIntent(clean)) {
            return KeyboardAiResult.BlockedByWaqfa("تم إيقاف الإملاء بواسطة حماية وقفة.")
        }

        val prompt = """
            أنت ميزة Rambler للإملاء الصوتي الذكي داخل كيبورد سَنَد.
            حوّل الكلام العفوي التالي إلى نص مكتوب مرتب ومقروء مع إضافة علامات الترقيم المناسبة وإزالة الترددات اللفظية (مثل: يعني، آه، إممم) مع الحفاظ الكامل على نفس لغة المتحدث ومعناه دون اختراع معلومات:
            أخرج النص الجاهز فقط دون أي شرح إضافي.

            الكلام الملتقط:
            $clean
        """.trimIndent()

        return executeTextGeneration(prompt, enforceWaqfaFilter)
    }

    suspend fun translateText(
        sourceText: String,
        targetLanguageName: String,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        val clean = sourceText.trim()
        if (clean.isEmpty()) {
            return KeyboardAiResult.Error("اكتب النص المراد ترجمته أولاً.")
        }
        if (enforceWaqfaFilter && WaqfaSearchDetector.containsSensitiveSearchIntent(clean)) {
            return KeyboardAiResult.BlockedByWaqfa("تم حظر النص بواسطة حماية وقفة.")
        }

        val prompt = """
            ترجم النص التالي ترجمة طبيعية ودقيقة إلى اللغة ($targetLanguageName).
            أخرج الترجمة فقط بدون شرح أو علامات اقتباس.

            النص:
            $clean
        """.trimIndent()

        return executeTextGeneration(prompt, enforceWaqfaFilter)
    }

    suspend fun recognizeHandwritingBitmap(
        bitmap: Bitmap,
        preferArabic: Boolean,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        val langHint = if (preferArabic) "العربية أو الإنجليزية أو الأرقام" else "English or Arabic or numbers"
        val prompt = """
            اقرأ الكلمة أو الجملة المكتوبة بخط اليد في هذه اللوحة البيضاء ($langHint).
            أخرج النص المقروء فقط بدقة بدون أي شرح أو رموز إضافية. إذا كانت اللوحة فارغة أو غير مقروءة أعد كلمة: EMPTY
        """.trimIndent()
        val result = executeMultimodal(bitmap, prompt, enforceWaqfaFilter)
        return if (result is KeyboardAiResult.Success && result.text.trim().equals("EMPTY", ignoreCase = true)) {
            KeyboardAiResult.Error("لم يتضح خط اليد، حاول رسم الحروف بوضوح أكبر.")
        } else {
            result
        }
    }

    suspend fun extractTextFromPhoto(
        bitmap: Bitmap,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        val scaled = scaleDownForAi(bitmap, maxEdgePx = 1400)
        val prompt = """
            استخرج كل النص الظاهر في هذه الصورة بدقة (عربي أو إنجليزي أو أرقام) مع الحفاظ على ترتيب الأسطر.
            أخرج النص المستخرج فقط دون أي مقدمات. إذا لم يوجد نص واضح أعد كلمة: NO_TEXT
        """.trimIndent()
        val result = executeMultimodal(scaled, prompt, enforceWaqfaFilter)
        return if (result is KeyboardAiResult.Success && result.text.trim().equals("NO_TEXT", ignoreCase = true)) {
            KeyboardAiResult.Error("لم يتم العثور على نص واضح داخل الصورة.")
        } else {
            result
        }
    }

    private suspend fun executeTextGeneration(
        prompt: String,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        return try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                model.generateContent(prompt)
            }
            val output = response.text?.trim().orEmpty()
            if (output.isBlank()) {
                KeyboardAiResult.Error("لم يُرجع الذكاء الاصطناعي نتيجة.")
            } else if (enforceWaqfaFilter && WaqfaSearchDetector.containsSensitiveSearchIntent(output)) {
                KeyboardAiResult.BlockedByWaqfa("تم حجب الناتج بواسطة حماية وقفة.")
            } else {
                KeyboardAiResult.Success(output)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Keyboard AI request timed out", e)
            KeyboardAiResult.Error("انتهت مهلة الاتصال بالذكاء الاصطناعي. حاول مجدداً.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Keyboard AI request failed", e)
            KeyboardAiResult.Error(e.localizedMessage ?: "تعذر تنفيذ طلب الذكاء الاصطناعي.")
        }
    }

    private suspend fun executeMultimodal(
        bitmap: Bitmap,
        prompt: String,
        enforceWaqfaFilter: Boolean,
    ): KeyboardAiResult {
        return try {
            val response = withTimeout(AI_TIMEOUT_MS) {
                model.generateContent(
                    content {
                        image(bitmap)
                        text(prompt)
                    }
                )
            }
            val output = response.text?.trim().orEmpty()
            if (output.isBlank()) {
                KeyboardAiResult.Error("تعذر استخراج النص من الصورة.")
            } else if (enforceWaqfaFilter && WaqfaSearchDetector.containsSensitiveSearchIntent(output)) {
                KeyboardAiResult.BlockedByWaqfa("تم حجب المحتوى بواسطة حماية وقفة.")
            } else {
                KeyboardAiResult.Success(output)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Multimodal AI timed out", e)
            KeyboardAiResult.Error("انتهت مهلة معالجة الصورة.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Multimodal AI failed", e)
            KeyboardAiResult.Error(e.localizedMessage ?: "فشل التحليل الذكي للصورة.")
        }
    }

    private fun scaleDownForAi(src: Bitmap, maxEdgePx: Int): Bitmap {
        val w = src.width
        val h = src.height
        val largest = maxOf(w, h)
        if (largest <= maxEdgePx) return src
        val ratio = maxEdgePx.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            src,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    companion object {
        private const val TAG = "KeyboardAiRepo"
        private const val MODEL_NAME = "gemini-3.8-flash"
        private const val AI_TIMEOUT_MS = 45_000L
    }
}
