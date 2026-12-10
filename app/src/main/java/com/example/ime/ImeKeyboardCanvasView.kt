package com.example.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot

enum class KeyboardPage {
    ARABIC,
    ENGLISH,
    FRANCO,
    SYMBOLS,
}

/**
 * High-performance Canvas keyboard view supporting:
 * - Arabic, English, Franco-to-Arabic, and Symbols layouts + optional Number row
 * - Continuous Glide/Swipe typing across letter keys with visual trail ribbon
 * - Spacebar horizontal drag for precision cursor control
 * - Resizable height scale and Theme presets
 */
class ImeKeyboardCanvasView(
    context: Context,
) : View(context) {

    interface Listener {
        fun onKeyCharacter(charText: String)
        fun onBackspace()
        fun onBackspaceRepeat()
        fun onEnterOrSearch()
        fun onToggleLanguagePage()
        fun onToggleSymbolsPage()
        fun onToggleShift()
        fun onSwipeWordGesture(points: List<SwipePoint>, keyBoxes: List<KeyHitBox>)
        fun onCursorMoveSteps(stepsDelta: Int)
    }

    private data class KeyRect(
        val id: String,
        val label: String,
        val rect: RectF,
        val isAccent: Boolean = false,
        val isPrimaryHighlight: Boolean = false,
        val isLetterForSwipe: Boolean = false,
        val action: KeyAction = KeyAction.CHAR,
    )

    private enum class KeyAction {
        CHAR,
        SHIFT,
        BACKSPACE,
        SYMBOLS,
        LANG,
        SPACE,
        ENTER,
    }

    var listener: Listener? = null

    private var themePreset: KeyboardThemePreset = KeyboardThemePreset.SANAD_FOREST
    private var customBgBitmap: Bitmap? = null
    private var currentPage: KeyboardPage = KeyboardPage.ARABIC
    private var isShifted: Boolean = false
    private var showNumberRow: Boolean = true
    private var glideTypingEnabled: Boolean = true
    private var heightScale: Float = 1.0f
    private var langKeyLabel: String? = null
    private var lettersKeyLabel: String? = null

    private val keyRects = ArrayList<KeyRect>()
    private val swipeTrail = ArrayList<SwipePoint>()
    private var activePointerKey: KeyRect? = null
    private var isSwipeGestureActive = false
    private var isSpaceCursorDragging = false
    private var lastSpaceDragX = 0f
    private var spaceDragAccumulator = 0f
    private var downX = 0f
    private var downY = 0f

    private var backspaceRepeatRunnable: Runnable? = null
    private var backspaceDidRepeat = false

    private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val swipePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val scrimPaint = Paint().apply {
        color = Color.parseColor("#880A181A")
    }
    private val swipePath = Path()

    fun configure(
        theme: KeyboardThemePreset,
        backgroundBitmap: Bitmap?,
        page: KeyboardPage,
        shifted: Boolean,
        numberRow: Boolean,
        glideEnabled: Boolean,
        scale: Float,
        langKeyLabel: String? = null,
        lettersKeyLabel: String? = null,
    ) {
        val heightChanged = this.showNumberRow != numberRow || abs(this.heightScale - scale) > 0.01f
        this.themePreset = theme
        this.customBgBitmap = backgroundBitmap
        this.currentPage = page
        this.isShifted = shifted
        this.showNumberRow = numberRow
        this.glideTypingEnabled = glideEnabled
        this.heightScale = scale.coerceIn(0.85f, 1.25f)
        this.langKeyLabel = langKeyLabel
        this.lettersKeyLabel = lettersKeyLabel

        rebuildKeyRects(width, height)
        if (heightChanged) {
            requestLayout()
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val modeW = MeasureSpec.getMode(widthMeasureSpec)
        val measuredW = MeasureSpec.getSize(widthMeasureSpec)
        val w = if (modeW == MeasureSpec.UNSPECIFIED || measuredW <= 0) {
            resources.displayMetrics.widthPixels
        } else {
            measuredW
        }
        val rowCount = if (showNumberRow) 5 else 4
        val density = resources.displayMetrics.density
        val rowHeightPx = (48f * heightScale * density).toInt()
        val verticalPadPx = (14f * density).toInt()
        val desiredH = (rowCount * rowHeightPx) + verticalPadPx
        setMeasuredDimension(w, desiredH)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildKeyRects(w, h)
    }

    private fun rebuildKeyRects(totalW: Int, totalH: Int) {
        keyRects.clear()
        if (totalW <= 0 || totalH <= 0) return

        val density = resources.displayMetrics.density
        val padH = 4f * density
        val padV = 4f * density
        val gap = 3.5f * density

        val letterRows: List<List<String>> = when (currentPage) {
            KeyboardPage.ARABIC -> ARABIC_ROWS
            KeyboardPage.ENGLISH, KeyboardPage.FRANCO -> if (isShifted) {
                ENGLISH_ROWS.map { row -> row.map { it.uppercase() } }
            } else {
                ENGLISH_ROWS
            }
            // With the number row on, digits are already on top: show extra symbols instead.
            KeyboardPage.SYMBOLS -> if (showNumberRow) SYMBOL_ROWS_WITH_NUMBER_ROW else SYMBOL_ROWS
        }

        val allRowsCount = (if (showNumberRow) 1 else 0) + letterRows.size + 1
        val availH = (totalH - padV * 2f).coerceAtLeast(100f)
        val rowH = availH / allRowsCount.toFloat()

        var currentRowIdx = 0

        if (showNumberRow) {
            val numLabels = if (currentPage == KeyboardPage.FRANCO) FRANCO_NUMBER_ROW else NUMBER_ROW
            addRowKeys(
                labels = numLabels,
                rowIdx = currentRowIdx++,
                totalW = totalW,
                padH = padH,
                padV = padV,
                gap = gap,
                rowH = rowH,
                isLetterSwipeRow = false,
            )
        }

        letterRows.forEachIndexed { idx, row ->
            val yTop = padV + currentRowIdx * rowH + gap / 2f
            val yBottom = padV + (currentRowIdx + 1) * rowH - gap / 2f
            currentRowIdx++

            val hasShift = (currentPage == KeyboardPage.ENGLISH || currentPage == KeyboardPage.FRANCO) && idx == 2
            val hasBackspace = idx == letterRows.lastIndex

            val totalWeight = row.size.toFloat() + (if (hasShift) 1.45f else 0f) + (if (hasBackspace) 1.55f else 0f)
            val usableW = totalW - padH * 2f
            var xCursor = padH

            if (hasShift) {
                val w = (usableW * 1.45f / totalWeight)
                keyRects.add(
                    KeyRect(
                        id = "shift",
                        label = if (isShifted) "⇧" else "↑",
                        rect = RectF(xCursor + gap / 2f, yTop, xCursor + w - gap / 2f, yBottom),
                        isAccent = !isShifted,
                        isPrimaryHighlight = isShifted,
                        action = KeyAction.SHIFT,
                    )
                )
                xCursor += w
            }

            row.forEach { ch ->
                val w = usableW * 1f / totalWeight
                keyRects.add(
                    KeyRect(
                        id = "ch_$ch",
                        label = ch,
                        rect = RectF(xCursor + gap / 2f, yTop, xCursor + w - gap / 2f, yBottom),
                        isLetterForSwipe = currentPage != KeyboardPage.SYMBOLS,
                        action = KeyAction.CHAR,
                    )
                )
                xCursor += w
            }

            if (hasBackspace) {
                val w = usableW * 1.55f / totalWeight
                keyRects.add(
                    KeyRect(
                        id = "backspace",
                        label = "⌫",
                        rect = RectF(xCursor + gap / 2f, yTop, xCursor + w - gap / 2f, yBottom),
                        isAccent = true,
                        action = KeyAction.BACKSPACE,
                    )
                )
            }
        }

        // Bottom control row
        val yTop = padV + currentRowIdx * rowH + gap / 2f
        val yBottom = padV + (currentRowIdx + 1) * rowH - gap / 2f
        val usableW = totalW - padH * 2f
        val langLabel = langKeyLabel ?: when (currentPage) {
            KeyboardPage.ARABIC -> "EN"
            KeyboardPage.ENGLISH -> "FR→ع"
            KeyboardPage.FRANCO -> "عربي"
            KeyboardPage.SYMBOLS -> "عربي"
        }
        val spaceLabel = when (currentPage) {
            KeyboardPage.ARABIC -> "مسافة  ⇄"
            KeyboardPage.FRANCO -> "فرانكو → عربي  ⇄"
            else -> "Space  ⇄"
        }

        val bottomSpecs = listOf(
            Triple(if (currentPage == KeyboardPage.SYMBOLS) (lettersKeyLabel ?: "أبج") else "?123", 1.35f, KeyAction.SYMBOLS),
            Triple(langLabel, 1.45f, KeyAction.LANG),
            Triple(if (currentPage == KeyboardPage.ARABIC) "،" else ",", 0.85f, KeyAction.CHAR),
            Triple(spaceLabel, 4.1f, KeyAction.SPACE),
            Triple(".", 0.85f, KeyAction.CHAR),
            Triple("↵", 1.5f, KeyAction.ENTER),
        )
        val totalBottomWeight = bottomSpecs.sumOf { it.second.toDouble() }.toFloat()
        var xCursor = padH
        bottomSpecs.forEach { (lbl, weight, act) ->
            val w = usableW * (weight / totalBottomWeight)
            keyRects.add(
                KeyRect(
                    id = "bot_$lbl",
                    label = lbl,
                    rect = RectF(xCursor + gap / 2f, yTop, xCursor + w - gap / 2f, yBottom),
                    isAccent = act == KeyAction.SYMBOLS || act == KeyAction.LANG,
                    isPrimaryHighlight = act == KeyAction.ENTER,
                    action = act,
                )
            )
            xCursor += w
        }
    }

    private fun addRowKeys(
        labels: List<String>,
        rowIdx: Int,
        totalW: Int,
        padH: Float,
        padV: Float,
        gap: Float,
        rowH: Float,
        isLetterSwipeRow: Boolean,
    ) {
        val yTop = padV + rowIdx * rowH + gap / 2f
        val yBottom = padV + (rowIdx + 1) * rowH - gap / 2f
        val usableW = totalW - padH * 2f
        val w = usableW / labels.size.toFloat()
        var xCursor = padH
        labels.forEach { lbl ->
            keyRects.add(
                KeyRect(
                    id = "row_${rowIdx}_$lbl",
                    label = lbl,
                    rect = RectF(xCursor + gap / 2f, yTop, xCursor + w - gap / 2f, yBottom),
                    isLetterForSwipe = isLetterSwipeRow,
                    action = KeyAction.CHAR,
                )
            )
            xCursor += w
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bgBmp = customBgBitmap
        if (themePreset == KeyboardThemePreset.CUSTOM_PHOTO && bgBmp != null && !bgBmp.isRecycled) {
            val dest = RectF(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawBitmap(bgBmp, null, dest, null)
            canvas.drawRect(dest, scrimPaint)
        } else {
            canvas.drawColor(themePreset.backgroundColor)
        }

        val density = resources.displayMetrics.density
        val corner = 8f * density

        keyRects.forEach { key ->
            val isPressed = activePointerKey?.id == key.id && !isSwipeGestureActive
            keyFillPaint.color = when {
                isPressed -> themePreset.highlightColor
                key.isPrimaryHighlight -> themePreset.highlightColor
                key.isAccent -> themePreset.accentKeyColor
                else -> themePreset.keyColor
            }
            canvas.drawRoundRect(key.rect, corner, corner, keyFillPaint)

            keyTextPaint.color = when {
                isPressed || key.isPrimaryHighlight -> Color.parseColor("#0A2522")
                key.action == KeyAction.LANG -> themePreset.subTextColor
                else -> themePreset.textColor
            }
            val textSp = when {
                key.label.length >= 4 -> 12f
                key.label.length >= 2 -> 14f
                else -> 17.5f
            }
            keyTextPaint.textSize = textSp * resources.displayMetrics.scaledDensity
            val textY = key.rect.centerY() - ((keyTextPaint.descent() + keyTextPaint.ascent()) / 2f)
            canvas.drawText(key.label, key.rect.centerX(), textY, keyTextPaint)
        }

        if (isSwipeGestureActive && swipeTrail.size >= 2) {
            swipePath.reset()
            swipePath.moveTo(swipeTrail.first().x, swipeTrail.first().y)
            for (i in 1 until swipeTrail.size) {
                swipePath.lineTo(swipeTrail[i].x, swipeTrail[i].y)
            }
            swipePaint.color = themePreset.highlightColor
            swipePaint.alpha = 210
            swipePaint.strokeWidth = 6f * density
            canvas.drawPath(swipePath, swipePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val density = resources.displayMetrics.density
        val swipeThresholdPx = 22f * density
        val cursorStepPx = 26f * density

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                lastSpaceDragX = x
                spaceDragAccumulator = 0f
                isSwipeGestureActive = false
                isSpaceCursorDragging = false
                swipeTrail.clear()

                val hit = findKeyAt(x, y)
                activePointerKey = hit
                if (hit?.isLetterForSwipe == true && glideTypingEnabled) {
                    swipeTrail.add(SwipePoint(x, y))
                }
                if (hit?.action == KeyAction.BACKSPACE) {
                    scheduleBackspaceRepeat()
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val hit = activePointerKey
                if (hit?.action == KeyAction.SPACE) {
                    val dx = x - lastSpaceDragX
                    lastSpaceDragX = x
                    spaceDragAccumulator += dx
                    if (abs(x - downX) > 12f * density) {
                        isSpaceCursorDragging = true
                    }
                    val steps = (spaceDragAccumulator / cursorStepPx).toInt()
                    if (steps != 0) {
                        spaceDragAccumulator -= steps * cursorStepPx
                        listener?.onCursorMoveSteps(steps)
                    }
                    return true
                }

                if (hit?.isLetterForSwipe == true && glideTypingEnabled && currentPage != KeyboardPage.SYMBOLS) {
                    swipeTrail.add(SwipePoint(x, y))
                    if (!isSwipeGestureActive && hypot(x - downX, y - downY) > swipeThresholdPx) {
                        isSwipeGestureActive = true
                    }
                    invalidate()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                cancelBackspaceRepeat()
                if (isSwipeGestureActive && swipeTrail.size >= 3) {
                    val letterBoxes = keyRects.filter { it.isLetterForSwipe }
                        .map { KeyHitBox(it.label, it.rect.centerX(), it.rect.centerY()) }
                    listener?.onSwipeWordGesture(swipeTrail.toList(), letterBoxes)
                } else if (!isSpaceCursorDragging) {
                    // Type the key that was pressed (and highlighted), so a sloppy tap that slides
                    // slightly onto a neighbouring key still types what the user aimed at.
                    val releaseHit = activePointerKey ?: findKeyAt(x, y)
                    // A held backspace already repeated: releasing must not delete once more.
                    val swallowedByRepeat = releaseHit?.action == KeyAction.BACKSPACE && backspaceDidRepeat
                    if (releaseHit != null && !swallowedByRepeat) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        dispatchKeyAction(releaseHit)
                    }
                }
                activePointerKey = null
                isSwipeGestureActive = false
                isSpaceCursorDragging = false
                swipeTrail.clear()
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                cancelBackspaceRepeat()
                activePointerKey = null
                isSwipeGestureActive = false
                isSpaceCursorDragging = false
                swipeTrail.clear()
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun dispatchKeyAction(key: KeyRect) {
        when (key.action) {
            KeyAction.CHAR -> listener?.onKeyCharacter(key.label)
            KeyAction.SHIFT -> listener?.onToggleShift()
            KeyAction.BACKSPACE -> listener?.onBackspace()
            KeyAction.SYMBOLS -> listener?.onToggleSymbolsPage()
            KeyAction.LANG -> listener?.onToggleLanguagePage()
            KeyAction.SPACE -> listener?.onKeyCharacter(" ")
            KeyAction.ENTER -> listener?.onEnterOrSearch()
        }
    }

    private fun findKeyAt(x: Float, y: Float): KeyRect? {
        return keyRects.firstOrNull { it.rect.contains(x, y) }
    }

    private fun scheduleBackspaceRepeat() {
        cancelBackspaceRepeat()
        backspaceDidRepeat = false
        val runnable = object : Runnable {
            override fun run() {
                if (activePointerKey?.action == KeyAction.BACKSPACE) {
                    backspaceDidRepeat = true
                    listener?.onBackspaceRepeat()
                    postDelayed(this, 65L)
                }
            }
        }
        backspaceRepeatRunnable = runnable
        postDelayed(runnable, 380L)
    }

    private fun cancelBackspaceRepeat() {
        backspaceRepeatRunnable?.let { removeCallbacks(it) }
        backspaceRepeatRunnable = null
    }

    companion object {
        private val NUMBER_ROW = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        private val FRANCO_NUMBER_ROW = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

        private val ARABIC_ROWS = listOf(
            listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج"),
            listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
            listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ", "د"),
        )

        private val ENGLISH_ROWS = listOf(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            listOf("z", "x", "c", "v", "b", "n", "m"),
        )

        private val SYMBOL_ROWS_WITH_NUMBER_ROW = listOf(
            listOf("~", "`", "|", "^", "=", "{", "}", "[", "]", "\\"),
            listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
            listOf("*", "\"", "'", ":", ";", "!", "?", "،", "؛"),
        )

        private val SYMBOL_ROWS = listOf(
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
            listOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/"),
            listOf("*", "\"", "'", ":", ";", "!", "?", "،", "؛"),
        )
    }
}
