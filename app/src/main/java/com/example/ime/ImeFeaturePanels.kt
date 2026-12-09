package com.example.ime

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

enum class ImePanelMode {
    KEYS,
    CLIPBOARD,
    EMOJI_KITCHEN,
    HANDWRITING,
    AI_TOOLS,
    TRANSLATE,
    VOICE_RAMBLER,
    CUSTOMIZE,
}

/**
 * Modular panel builder for advanced features inside WaqfaImeService:
 * Clipboard (pinned), Emoji + Stickers + Emoji Kitchen, Handwriting, AI Writing Tools,
 * Instant Translation, Voice / Rambler, and Layout/Theme Customization.
 */
object ImeFeaturePanels {

    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    private fun contrastOnHighlight(highlightColor: Int): Int {
        return if (Color.luminance(highlightColor) > 0.52f) {
            Color.parseColor("#0F172A")
        } else {
            Color.WHITE
        }
    }

    fun pillBg(color: Int, radiusDp: Int, ctx: Context): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(ctx, radiusDp).toFloat()
        }
    }

    fun buildClipboardPanel(
        context: Context,
        theme: KeyboardThemePreset,
        entries: List<ClipboardEntry>,
        onPaste: (String) -> Unit,
        onTogglePin: (String) -> Unit,
        onDelete: (String) -> Unit,
        onClearUnpinned: () -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val root = panelContainer(context, theme)
        val header = panelHeader(context, theme, "الحافظة الذكية (${entries.size})", onBackToKeys) { row ->
            if (entries.any { !it.pinned }) {
                row.addView(smallChip(context, theme, "مسح غير المثبت", true) { onClearUnpinned() })
            }
        }
        root.addView(header)

        if (entries.isEmpty()) {
            root.addView(infoText(context, theme, "الحافظة فارغة الآن. أي نص تنسخه (خارج حقول كلمات المرور) سيُحفظ هنا ويمكنك تثبيته."))
            return root
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 196))
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        entries.forEach { entry ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = pillBg(theme.keyColor, 10, context)
                setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { setMargins(0, 0, 0, dp(context, 6)) }
            }

            val textTv = TextView(context).apply {
                text = (if (entry.pinned) "📌 " else "") + entry.text.replace('\n', ' ').take(90)
                setTextColor(theme.textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 2
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onPaste(entry.text) }
            }

            val pinBtn = TextView(context).apply {
                text = if (entry.pinned) "إلغاء التثبيت" else "تثبيت"
                setTextColor(if (entry.pinned) contrastOnHighlight(theme.highlightColor) else theme.subTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                background = pillBg(if (entry.pinned) theme.highlightColor else theme.accentKeyColor, 8, context)
                setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
                setOnClickListener { onTogglePin(entry.id) }
            }

            val delBtn = TextView(context).apply {
                text = "✕"
                setTextColor(theme.subTextColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(context, 10), dp(context, 4), dp(context, 6), dp(context, 4))
                setOnClickListener { onDelete(entry.id) }
            }

            card.addView(textTv)
            card.addView(pinBtn)
            card.addView(delBtn)
            list.addView(card)
        }
        scroll.addView(list)
        root.addView(scroll)
        return root
    }

    fun buildEmojiStickerKitchenPanel(
        context: Context,
        theme: KeyboardThemePreset,
        selectedTab: Int,
        kitchenLeft: String,
        kitchenRight: String,
        onSelectTab: (Int) -> Unit,
        onSelectEmoji: (String) -> Unit,
        onSendStickerPreset: (SanadStickerPreset) -> Unit,
        onPickKitchenLeft: (String) -> Unit,
        onPickKitchenRight: (String) -> Unit,
        onSendKitchenMashup: (String, String) -> Unit,
        onBackspace: () -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val root = panelContainer(context, theme)
        val header = panelHeader(context, theme, "إيموجي وملصقات ودمج", onBackToKeys) { row ->
            row.addView(smallChip(context, theme, "⌫", false) { onBackspace() })
        }
        root.addView(header)

        val tabsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(context, 2), 0, dp(context, 6))
        }
        val tabNames = listOf("😀 إيموجي", "🏷️ ملصقات", "🧪 Emoji Kitchen")
        tabNames.forEachIndexed { idx, label ->
            val btn = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(if (selectedTab == idx) contrastOnHighlight(theme.highlightColor) else theme.textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.DEFAULT_BOLD
                background = pillBg(if (selectedTab == idx) theme.highlightColor else theme.accentKeyColor, 10, context)
                setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(context, 2), 0, dp(context, 2), 0)
                }
                setOnClickListener { onSelectTab(idx) }
            }
            tabsRow.addView(btn)
        }
        root.addView(tabsRow)

        val bodyScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 165))
        }
        val bodyCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        when (selectedTab) {
            0 -> {
                EmojiAndStickerEngine.EMOJI_GROUPS.forEach { (groupName, emojis) ->
                    bodyCol.addView(infoText(context, theme, groupName))
                    emojis.chunked(8).forEach { rowEmojis ->
                        val row = LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            layoutDirection = View.LAYOUT_DIRECTION_LTR
                        }
                        rowEmojis.forEach { em ->
                            val tv = TextView(context).apply {
                                text = em
                                gravity = Gravity.CENTER
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                                setPadding(0, dp(context, 4), 0, dp(context, 4))
                                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                                setOnClickListener { onSelectEmoji(em) }
                            }
                            row.addView(tv)
                        }
                        bodyCol.addView(row)
                    }
                }
            }
            1 -> {
                bodyCol.addView(infoText(context, theme, "اضغط لإرسال ملصق سَنَد الداعم مباشرة في تطبيقات المحادثة:"))
                EmojiAndStickerEngine.SANAD_STICKERS.chunked(2).forEach { pair ->
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, dp(context, 3), 0, dp(context, 3))
                    }
                    pair.forEach { sticker ->
                        val card = TextView(context).apply {
                            text = "${sticker.emoji}  ${sticker.titleAr}"
                            gravity = Gravity.CENTER
                            setTextColor(Color.WHITE)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                            typeface = Typeface.DEFAULT_BOLD
                            background = pillBg(sticker.primaryHex, 12, context)
                            setPadding(dp(context, 8), dp(context, 12), dp(context, 8), dp(context, 12))
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                                setMargins(dp(context, 3), 0, dp(context, 3), 0)
                            }
                            setOnClickListener { onSendStickerPreset(sticker) }
                        }
                        row.addView(card)
                    }
                    bodyCol.addView(row)
                }
            }
            else -> {
                val previewRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(context, 6), dp(context, 4), dp(context, 6), dp(context, 6))
                }
                val previewBmp: Bitmap = EmojiAndStickerEngine.renderEmojiKitchenBitmap(kitchenLeft, kitchenRight, 192)
                val previewImg = ImageView(context).apply {
                    setImageBitmap(previewBmp)
                    layoutParams = LinearLayout.LayoutParams(dp(context, 56), dp(context, 56))
                }
                val sendBtn = Button(context).apply {
                    text = "إرسال دمج $kitchenLeft + $kitchenRight كملصق"
                    setTextColor(Color.parseColor("#0A2522"))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    typeface = Typeface.DEFAULT_BOLD
                    background = pillBg(theme.highlightColor, 12, context)
                    layoutParams = LinearLayout.LayoutParams(0, dp(context, 44), 1f).apply {
                        setMargins(dp(context, 8), 0, 0, 0)
                    }
                    setOnClickListener { onSendKitchenMashup(kitchenLeft, kitchenRight) }
                }
                previewRow.addView(previewImg)
                previewRow.addView(sendBtn)
                bodyCol.addView(previewRow)

                bodyCol.addView(emojiPickerStrip(context, theme, "الإيموجي الأساسي:", EmojiAndStickerEngine.KITCHEN_LEFT_EMOJIS, kitchenLeft, onPickKitchenLeft))
                bodyCol.addView(emojiPickerStrip(context, theme, "إيموجي الإضافة:", EmojiAndStickerEngine.KITCHEN_RIGHT_EMOJIS, kitchenRight, onPickKitchenRight))
            }
        }

        bodyScroll.addView(bodyCol)
        root.addView(bodyScroll)
        return root
    }

    fun buildHandwritingPanel(
        context: Context,
        theme: KeyboardThemePreset,
        canvasView: HandwritingCanvasView,
        statusText: String?,
        isBusy: Boolean,
        onRecognize: () -> Unit,
        onUndo: () -> Unit,
        onClear: () -> Unit,
        onInsertSpace: () -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val root = panelContainer(context, theme)
        val header = panelHeader(context, theme, "الكتابة بخط اليد (AI)", onBackToKeys) { row ->
            row.addView(smallChip(context, theme, "تراجع", false) { onUndo() })
            row.addView(smallChip(context, theme, "مسح", false) { onClear() })
        }
        root.addView(header)

        if (!statusText.isNullOrBlank()) {
            root.addView(infoText(context, theme, statusText))
        }

        canvasView.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 138),
        ).apply { setMargins(0, dp(context, 4), 0, dp(context, 6)) }
        (canvasView.parent as? LinearLayout)?.removeView(canvasView)
        root.addView(canvasView)

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        actions.addView(actionButton(context, theme, if (isBusy) "جارٍ التعرف..." else "✨ تعرّف وإدراج", true, 2f) {
            if (!isBusy) onRecognize()
        })
        actions.addView(actionButton(context, theme, "مسافة", false, 1f) { onInsertSpace() })
        root.addView(actions)
        return root
    }

    fun buildAiWritingPanel(
        context: Context,
        theme: KeyboardThemePreset,
        sourcePreview: String,
        aiPreview: String?,
        statusMessage: String?,
        isBusy: Boolean,
        onRunMode: (AiWritingMode) -> Unit,
        onApplyPreview: (String, Boolean) -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val root = panelContainer(context, theme)
        root.addView(panelHeader(context, theme, "أدوات الكتابة بالذكاء الاصطناعي", onBackToKeys))

        val modesRow = HorizontalScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val innerRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        AiWritingMode.entries.forEach { mode ->
            innerRow.addView(
                smallChip(context, theme, mode.labelAr, true) {
                    if (!isBusy) onRunMode(mode)
                }
            )
        }
        modesRow.addView(innerRow)
        root.addView(modesRow)

        val body = TextView(context).apply {
            text = when {
                isBusy -> "جارٍ التحسين عبر Gemini AI..."
                !aiPreview.isNullOrBlank() -> aiPreview
                !statusMessage.isNullOrBlank() -> statusMessage
                sourcePreview.isBlank() -> "اكتب جملة في الحقل ثم اضغط أحد أزرار التحسين بالأعلى."
                else -> "النص الحالي: «${sourcePreview.take(110)}»"
            }
            setTextColor(theme.textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = pillBg(theme.keyColor, 10, context)
            setPadding(dp(context, 10), dp(context, 10), dp(context, 10), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 92)).apply {
                setMargins(0, dp(context, 6), 0, dp(context, 6))
            }
        }
        root.addView(body)

        if (!aiPreview.isNullOrBlank() && !isBusy) {
            val applyRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            applyRow.addView(actionButton(context, theme, "استبدال النص", true, 1f) { onApplyPreview(aiPreview, true) })
            applyRow.addView(actionButton(context, theme, "إدراج بجانبه", false, 1f) { onApplyPreview(aiPreview, false) })
            root.addView(applyRow)
        }
        return root
    }

    fun buildTranslatePanel(
        context: Context,
        theme: KeyboardThemePreset,
        sourcePreview: String,
        translatedPreview: String?,
        statusMessage: String?,
        isBusy: Boolean,
        onTranslateTo: (String) -> Unit,
        onApplyTranslation: (String, Boolean) -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val root = panelContainer(context, theme)
        root.addView(panelHeader(context, theme, "الترجمة الفورية داخل الكيبورد", onBackToKeys))

        val langs = listOf("English", "العربية", "الفرنسية", "الإسبانية", "التركية", "الألمانية")
        val langScroll = HorizontalScrollView(context)
        val langRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        langs.forEach { lang ->
            langRow.addView(smallChip(context, theme, "إلى $lang", true) {
                if (!isBusy) onTranslateTo(lang)
            })
        }
        langScroll.addView(langRow)
        root.addView(langScroll)

        val previewTv = TextView(context).apply {
            text = when {
                isBusy -> "جارٍ الترجمة..."
                !translatedPreview.isNullOrBlank() -> translatedPreview
                !statusMessage.isNullOrBlank() -> statusMessage
                sourcePreview.isBlank() -> "اكتب النص في الحقل أولاً ثم اختر اللغة المراد الترجمة إليها."
                else -> "المصدر: «${sourcePreview.take(100)}»"
            }
            setTextColor(theme.textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            background = pillBg(theme.keyColor, 10, context)
            setPadding(dp(context, 10), dp(context, 10), dp(context, 10), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 92)).apply {
                setMargins(0, dp(context, 6), 0, dp(context, 6))
            }
        }
        root.addView(previewTv)

        if (!translatedPreview.isNullOrBlank() && !isBusy) {
            val applyRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            applyRow.addView(actionButton(context, theme, "استبدال بالترجمة", true, 1f) { onApplyTranslation(translatedPreview, true) })
            applyRow.addView(actionButton(context, theme, "إدراج إضافي", false, 1f) { onApplyTranslation(translatedPreview, false) })
            root.addView(applyRow)
        }
        return root
    }

    fun buildVoiceRamblerPanel(
        context: Context,
        theme: KeyboardThemePreset,
        isListening: Boolean,
        isRamblerAiMode: Boolean,
        isProcessingAi: Boolean,
        liveTranscript: String,
        polishedOutput: String?,
        statusMessage: String?,
        onToggleMode: (Boolean) -> Unit,
        onStartOrStopListening: () -> Unit,
        onRequestMicPermission: () -> Unit,
        onInsertText: (String) -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val root = panelContainer(context, theme)
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

        root.addView(panelHeader(context, theme, if (isRamblerAiMode) "🎤 Rambler — إملاء ذكي (AI)" else "🎤 إملاء صوتي مباشر", onBackToKeys))

        val toggleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        toggleRow.addView(actionButton(context, theme, "✨ Rambler AI", isRamblerAiMode, 1f) { onToggleMode(true) })
        toggleRow.addView(actionButton(context, theme, "صوت مباشر / أوفلاين", !isRamblerAiMode, 1f) { onToggleMode(false) })
        root.addView(toggleRow)

        val statusBox = TextView(context).apply {
            text = when {
                !hasMic -> "يرجى منح صلاحية الميكروفون أولاً لتشغيل الإملاء الصوتي وRambler داخل الكيبورد."
                isProcessingAi -> "✨ Rambler يرتّب كلامك ويضيف الترقيم الآن..."
                !polishedOutput.isNullOrBlank() -> polishedOutput
                liveTranscript.isNotBlank() -> liveTranscript
                !statusMessage.isNullOrBlank() -> statusMessage
                isListening -> "🎙️ أتحدث الآن... (تكلّم بعفوية)"
                else -> if (isRamblerAiMode) {
                    "اضغط تحدث وسرد أفكارك بطبيعية؛ سيحوّلها Rambler إلى نص مرتب وخالٍ من الحشو."
                } else {
                    "اضغط تحدث للإملاء الصوتي (يعمل أوفلاين عند توفر حزمة اللغة في جهازك)."
                }
            }
            setTextColor(theme.textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = pillBg(theme.keyColor, 10, context)
            setPadding(dp(context, 10), dp(context, 10), dp(context, 10), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 92)).apply {
                setMargins(0, dp(context, 6), 0, dp(context, 6))
            }
        }
        root.addView(statusBox)

        val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        if (!hasMic) {
            btnRow.addView(actionButton(context, theme, "منح إذن الميكروفون الآن", true, 1f) { onRequestMicPermission() })
        } else {
            btnRow.addView(
                actionButton(
                    context,
                    theme,
                    if (isListening) "⏹️ إيقاف ومعالجة" else "🎙️ ابدأ التحدث",
                    true,
                    1.2f,
                ) { onStartOrStopListening() }
            )
            val ready = polishedOutput ?: liveTranscript
            if (ready.isNotBlank() && !isListening && !isProcessingAi) {
                btnRow.addView(actionButton(context, theme, "إدراج النص", false, 1f) { onInsertText(ready) })
            }
        }
        root.addView(btnRow)
        return root
    }

    fun buildCustomizePanel(
        context: Context,
        prefs: KeyboardPreferences,
        onToggleNumberRow: () -> Unit,
        onToggleGlide: () -> Unit,
        onToggleAutoCorrect: () -> Unit,
        onToggleFranco: () -> Unit,
        onCycleLayoutMode: () -> Unit,
        onAdjustHeight: (Float) -> Unit,
        onSelectTheme: (KeyboardThemePreset) -> Unit,
        onOpenOcrScanner: () -> Unit,
        onOpenPhotoThemePicker: () -> Unit,
        onBackToKeys: () -> Unit,
    ): View {
        val theme = prefs.themePreset
        val root = panelContainer(context, theme)
        root.addView(panelHeader(context, theme, "تخصيص وشكل الكيبورد والأدوات", onBackToKeys))

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 190))
        }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val row1 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(actionButton(context, theme, "صف الأرقام: ${if (prefs.showNumberRow) "✓" else "✕"}", prefs.showNumberRow, 1f) { onToggleNumberRow() })
        row1.addView(actionButton(context, theme, "السحب: ${if (prefs.glideTypingEnabled) "✓" else "✕"}", prefs.glideTypingEnabled, 1f) { onToggleGlide() })
        col.addView(row1)

        val row2 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(actionButton(context, theme, "التصحيح: ${if (prefs.autoCorrectEnabled) "✓" else "✕"}", prefs.autoCorrectEnabled, 1f) { onToggleAutoCorrect() })
        row2.addView(actionButton(context, theme, "فرانكو→عربي: ${if (prefs.francoModeEnabled) "✓" else "✕"}", prefs.francoModeEnabled, 1f) { onToggleFranco() })
        col.addView(row2)

        val row3 = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        row3.addView(actionButton(context, theme, "الوضع: ${prefs.layoutMode.titleAr}", true, 1.4f) { onCycleLayoutMode() })
        row3.addView(actionButton(context, theme, "أصغر -", false, 0.8f) { onAdjustHeight(-0.08f) })
        row3.addView(actionButton(context, theme, "أكبر +", false, 0.8f) { onAdjustHeight(0.08f) })
        col.addView(row3)

        col.addView(infoText(context, theme, "الثيمات:"))
        val themesScroll = HorizontalScrollView(context)
        val themesRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        KeyboardThemePreset.entries.forEach { preset ->
            if (preset != KeyboardThemePreset.CUSTOM_PHOTO || !prefs.customPhotoPath.isNullOrBlank()) {
                themesRow.addView(smallChip(context, theme, preset.titleAr, prefs.themePreset == preset) {
                    onSelectTheme(preset)
                })
            }
        }
        themesScroll.addView(themesRow)
        col.addView(themesScroll)

        val toolsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(context, 4), 0, 0)
        }
        toolsRow.addView(actionButton(context, theme, "📷 مسح نص من ورقة", true, 1f) { onOpenOcrScanner() })
        toolsRow.addView(actionButton(context, theme, "🖼️ خلفية صورة", false, 1f) { onOpenPhotoThemePicker() })
        col.addView(toolsRow)

        scroll.addView(col)
        root.addView(scroll)
        return root
    }

    private fun emojiPickerStrip(
        context: Context,
        theme: KeyboardThemePreset,
        title: String,
        items: List<String>,
        selected: String,
        onPick: (String) -> Unit,
    ): View {
        val wrapper = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(infoText(context, theme, title))
        val hsv = HorizontalScrollView(context)
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEach { em ->
            val tv = TextView(context).apply {
                text = em
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                background = pillBg(if (em == selected) theme.highlightColor else theme.keyColor, 8, context)
                setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { setMargins(dp(context, 2), 0, dp(context, 2), 0) }
                setOnClickListener { onPick(em) }
            }
            row.addView(tv)
        }
        hsv.addView(row)
        wrapper.addView(hsv)
        return wrapper
    }

    private fun panelContainer(context: Context, theme: KeyboardThemePreset): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.backgroundColor)
            setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 8))
        }
    }

    private fun panelHeader(
        context: Context,
        theme: KeyboardThemePreset,
        title: String,
        onBackToKeys: () -> Unit,
        extraActions: ((LinearLayout) -> Unit)? = null,
    ): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 6))

            addView(smallChip(context, theme, "⌨️ لوحة المفاتيح", false) { onBackToKeys() })
            addView(
                TextView(context).apply {
                    text = title
                    setTextColor(theme.textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
            )
            extraActions?.invoke(this)
        }
    }

    private fun infoText(context: Context, theme: KeyboardThemePreset, msg: String): TextView {
        return TextView(context).apply {
            text = msg
            setTextColor(theme.subTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4))
        }
    }

    private fun smallChip(
        context: Context,
        theme: KeyboardThemePreset,
        label: String,
        highlighted: Boolean,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(if (highlighted) contrastOnHighlight(theme.highlightColor) else theme.textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            background = pillBg(if (highlighted) theme.highlightColor else theme.accentKeyColor, 10, context)
            setPadding(dp(context, 9), dp(context, 6), dp(context, 9), dp(context, 6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { setMargins(dp(context, 2), 0, dp(context, 2), 0) }
            setOnClickListener { onClick() }
        }
    }

    private fun actionButton(
        context: Context,
        theme: KeyboardThemePreset,
        label: String,
        highlighted: Boolean,
        weight: Float,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (highlighted) contrastOnHighlight(theme.highlightColor) else theme.textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            background = pillBg(if (highlighted) theme.highlightColor else theme.keyColor, 10, context)
            setPadding(dp(context, 8), dp(context, 10), dp(context, 8), dp(context, 10))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
                setMargins(dp(context, 3), dp(context, 2), dp(context, 3), dp(context, 2))
            }
            setOnClickListener { onClick() }
        }
    }
}
