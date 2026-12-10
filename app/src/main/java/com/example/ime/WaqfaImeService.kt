package com.example.ime

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.data.LocalPrefsRepository
import com.example.security.configureAppCheck
import com.example.vpn.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Sanad Smart Keyboard («كيبورد سَنَد الذكي — وقفة»).
 *
 * Features:
 * - Arabic, English, Franco-to-Arabic transliteration, Symbols & optional Number Row
 * - Glide/Swipe typing, Contextual Next-Word Suggestions & Autocorrect, Spacebar Cursor Drag
 * - Handwriting canvas (AI recognition), Voice Typing & Rambler AI Dictation, Instant Translation,
 *   AI Writing Tools, Clipboard History (with Pinning), Emoji / Stickers / Emoji Kitchen Mashups,
 *   Themes & Custom Photo Background, One-Handed / Floating / Resizable Height modes
 * - Strict Waqfa Privacy & Protection: scans non-password fields in volatile RAM only, ignores
 *   password fields & clinical/recovery words, never records typed history.
 */
class WaqfaImeService : InputMethodService(), ImeKeyboardCanvasView.Listener {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefsRepository: LocalPrefsRepository
    private lateinit var keyboardStore: KeyboardSettingsStore
    private val aiRepo = KeyboardAiRepository()

    private val slidingBuffer = StringBuilder()
    private val currentWordBuffer = StringBuilder()
    private var previousWord = ""

    /** The word the last swipe typed, and the other candidates the user can swap it for. */
    private var lastSwipeWord = ""
    private var swipeAlternatives: List<String> = emptyList()

    private var isPasswordInput = false
    private var isWaqfaConsentAccepted = false
    private var isMandatoryLocked = false

    private var currentPage = KeyboardPage.ARABIC
    private var isShifted = false

    /** Letters page the user chose globally (Arabic / English / Franco). */
    private var userLetterPage = KeyboardPage.ARABIC
    /** Letters page used in the current field (an e-mail field starts as English, say). */
    private var activeLetterPage = KeyboardPage.ARABIC
    /** A page the current field demands (numbers → symbols, e-mail / password / URL → English). */
    private var fieldForcedPage: KeyboardPage? = null
    private var fieldInputType = 0
    /** False in password / e-mail / URL / name / number fields: no suggestions, autocorrect, Franco or glide. */
    private var suggestionsAllowed = true
    private var activePanel = ImePanelMode.KEYS
    private var kbPrefs = KeyboardPreferences()
    private var cachedCustomBgBitmap: Bitmap? = null
    private var cachedCustomBgPath: String? = null

    // Feature panel state
    private var emojiTabIndex = 0
    private var kitchenLeftEmoji = "😍"
    private var kitchenRightEmoji = "🔥"
    private var aiPreviewText: String? = null
    private var aiStatusMessage: String? = null
    private var isAiBusy = false
    private var translatePreviewText: String? = null
    private var translateStatusMessage: String? = null
    private var isTranslateBusy = false
    private var handwritingStatus: String? = null
    private var isHandwritingBusy = false
    private var isRamblerAiMode = true
    private var isVoiceListening = false
    private var isRamblerProcessing = false
    private var voiceLiveTranscript = ""
    private var voicePolishedOutput: String? = null
    private var voiceStatusMsg: String? = null

