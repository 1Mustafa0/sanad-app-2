package com.example.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import android.content.ClipDescription
import java.io.File
import java.io.FileOutputStream

data class SanadStickerPreset(
    val id: String,
    val titleAr: String,
    val emoji: String,
    val subtitle: String,
    val primaryHex: Int,
    val secondaryHex: Int,
)

/**
 * Provides categorized Emoji sets, curated Sanad sticker badges, local Canvas-composed
 * Emoji Kitchen mashup PNG generation, and `InputConnectionCompat.commitContent` rich insertion.
 */
object EmojiAndStickerEngine {

    val EMOJI_GROUPS: List<Pair<String, List<String>>> = listOf(
        "وجوه ومشاعر" to listOf(
            "😊", "😂", "🥰", "😍", "🤩", "😇", "😌", "🤔",
            "🥳", "🥹", "😎", "🤗", "🙏", "💪", "❤️", "🤍",
            "💚", "🔥", "⭐", "✨", "🎉", "👏", "👍", "🤝",
        ),
        "طبيعة وهدوء" to listOf(
            "🌿", "🌱", "🌳", "☀️", "🌙", "🌈", "🌊", "🕊️",
            "☕", "🍵", "📖", "✍️", "🎯", "🏆", "🛡️", "💡",
        ),
    )

    val KITCHEN_LEFT_EMOJIS: List<String> = listOf(
        "😊", "😍", "😂", "🥳", "😎", "🤔", "🥹", "💪", "❤️", "☕", "🌿", "🔥"
    )

    val KITCHEN_RIGHT_EMOJIS: List<String> = listOf(
        "🔥", "⭐", "👑", "🌿", "❤️", "☀️", "🎉", "💎", "🕊️", "⚡", "🌙", "✨"
    )

    val SANAD_STICKERS: List<SanadStickerPreset> = listOf(
        SanadStickerPreset("salam", "السلام عليكم", "🕊️", "يوم مبارك", Color.parseColor("#12514C"), Color.parseColor("#8FD3A9")),
        SanadStickerPreset("hero", "عاش يا بطل", "💪", "استمر بثبات", Color.parseColor("#0F766E"), Color.parseColor("#5EEAD4")),
        SanadStickerPreset("calm", "تنفّس بهدوء", "🌿", "الموجة تمر", Color.parseColor("#1E40AF"), Color.parseColor("#93C5FD")),
        SanadStickerPreset("coffee", "استراحة ☕", "☕", "وقتك أغلى", Color.parseColor("#78350F"), Color.parseColor("#FCD34D")),
        SanadStickerPreset("dua", "بارك الله فيك", "💚", "في ميزان حسناتك", Color.parseColor("#14532D"), Color.parseColor("#86EFAC")),
        SanadStickerPreset("focus", "تركيز كامل", "🎯", "خطوة للأمام", Color.parseColor("#4C1D95"), Color.parseColor("#C4B5FD")),
    )

    fun editorAcceptsPng(editorInfo: EditorInfo?): Boolean {
        if (editorInfo == null) return false
        val mimeTypes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        return mimeTypes.any { mime ->
            mime.equals("image/png", ignoreCase = true) ||
                mime.equals("image/*", ignoreCase = true) ||
                mime.equals("*/*", ignoreCase = true)
        }
    }

    fun renderEmojiKitchenBitmap(
        leftEmoji: String,
        rightEmoji: String,
        sizePx: Int = 384,
    ): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val cx = sizePx / 2f
        val cy = sizePx / 2f

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx,
                cy,
                sizePx * 0.46f,
                intArrayOf(
                    Color.parseColor("#FFE4B5"),
                    Color.parseColor("#8FD3A9"),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.65f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, sizePx * 0.46f, haloPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.025f
            color = Color.parseColor("#AA12514C")
        }
        canvas.drawCircle(cx, cy, sizePx * 0.40f, ringPaint)

        val mainEmojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.52f
        }
        canvas.drawText(leftEmoji, cx - sizePx * 0.06f, cy + sizePx * 0.19f, mainEmojiPaint)

        val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5FFFFFF")
        }
        val bx = cx + sizePx * 0.22f
        val by = cy - sizePx * 0.20f
        canvas.drawCircle(bx, by, sizePx * 0.17f, badgeBgPaint)
        canvas.drawCircle(bx, by, sizePx * 0.17f, ringPaint.apply { strokeWidth = sizePx * 0.015f })

        val miniEmojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.22f
        }
        canvas.drawText(rightEmoji, bx, by + sizePx * 0.08f, miniEmojiPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.14f
        }
        canvas.drawText("✨", cx - sizePx * 0.28f, cy - sizePx * 0.23f, accentPaint)

        return bmp
    }

    fun renderStickerPresetBitmap(
        preset: SanadStickerPreset,
        sizePx: Int = 384,
    ): android.graphics.Bitmap {
        val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val cardRect = RectF(sizePx * 0.06f, sizePx * 0.12f, sizePx * 0.94f, sizePx * 0.88f)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                cardRect.top,
                sizePx.toFloat(),
                cardRect.bottom,
                preset.primaryHex,
                preset.secondaryHex,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(cardRect, sizePx * 0.14f, sizePx * 0.14f, bgPaint)

        val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.24f
        }
        canvas.drawText(preset.emoji, sizePx / 2f, sizePx * 0.42f, emojiPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.115f
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(preset.titleAr, sizePx / 2f, sizePx * 0.62f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5EBDD")
            textAlign = Paint.Align.CENTER
            textSize = sizePx * 0.075f
        }
        canvas.drawText(preset.subtitle, sizePx / 2f, sizePx * 0.76f, subPaint)

        return bmp
    }

    /**
     * Commits a generated PNG sticker via InputConnectionCompat.commitContent when the host
     * editor supports `image/png`, or falls back to committing [fallbackText].
     * Returns true if committed as a rich PNG sticker, false if fell back to text.
     */
    fun commitStickerOrFallback(
        context: Context,
        ic: InputConnection?,
        editorInfo: EditorInfo?,
        bitmap: android.graphics.Bitmap,
        filePrefix: String,
        description: String,
        fallbackText: String,
    ): Boolean {
        if (ic == null) return false
        if (editorInfo != null && editorAcceptsPng(editorInfo)) {
            val committed = runCatching {
                val dir = File(context.cacheDir, "ime_stickers").apply { mkdirs() }
                // Keep cache compact
                dir.listFiles()?.sortedBy { it.lastModified() }?.dropLast(10)?.forEach { it.delete() }
                val outFile = File(dir, "${filePrefix}_${System.currentTimeMillis()}.png")
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 95, fos)
                }
                val contentUri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile,
                )
                val infoCompat = InputContentInfoCompat(
                    contentUri,
                    ClipDescription(description, arrayOf("image/png")),
                    null,
                )
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                    InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
                } else {
                    0
                }
                InputConnectionCompat.commitContent(ic, editorInfo, infoCompat, flags, null)
            }.getOrDefault(false)

            if (committed) return true
        }
        ic.commitText(fallbackText, 1)
        return false
    }
}