    private var speechRecognizer: SpeechRecognizer? = null
    private var clipboardManager: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (isPasswordInput) return@OnPrimaryClipChangedListener
        val text = clipboardManager?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isNotBlank()) {
            keyboardStore.addClipboardClip(text)
            if (activePanel == ImePanelMode.CLIPBOARD) refreshActiveSurface()
        }
    }

    private var rootFrame: FrameLayout? = null
    private var outerShell: LinearLayout? = null
    private var suggestionRowLayout: LinearLayout? = null
    private var modeContainer: FrameLayout? = null
    private var keyboardCanvasView: ImeKeyboardCanvasView? = null
    private var handwritingCanvasView: HandwritingCanvasView? = null
    private var lockedOverlay: LinearLayout? = null

    override fun onCreate() {
        super.onCreate()
        configureAppCheck(applicationContext, null)
        prefsRepository = LocalPrefsRepository(applicationContext)
        keyboardStore = KeyboardSettingsStore(applicationContext)
        kbPrefs = keyboardStore.loadPreferences()
        reloadCustomBgIfNeeded()

        clipboardManager = getSystemService(ClipboardManager::class.java)
        clipboardManager?.addPrimaryClipChangedListener(clipListener)

        serviceScope.launch {
            prefsRepository.configFlow
                .map { it.waqfaConsentAccepted to it.mandatoryWaqfaActive }
                .distinctUntilChanged()
                .collect { (consentAccepted, mandatoryActive) ->
                    isWaqfaConsentAccepted = consentAccepted
                    isMandatoryLocked = consentAccepted && mandatoryActive
                    updateLockOverlayVisibility()
                }
        }
    }

    override fun onDestroy() {
        clipboardManager?.removePrimaryClipChangedListener(clipListener)
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        val frame = FrameLayout(this)
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val toolAndSuggestBar = buildTopBarAndSuggestions()
        val bodyHolder = FrameLayout(this)

        val canvasKb = ImeKeyboardCanvasView(this).apply {
            listener = this@WaqfaImeService
        }
        val handPad = HandwritingCanvasView(this)

        keyboardCanvasView = canvasKb
        handwritingCanvasView = handPad
        modeContainer = bodyHolder
        outerShell = shell

        shell.addView(toolAndSuggestBar)
        shell.addView(bodyHolder)

        val lockView = buildLockedOverlay()
        lockedOverlay = lockView
        rootFrame = frame

        frame.addView(shell, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        frame.addView(lockView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(260)))

        refreshActiveSurface()
        updateLockOverlayVisibility()
        return frame
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        slidingBuffer.setLength(0)
        currentWordBuffer.setLength(0)
        previousWord = ""
        clearSwipeAlternatives()
        fieldInputType = attribute?.inputType ?: 0
        isPasswordInput = WaqfaSearchDetector.isPasswordField(fieldInputType)
        suggestionsAllowed = ImeInputLogic.suggestionsAllowed(fieldInputType)
        fieldForcedPage = ImeInputLogic.forcedPageFor(fieldInputType)
        if (!restarting) {
            val forced = fieldForcedPage
            activeLetterPage = if (forced != null && forced != KeyboardPage.SYMBOLS) forced else userLetterPage
            currentPage = forced ?: activeLetterPage
        }
    }

    override fun onStartInputView(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(attribute, restarting)
        isPasswordInput = WaqfaSearchDetector.isPasswordField(attribute?.inputType ?: 0)
        kbPrefs = keyboardStore.loadPreferences()
        reloadCustomBgIfNeeded()
        // The Franco page only exists while Franco mode is on.
        if (!kbPrefs.francoModeEnabled) {
            if (userLetterPage == KeyboardPage.FRANCO) userLetterPage = KeyboardPage.ARABIC
            if (activeLetterPage == KeyboardPage.FRANCO) activeLetterPage = KeyboardPage.ARABIC
            if (currentPage == KeyboardPage.FRANCO) currentPage = KeyboardPage.ARABIC
        }
        if (!restarting) isShifted = shouldAutoShift()
        syncWordStateFromEditor()
        refreshActiveSurface()
        updateLockOverlayVisibility()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        slidingBuffer.setLength(0)
        currentWordBuffer.setLength(0)
        previousWord = ""
    }

    /** The editor confirms every text/cursor change here, so word state is re-derived from it. */
    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (isMandatoryLocked) return
        syncWordStateFromEditor()
        if (!isShifted && shouldAutoShift()) setShifted(true)
        updateSuggestionsStrip()
    }

    /**
     * Re-reads the word before the cursor from the editor so suggestions, autocorrect and the
     * next-word context stay correct after backspace, cursor moves, taps and pastes.
     * Never reads the field when suggestions are off (password, e-mail, ...).
     */
    private fun syncWordStateFromEditor() {
        if (!suggestionsAllowed) {
            currentWordBuffer.setLength(0)
            previousWord = ""
            return
        }
        val before = currentInputConnection?.getTextBeforeCursor(40, 0) ?: return
        val token = ImeInputLogic.trailingWord(before, allowFrancoDigits = currentPage == KeyboardPage.FRANCO)
        currentWordBuffer.setLength(0)
        currentWordBuffer.append(token)
        previousWord = ImeInputLogic.previousWord(before, token)
    }

    /** Capitalise the first English letter of a sentence when the field asks for it. */
    private fun shouldAutoShift(): Boolean {
        if (currentPage != KeyboardPage.ENGLISH || !suggestionsAllowed) return false
        val ic = currentInputConnection ?: return false
        return runCatching { ic.getCursorCapsMode(fieldInputType) != 0 }.getOrDefault(false)
    }

    private fun setShifted(value: Boolean) {
        isShifted = value
        keyboardCanvasView?.let { configureKeyboardView(it) }
    }

    private fun configureKeyboardView(view: ImeKeyboardCanvasView) {
        view.configure(
            theme = kbPrefs.themePreset,
            backgroundBitmap = cachedCustomBgBitmap,
            page = currentPage,
            shifted = isShifted,
            numberRow = kbPrefs.showNumberRow,
            glideEnabled = kbPrefs.glideTypingEnabled && suggestionsAllowed,
            scale = kbPrefs.heightScale,
            langKeyLabel = languageKeyLabel(),
            lettersKeyLabel = if (activeLetterPage == KeyboardPage.ARABIC) "أبج" else "ABC",
        )
    }

    /** The language key is labelled with the page it will switch to. */
    private fun languageKeyLabel(): String =
        when (ImeInputLogic.nextLetterPage(activeLetterPage, kbPrefs.francoModeEnabled)) {
            KeyboardPage.ARABIC, KeyboardPage.SYMBOLS -> "عربي"
            KeyboardPage.ENGLISH -> "EN"
            KeyboardPage.FRANCO -> "FR→ع"
        }

    private fun buildTopBarAndSuggestions(): LinearLayout {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val toolsScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val toolButtons = listOf(
            "⌨️" to { switchPanel(ImePanelMode.KEYS) },
            "📋" to { switchPanel(if (activePanel == ImePanelMode.CLIPBOARD) ImePanelMode.KEYS else ImePanelMode.CLIPBOARD) },
            "😀" to { switchPanel(if (activePanel == ImePanelMode.EMOJI_KITCHEN) ImePanelMode.KEYS else ImePanelMode.EMOJI_KITCHEN) },
            "✍️" to { switchPanel(if (activePanel == ImePanelMode.HANDWRITING) ImePanelMode.KEYS else ImePanelMode.HANDWRITING) },
            "✨" to { switchPanel(if (activePanel == ImePanelMode.AI_TOOLS) ImePanelMode.KEYS else ImePanelMode.AI_TOOLS) },
            "🌐" to { switchPanel(if (activePanel == ImePanelMode.TRANSLATE) ImePanelMode.KEYS else ImePanelMode.TRANSLATE) },
            "🎤" to { switchPanel(if (activePanel == ImePanelMode.VOICE_RAMBLER) ImePanelMode.KEYS else ImePanelMode.VOICE_RAMBLER) },
            "📷" to { launchKeyboardTools(KeyboardToolsActivity.SECTION_OCR) },
            "⚙️" to { switchPanel(if (activePanel == ImePanelMode.CUSTOMIZE) ImePanelMode.KEYS else ImePanelMode.CUSTOMIZE) },
            "⇄" to {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showInputMethodPicker()
            },
        )
        toolButtons.forEach { (icon, action) ->
            toolsRow.addView(
                TextView(this).apply {
                    text = icon
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { setMargins(dp(2), 0, dp(2), 0) }
                    background = ImeFeaturePanels.pillBg(kbPrefs.themePreset.accentKeyColor, 10, this@WaqfaImeService)
                    setOnClickListener { action() }
                }
            )
        }
        toolsScroll.addView(toolsRow)

        val suggestionsBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(2), dp(6), dp(4))
        }
        suggestionRowLayout = suggestionsBar

        wrapper.addView(toolsScroll)
        wrapper.addView(suggestionsBar)
        return wrapper
    }

    private fun switchPanel(panel: ImePanelMode) {
        activePanel = panel
        refreshActiveSurface()
    }

    private fun refreshActiveSurface() {
        val theme = kbPrefs.themePreset
        rootFrame?.setBackgroundColor(theme.backgroundColor)
        outerShell?.setBackgroundColor(theme.backgroundColor)
        updateSuggestionsStrip()

        val container = modeContainer ?: return
        container.removeAllViews()

        if (activePanel == ImePanelMode.KEYS) {
            val kbView = keyboardCanvasView ?: return
            (kbView.parent as? FrameLayout)?.removeView(kbView)
            configureKeyboardView(kbView)
            val displayWidth = resources.displayMetrics.widthPixels
            val lp = when (kbPrefs.layoutMode) {
                KeyboardLayoutMode.STANDARD -> FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                )
                KeyboardLayoutMode.ONE_HANDED_RIGHT -> FrameLayout.LayoutParams(
                    (displayWidth * 0.84f).toInt(),
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.END,
                )
                KeyboardLayoutMode.ONE_HANDED_LEFT -> FrameLayout.LayoutParams(
                    (displayWidth * 0.84f).toInt(),
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.START,
                )
                KeyboardLayoutMode.FLOATING -> FrameLayout.LayoutParams(
                    (displayWidth * 0.90f).toInt(),
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_HORIZONTAL,
                ).apply { setMargins(0, dp(6), 0, dp(14)) }
            }
            container.addView(kbView, lp)
            return
        }

        val panelView: View = when (activePanel) {
            ImePanelMode.CLIPBOARD -> ImeFeaturePanels.buildClipboardPanel(
                context = this,
                theme = theme,
                entries = keyboardStore.loadClipboardHistory(),
                onPaste = { clip -> commitExternalText(clip); switchPanel(ImePanelMode.KEYS) },
                onTogglePin = { id -> keyboardStore.toggleClipboardPin(id); refreshActiveSurface() },
                onDelete = { id -> keyboardStore.deleteClipboardEntry(id); refreshActiveSurface() },
                onClearUnpinned = { keyboardStore.clearUnpinnedClipboard(); refreshActiveSurface() },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.EMOJI_KITCHEN -> ImeFeaturePanels.buildEmojiStickerKitchenPanel(
                context = this,
                theme = theme,
                selectedTab = emojiTabIndex,
                kitchenLeft = kitchenLeftEmoji,
                kitchenRight = kitchenRightEmoji,
                onSelectTab = { emojiTabIndex = it; refreshActiveSurface() },
                onSelectEmoji = { em -> commitTextAndScan(em) },
                onSendStickerPreset = { preset ->
                    val bmp = EmojiAndStickerEngine.renderStickerPresetBitmap(preset)
                    EmojiAndStickerEngine.commitStickerOrFallback(
                        context = this,
                        ic = currentInputConnection,
                        editorInfo = currentInputEditorInfo,
                        bitmap = bmp,
                        filePrefix = "sticker_${preset.id}",
                        description = preset.titleAr,
                        fallbackText = "${preset.emoji} ${preset.titleAr} ",
                    )
                },
                onPickKitchenLeft = { kitchenLeftEmoji = it; refreshActiveSurface() },
                onPickKitchenRight = { kitchenRightEmoji = it; refreshActiveSurface() },
                onSendKitchenMashup = { left, right ->
                    val bmp = EmojiAndStickerEngine.renderEmojiKitchenBitmap(left, right)
                    EmojiAndStickerEngine.commitStickerOrFallback(
                        context = this,
                        ic = currentInputConnection,
                        editorInfo = currentInputEditorInfo,
                        bitmap = bmp,
                        filePrefix = "kitchen",
                        description = "$left+$right",
                        fallbackText = "$left$right ",
                    )
                },
                onBackspace = { onBackspace() },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.HANDWRITING -> ImeFeaturePanels.buildHandwritingPanel(
                context = this,
                theme = theme,
                canvasView = handwritingCanvasView ?: HandwritingCanvasView(this),
                statusText = handwritingStatus,
                isBusy = isHandwritingBusy,
                onRecognize = { recognizeHandwriting() },
                onUndo = { handwritingCanvasView?.undoLastStroke() },
                onClear = { handwritingCanvasView?.clearCanvas(); handwritingStatus = null; refreshActiveSurface() },
                onInsertSpace = { onKeyCharacter(" ") },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.AI_TOOLS -> ImeFeaturePanels.buildAiWritingPanel(
                context = this,
                theme = theme,
                sourcePreview = readEditableContextText(),
                aiPreview = aiPreviewText,
                statusMessage = aiStatusMessage,
                isBusy = isAiBusy,
                onRunMode = { mode -> runAiWritingTool(mode) },
                onApplyPreview = { text, replace -> applyAiOrTranslatedText(text, replace) },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.TRANSLATE -> ImeFeaturePanels.buildTranslatePanel(
                context = this,
                theme = theme,
                sourcePreview = readEditableContextText(),
                translatedPreview = translatePreviewText,
                statusMessage = translateStatusMessage,
                isBusy = isTranslateBusy,
                onTranslateTo = { lang -> runInstantTranslation(lang) },
                onApplyTranslation = { text, replace -> applyAiOrTranslatedText(text, replace) },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.VOICE_RAMBLER -> ImeFeaturePanels.buildVoiceRamblerPanel(
                context = this,
                theme = theme,
                isListening = isVoiceListening,
                isRamblerAiMode = isRamblerAiMode,
                isProcessingAi = isRamblerProcessing,
                liveTranscript = voiceLiveTranscript,
                polishedOutput = voicePolishedOutput,
                statusMessage = voiceStatusMsg,
                onToggleMode = { isRamblerAiMode = it; refreshActiveSurface() },
                onStartOrStopListening = { toggleInlineVoiceListening() },
                onRequestMicPermission = { launchKeyboardTools(KeyboardToolsActivity.SECTION_MIC) },
                onInsertText = { txt -> commitExternalText("$txt "); voicePolishedOutput = null; voiceLiveTranscript = ""; switchPanel(ImePanelMode.KEYS) },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.CUSTOMIZE -> ImeFeaturePanels.buildCustomizePanel(
                context = this,
                prefs = kbPrefs,
                onToggleNumberRow = { keyboardStore.setShowNumberRow(!kbPrefs.showNumberRow); reloadPrefsAndRefresh() },
                onToggleGlide = { keyboardStore.setGlideTypingEnabled(!kbPrefs.glideTypingEnabled); reloadPrefsAndRefresh() },
                onToggleAutoCorrect = { keyboardStore.setAutoCorrectEnabled(!kbPrefs.autoCorrectEnabled); reloadPrefsAndRefresh() },
                onToggleFranco = { keyboardStore.setFrancoModeEnabled(!kbPrefs.francoModeEnabled); reloadPrefsAndRefresh() },
                onCycleLayoutMode = {
                    val modes = KeyboardLayoutMode.entries
                    val next = modes[(modes.indexOf(kbPrefs.layoutMode) + 1) % modes.size]
                    keyboardStore.setLayoutMode(next)
                    reloadPrefsAndRefresh()
                },
                onAdjustHeight = { delta ->
                    keyboardStore.setHeightScale(kbPrefs.heightScale + delta)
                    reloadPrefsAndRefresh()
                },
                onSelectTheme = { preset ->
                    keyboardStore.setThemePreset(preset)
                    reloadPrefsAndRefresh()
                },
                onOpenOcrScanner = { launchKeyboardTools(KeyboardToolsActivity.SECTION_OCR) },
                onOpenPhotoThemePicker = { launchKeyboardTools(KeyboardToolsActivity.SECTION_THEME_PHOTO) },
                onBackToKeys = { switchPanel(ImePanelMode.KEYS) },
            )
            ImePanelMode.KEYS -> View(this)
        }
        container.addView(panelView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    private fun updateSuggestionsStrip() {
        val bar = suggestionRowLayout ?: return
        bar.removeAllViews()
        val theme = kbPrefs.themePreset

        val isArabicLayout = currentPage == KeyboardPage.ARABIC
        val swipeMode = swipeAlternatives.isNotEmpty() && currentWordBuffer.isEmpty()
        val suggestions = if (swipeMode) {
            swipeAlternatives
        } else if (!suggestionsAllowed || currentPage == KeyboardPage.SYMBOLS) {
            emptyList()
        } else {
            SanadDictionaryAndTextEngine.suggestWords(
                currentToken = currentWordBuffer.toString(),
                previousWord = previousWord,
                isArabicPage = isArabicLayout,
                isFrancoMode = currentPage == KeyboardPage.FRANCO,
                autoCorrectEnabled = kbPrefs.autoCorrectEnabled,
            )
        }

        val statusBadge = TextView(this).apply {
            text = if (isWaqfaConsentAccepted) "وقفة 🛡️" else "سَنَد"
            setTextColor(theme.subTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        bar.addView(statusBadge)

        suggestions.forEach { word ->
            bar.addView(
                TextView(this).apply {
                    text = word
                    gravity = Gravity.CENTER
                    setTextColor(theme.textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    background = ImeFeaturePanels.pillBg(theme.keyColor, 8, this@WaqfaImeService)
                    setPadding(dp(10), dp(4), dp(10), dp(4))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(2), 0, dp(2), 0)
                    }
                    setOnClickListener {
                        if (swipeMode) applySwipeAlternative(word) else applySuggestionWord(word)
                    }
                }
            )
        }
    }

    private fun applySuggestionWord(word: String) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        val ic = currentInputConnection ?: return
        if (currentWordBuffer.isNotEmpty()) {
            ic.deleteSurroundingText(currentWordBuffer.length, 0)
        }
        val committed = "$word "
        ic.commitText(committed, 1)
        previousWord = word
        currentWordBuffer.setLength(0)
        appendToWaqfaBufferAndScan(committed)
        updateSuggestionsStrip()
    }

    override fun onKeyCharacter(charText: String) {
        clearSwipeAlternatives()
        if (charText == " ") {
            commitWord(" ")
            return
        }
        // Punctuation right after a word completes it first (autocorrect), exactly like space.
        if (suggestionsAllowed &&
            currentWordBuffer.isNotEmpty() &&
            ImeInputLogic.isWordBoundaryPunctuation(charText)
        ) {
            commitWord(charText)
            return
        }
        commitTextAndScan(charText)
        if (isMandatoryLocked) return
        trackTypedCharacter(charText)
        if (isShifted && (currentPage == KeyboardPage.ENGLISH || currentPage == KeyboardPage.FRANCO)) {
            setShifted(false)
        }
        updateSuggestionsStrip()
    }

    /** Letters extend the current word; anything else (digit, symbol) ends it. */
    private fun trackTypedCharacter(charText: String) {
        if (!suggestionsAllowed) return
        val francoDigits = currentPage == KeyboardPage.FRANCO
        when {
            ImeInputLogic.isWordCharacters(charText, francoDigits) -> currentWordBuffer.append(charText)
            (charText == "'" || charText == "’") && currentWordBuffer.isNotEmpty() -> currentWordBuffer.append(charText)
            else -> currentWordBuffer.setLength(0)
        }
    }

    /**
     * Ends the current word with [trailer] (a space or punctuation): Franco words become Arabic
     * (Franco page only), other words are autocorrected. Never touches fields where
     * suggestions are off (passwords, e-mail, URLs, names, numbers).
     */
    private fun commitWord(trailer: String) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        val ic = currentInputConnection ?: return
        val word = currentWordBuffer.toString()
        val isArabicPage = currentPage == KeyboardPage.ARABIC
        val francoPage = currentPage == KeyboardPage.FRANCO && kbPrefs.francoModeEnabled

        if (suggestionsAllowed && word.length >= 2) {
            val transformed = when {
                francoPage && SanadDictionaryAndTextEngine.looksLikeFrancoToken(word) ->
                    SanadDictionaryAndTextEngine.transliterateFrancoWord(word)
                kbPrefs.autoCorrectEnabled ->
                    SanadDictionaryAndTextEngine.autocorrectCompletedWord(
                        rawWord = word,
                        isArabicPage = isArabicPage,
                        isFrancoMode = false,
                    )
                else -> word
            }
            if (transformed != word) {
                ic.deleteSurroundingText(word.length, 0)
                ic.commitText(transformed + trailer, 1)
                previousWord = transformed
                currentWordBuffer.setLength(0)
                appendToWaqfaBufferAndScan(transformed + trailer)
                updateSuggestionsStrip()
                return
            }
        }
        if (word.isNotBlank()) previousWord = word
        currentWordBuffer.setLength(0)
        commitTextAndScan(trailer)
        updateSuggestionsStrip()
    }

    override fun onSwipeWordGesture(points: List<SwipePoint>, keyBoxes: List<KeyHitBox>) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        val candidates = SanadDictionaryAndTextEngine.decodeSwipePath(
            path = points,
            keyBoxes = keyBoxes,
            isArabicPage = currentPage == KeyboardPage.ARABIC,
            isFrancoMode = currentPage == KeyboardPage.FRANCO,
        )
        val topWord = candidates.firstOrNull() ?: return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val prefixSpace = if (before.isNotEmpty() && !before.endsWith(" ") && !before.endsWith("\n")) " " else ""
        val insertion = "$prefixSpace$topWord "
        ic.commitText(insertion, 1)
        previousWord = topWord
        currentWordBuffer.setLength(0)
        appendToWaqfaBufferAndScan(insertion)
        lastSwipeWord = topWord
        swipeAlternatives = candidates.drop(1)
        updateSuggestionsStrip()
    }

    /** Replaces the word the last swipe typed with one of its alternatives. */
    private fun applySwipeAlternative(word: String) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        val ic = currentInputConnection ?: return
        val typed = "$lastSwipeWord "
        val before = ic.getTextBeforeCursor(typed.length, 0)?.toString().orEmpty()
        if (lastSwipeWord.isEmpty() || before != typed) {
            clearSwipeAlternatives()
            updateSuggestionsStrip()
            return
        }
        ic.deleteSurroundingText(typed.length, 0)
        ic.commitText("$word ", 1)
        previousWord = word
        appendToWaqfaBufferAndScan("$word ")
        // Keep the others on offer, with the word just replaced now one of them.
        swipeAlternatives = (swipeAlternatives - word) + lastSwipeWord
        lastSwipeWord = word
        updateSuggestionsStrip()
    }

    private fun clearSwipeAlternatives() {
        lastSwipeWord = ""
        swipeAlternatives = emptyList()
    }

    override fun onCursorMoveSteps(stepsDelta: Int) {
        clearSwipeAlternatives()
        val ic = currentInputConnection ?: return
        val keyCode = if (stepsDelta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(kotlin.math.abs(stepsDelta).coerceAtMost(8)) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    override fun onBackspace() {
        if (isMandatoryLocked) return
        clearSwipeAlternatives()
        val ic = currentInputConnection ?: return
        if (TextUtils.isEmpty(ic.getSelectedText(0))) {
            val hasTextBefore = !ic.getTextBeforeCursor(1, 0).isNullOrEmpty()
            if (hasTextBefore) {
                // Code points, so emoji (surrogate pairs) are removed whole, not half.
                ic.deleteSurroundingTextInCodePoints(1, 0)
            } else {
                // Nothing before the cursor: let the app handle DEL itself (chips, empty-field back).
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
                ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            }
        } else {
            ic.commitText("", 1)
        }
        if (slidingBuffer.isNotEmpty()) slidingBuffer.deleteCharAt(slidingBuffer.length - 1)
        if (currentWordBuffer.isNotEmpty()) currentWordBuffer.deleteCharAt(currentWordBuffer.length - 1)
        updateSuggestionsStrip()
    }

    override fun onBackspaceRepeat() {
        onBackspace()
    }

    override fun onEnterOrSearch() {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        if (isWaqfaConsentAccepted && !isPasswordInput && checkAndTriggerIfSensitive()) return
        val ic = currentInputConnection ?: return
        val imeOptions = currentInputEditorInfo?.imeOptions ?: 0
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        // Multi-line editors set NO_ENTER_ACTION: Enter must insert a new line there.
        val enterIsAction = (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0 &&
            (
                action == EditorInfo.IME_ACTION_SEARCH ||
                    action == EditorInfo.IME_ACTION_GO ||
                    action == EditorInfo.IME_ACTION_SEND ||
                    action == EditorInfo.IME_ACTION_DONE ||
                    action == EditorInfo.IME_ACTION_NEXT ||
                    action == EditorInfo.IME_ACTION_PREVIOUS
                )
        if (enterIsAction) {
            ic.performEditorAction(action)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
        slidingBuffer.setLength(0)
        currentWordBuffer.setLength(0)
        updateSuggestionsStrip()
    }

    override fun onToggleLanguagePage() {
        val next = ImeInputLogic.nextLetterPage(activeLetterPage, kbPrefs.francoModeEnabled)
        activeLetterPage = next
        // A field that forces English (e-mail, password) must not change the user's own choice.
        val forced = fieldForcedPage
        if (forced == null || forced == KeyboardPage.SYMBOLS) userLetterPage = next
        currentPage = next
        isShifted = shouldAutoShift()
        currentWordBuffer.setLength(0)
        syncWordStateFromEditor()
        refreshActiveSurface()
    }

    override fun onToggleSymbolsPage() {
        // Leaving symbols returns to the letters page you came from, not always Arabic.
        currentPage = if (currentPage == KeyboardPage.SYMBOLS) activeLetterPage else KeyboardPage.SYMBOLS
        isShifted = shouldAutoShift()
        syncWordStateFromEditor()
        refreshActiveSurface()
    }

    override fun onToggleShift() {
        setShifted(!isShifted)
    }

    private fun recognizeHandwriting() {
        val pad = handwritingCanvasView ?: return
        val bmp = pad.exportInkBitmap()
        if (bmp == null) {
            handwritingStatus = "ارسم حروفاً أولاً على اللوحة البيضاء."
            refreshActiveSurface()
            return
        }
        isHandwritingBusy = true
        handwritingStatus = "جارٍ القراءة عبر الذكاء الاصطناعي..."
        refreshActiveSurface()
        serviceScope.launch {
            val res = aiRepo.recognizeHandwritingBitmap(
                bitmap = bmp,
                preferArabic = currentPage == KeyboardPage.ARABIC || currentPage == KeyboardPage.FRANCO,
                enforceWaqfaFilter = isWaqfaConsentAccepted && !isPasswordInput,
            )
            isHandwritingBusy = false
            when (res) {
                is KeyboardAiResult.Success -> {
                    pad.clearCanvas()
                    handwritingStatus = "تم التعرف: «${res.text}»"
                    commitExternalText("${res.text} ")
                }
                is KeyboardAiResult.BlockedByWaqfa -> {
                    pad.clearCanvas()
                    triggerWaqfaLock()
                }
                is KeyboardAiResult.Error -> {
                    handwritingStatus = res.message
                }
            }
            refreshActiveSurface()
        }
    }

    private fun runAiWritingTool(mode: AiWritingMode) {
        val source = readEditableContextText()
        isAiBusy = true
        aiStatusMessage = null
        refreshActiveSurface()
        serviceScope.launch {
            val res = aiRepo.rewriteText(source, mode, enforceWaqfaFilter = isWaqfaConsentAccepted && !isPasswordInput)
            isAiBusy = false
            when (res) {
                is KeyboardAiResult.Success -> { aiPreviewText = res.text; aiStatusMessage = null }
                is KeyboardAiResult.BlockedByWaqfa -> triggerWaqfaLock()
                is KeyboardAiResult.Error -> { aiPreviewText = null; aiStatusMessage = res.message }
            }
            refreshActiveSurface()
        }
    }

    private fun runInstantTranslation(targetLanguage: String) {
        val source = readEditableContextText()
        isTranslateBusy = true
        translateStatusMessage = null
        refreshActiveSurface()
        serviceScope.launch {
            val res = aiRepo.translateText(source, targetLanguage, enforceWaqfaFilter = isWaqfaConsentAccepted && !isPasswordInput)
            isTranslateBusy = false
            when (res) {
                is KeyboardAiResult.Success -> { translatePreviewText = res.text; translateStatusMessage = null }
                is KeyboardAiResult.BlockedByWaqfa -> triggerWaqfaLock()
                is KeyboardAiResult.Error -> { translatePreviewText = null; translateStatusMessage = res.message }
            }
            refreshActiveSurface()
        }
    }

    private fun toggleInlineVoiceListening() {
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            launchKeyboardTools(KeyboardToolsActivity.SECTION_MIC)
            return
        }
        if (isVoiceListening) {
            runCatching { speechRecognizer?.stopListening() }
            isVoiceListening = false
            refreshActiveSurface()
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            voiceStatusMsg = "خدمة التعرف الصوتي غير متاحة على هذا الجهاز."
            refreshActiveSurface()
            return
        }
        val sr = speechRecognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { speechRecognizer = it }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isVoiceListening = true; voiceStatusMsg = null; refreshActiveSurface() }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isVoiceListening = false; refreshActiveSurface() }
            override fun onError(error: Int) {
                isVoiceListening = false
                voiceStatusMsg = "تعذر التقاط الصوت (رمز $error). تأكد من الصوت أو اتصال الشبكة."
                refreshActiveSurface()
            }
            override fun onResults(results: Bundle?) {
                isVoiceListening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (spoken.isBlank()) {
                    voiceStatusMsg = "لم يُلتقط كلام واضح."
                    refreshActiveSurface()
                    return
                }
                voiceLiveTranscript = spoken
                if (isWaqfaConsentAccepted && !isPasswordInput && WaqfaSearchDetector.containsSensitiveSearchIntent(spoken)) {
                    triggerWaqfaLock()
                    return
                }
                if (!isRamblerAiMode) {
                    voicePolishedOutput = spoken
                    refreshActiveSurface()
                } else {
                    isRamblerProcessing = true
                    refreshActiveSurface()
                    serviceScope.launch {
                        val res = aiRepo.formatRamblerTranscript(spoken, enforceWaqfaFilter = isWaqfaConsentAccepted && !isPasswordInput)
                        isRamblerProcessing = false
                        when (res) {
                            is KeyboardAiResult.Success -> voicePolishedOutput = res.text
                            is KeyboardAiResult.BlockedByWaqfa -> triggerWaqfaLock()
                            is KeyboardAiResult.Error -> {
                                voicePolishedOutput = spoken
                                voiceStatusMsg = res.message
                            }
                        }
                        refreshActiveSurface()
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!part.isNullOrBlank()) {
                    voiceLiveTranscript = part
                    refreshActiveSurface()
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (currentPage == KeyboardPage.ENGLISH) "en-US" else "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { sr.startListening(intent) }
    }

    private fun readEditableContextText(): String {
        // Never read password fields: this text is sent to the cloud AI / translation tools.
        if (isPasswordInput) return ""
        val ic = currentInputConnection ?: return ""
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotBlank()) return selected
        return ic.getTextBeforeCursor(280, 0)?.toString().orEmpty()
    }

    private fun applyAiOrTranslatedText(text: String, replaceSelectionOrBefore: Boolean) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        val ic = currentInputConnection ?: return
        if (replaceSelectionOrBefore) {
            val selected = ic.getSelectedText(0)?.toString().orEmpty()
            if (selected.isNotBlank()) {
                ic.commitText(text, 1)
            } else {
                val beforeLen = ic.getTextBeforeCursor(280, 0)?.length ?: 0
                if (beforeLen > 0) ic.deleteSurroundingText(beforeLen, 0)
                ic.commitText(text, 1)
            }
        } else {
            ic.commitText(" $text", 1)
        }
        aiPreviewText = null
        translatePreviewText = null
        appendToWaqfaBufferAndScan(text)
        switchPanel(ImePanelMode.KEYS)
    }

    private fun commitTextAndScan(text: String) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        val ic = currentInputConnection ?: return
        ic.commitText(text, 1)
        appendToWaqfaBufferAndScan(text)
    }

    private fun commitExternalText(text: String) {
        if (isMandatoryLocked) {
            launchHelpNowActivity()
            return
        }
        if (isWaqfaConsentAccepted && !isPasswordInput && WaqfaSearchDetector.containsSensitiveSearchIntent(text)) {
            triggerWaqfaLock()
            return
        }
        currentInputConnection?.commitText(text, 1)
        appendToWaqfaBufferAndScan(text)
    }

    private fun appendToWaqfaBufferAndScan(text: String) {
        if (isWaqfaConsentAccepted && !isPasswordInput) {
            slidingBuffer.append(text)
            if (slidingBuffer.length > MAX_BUFFER_LEN) {
                slidingBuffer.delete(0, slidingBuffer.length - MAX_BUFFER_LEN)
            }
            checkAndTriggerIfSensitive()
        }
    }

    private fun checkAndTriggerIfSensitive(): Boolean {
        if (!isWaqfaConsentAccepted || isPasswordInput) return false
        val fieldPreview = runCatching {
            currentInputConnection?.getTextBeforeCursor(72, 0)?.toString().orEmpty()
        }.getOrDefault("")
        val candidate = if (fieldPreview.length >= slidingBuffer.length) fieldPreview else slidingBuffer.toString()
        if (!WaqfaSearchDetector.containsSensitiveSearchIntent(candidate)) return false
        triggerWaqfaLock()
        return true
    }

    private fun triggerWaqfaLock() {
        runCatching {
            currentInputConnection?.apply {
                finishComposingText()
                deleteSurroundingText(150, 60)
            }
        }
        slidingBuffer.setLength(0)
        currentWordBuffer.setLength(0)
        isMandatoryLocked = true
        updateLockOverlayVisibility()
        serviceScope.launch { prefsRepository.activateMandatoryWaqfa() }
        NotificationHelper.notifyWaqfaPauseRequired(this)
        launchHelpNowActivity()
    }

    private fun reloadPrefsAndRefresh() {
        kbPrefs = keyboardStore.loadPreferences()
        reloadCustomBgIfNeeded()
        refreshActiveSurface()
    }

    private fun reloadCustomBgIfNeeded() {
        val path = kbPrefs.customPhotoPath
        if (kbPrefs.themePreset == KeyboardThemePreset.CUSTOM_PHOTO && !path.isNullOrBlank()) {
            if (cachedCustomBgPath != path || cachedCustomBgBitmap == null) {
                cachedCustomBgPath = path
                cachedCustomBgBitmap = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
        } else {
            cachedCustomBgPath = null
            cachedCustomBgBitmap = null
        }
    }

    private fun updateLockOverlayVisibility() {
        outerShell?.visibility = if (isMandatoryLocked) View.GONE else View.VISIBLE
        lockedOverlay?.visibility = if (isMandatoryLocked) View.VISIBLE else View.GONE
    }

    private fun buildLockedOverlay(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0C3A36"))
            setPadding(dp(20), dp(18), dp(20), dp(18))

            val heading = TextView(this@WaqfaImeService).apply {
                text = "وقفة تهدئة لحمايتك"
                setTextColor(Color.parseColor("#F5EBDD"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
            }
            val desc = TextView(this@WaqfaImeService).apply {
                text = "تم إيقاف الكتابة مؤقتاً. خُذ نَفَساً وأكمل خطوات «محتاج مساعدة» داخل سَنَد قبل المتابعة."
                setTextColor(Color.parseColor("#BDE8C9"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(16))
            }
            val openBtn = Button(this@WaqfaImeService).apply {
                text = "افتح شاشة محتاج مساعدة الآن"
                setTextColor(Color.parseColor("#0C3A36"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    setColor(Color.parseColor("#8FD3A9"))
                    cornerRadius = dp(14).toFloat()
                }
                setPadding(dp(20), dp(12), dp(20), dp(12))
                setOnClickListener { launchHelpNowActivity() }
            }
            addView(heading); addView(desc); addView(openBtn)
        }
    }

    private fun launchHelpNowActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_HELP_NOW, true)
        }
        runCatching { startActivity(intent) }
    }

    private fun launchKeyboardTools(section: String) {
        val intent = Intent(this, KeyboardToolsActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(KeyboardToolsActivity.EXTRA_SECTION, section)
        }
        runCatching { startActivity(intent) }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val MAX_BUFFER_LEN = 96
    }
}
