package com.example.ime

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.LocalPrefsRepository
import com.example.security.configureAppCheck
import com.example.ui.theme.SanadTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Companion Compose Activity launched either from ProtectionScreen or directly from WaqfaImeService
 * for:
 * 1. Camera / Photo OCR text scanning (Firebase.ai vision + zero-permission PickVisualMedia)
 * 2. Custom Keyboard Wallpaper Photo Picker (PickVisualMedia, copied to internal app files)
 * 3. Runtime Microphone Permission & Rambler AI Voice test
 * 4. Keyboard Themes, Number Row, Height Scale, Swipe, Franco, and Layout Mode customization
 */
class KeyboardToolsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        val initialSection = intent?.getStringExtra(EXTRA_SECTION) ?: SECTION_CUSTOMIZE

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                SanadTheme {
                    KeyboardToolsScreen(
                        initialSection = initialSection,
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_SECTION = "extra_keyboard_section"
        const val SECTION_CUSTOMIZE = "customize"
        const val SECTION_OCR = "ocr"
        const val SECTION_MIC = "mic"
        const val SECTION_THEME_PHOTO = "theme_photo"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun KeyboardToolsScreen(
    initialSection: String,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val store = remember(context) { KeyboardSettingsStore(context) }
    val aiRepo = remember { KeyboardAiRepository() }
    val prefsRepo = remember(context) { LocalPrefsRepository(context) }

    var prefs by remember { mutableStateOf(store.loadPreferences()) }
    var heightSlider by remember { mutableFloatStateOf(prefs.heightScale) }

    var ocrExtractedText by remember { mutableStateOf("") }
    var isOcrBusy by remember { mutableStateOf(false) }

    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    var isSpeechListening by remember { mutableStateOf(false) }
    var voiceResultText by remember { mutableStateOf("") }
    var isRamblerBusy by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun copyToSystemAndKeyboardClipboard(text: String, notice: String) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("Sanad Keyboard", clean))
        store.addClipboardClip(clean)
        scope.launch { snackbarHostState.showSnackbar(notice) }
    }

    suspend fun runOcrOnBitmap(bitmap: Bitmap) {
        isOcrBusy = true
        val config = prefsRepo.configFlow.first()
        when (val res = aiRepo.extractTextFromPhoto(bitmap, enforceWaqfaFilter = config.waqfaConsentAccepted)) {
            is KeyboardAiResult.Success -> {
                ocrExtractedText = res.text
                copyToSystemAndKeyboardClipboard(res.text, "تم استخراج النص وحفظه في الحافظة — الصقه في أي مكان!")
            }
            is KeyboardAiResult.BlockedByWaqfa -> {
                ocrExtractedText = ""
                snackbarHostState.showSnackbar(res.reason)
            }
            is KeyboardAiResult.Error -> {
                snackbarHostState.showSnackbar(res.message)
            }
        }
        isOcrBusy = false
    }

    val ocrPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = decodeBitmapFromUri(context, uri)
                if (bmp != null) {
                    runOcrOnBitmap(bmp)
                } else {
                    snackbarHostState.showSnackbar("تعذر قراءة الصورة المختارة.")
                }
            }
        }
    }

    val themePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val savedPath = copyThemePhotoToInternalStorage(context, uri)
            if (savedPath != null) {
                store.setCustomPhotoPath(savedPath)
                prefs = store.loadPreferences()
                scope.launch { snackbarHostState.showSnackbar("تم تعيين صورة الخلفية للكيبورد بنجاح!") }
            } else {
                scope.launch { snackbarHostState.showSnackbar("تعذر حفظ صورة الخلفية.") }
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            scope.launch {
                val bmp = decodeBitmapFromUri(context, uri)
                if (bmp != null) {
                    runOcrOnBitmap(bmp)
                } else {
                    snackbarHostState.showSnackbar("تعذر قراءة الصورة الملتقطة.")
                }
            }
        }
    }

    fun launchCameraCapture() {
        val dir = File(context.cacheDir, "camera_ocr").apply { mkdirs() }
        val file = File(dir, "ocr_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        if (granted) {
            launchCameraCapture()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("تم رفض إذن الكاميرا. يمكنك استخدام اختيار صورة من المعرض بدون أذونات.")
            }
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        scope.launch {
            snackbarHostState.showSnackbar(
                if (granted) "تم منح إذن الميكروفون — الإملاء وRambler جاهزان الآن!" else "تم رفض إذن الميكروفون."
            )
        }
    }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }

    DisposableEffect(speechRecognizer) {
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    fun startVoiceRamblerTest() {
        val sr = speechRecognizer
        if (sr == null) {
            scope.launch { snackbarHostState.showSnackbar("التعرف الصوتي للنظام غير متاح على هذا الجهاز.") }
            return
        }
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isSpeechListening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isSpeechListening = false }
            override fun onError(error: Int) {
                isSpeechListening = false
                scope.launch { snackbarHostState.showSnackbar("تعذر التقاط الصوت (رمز $error). تأكد من وضوح الصوت.") }
            }
            override fun onResults(results: Bundle?) {
                isSpeechListening = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (spoken.isNotBlank()) {
                    voiceResultText = spoken
                    scope.launch {
                        isRamblerBusy = true
                        val config = prefsRepo.configFlow.first()
                        when (val res = aiRepo.formatRamblerTranscript(spoken, config.waqfaConsentAccepted)) {
                            is KeyboardAiResult.Success -> {
                                voiceResultText = res.text
                                copyToSystemAndKeyboardClipboard(res.text, "تم تنسيق كلامك عبر Rambler وحفظه بالحافظة!")
                            }
                            is KeyboardAiResult.BlockedByWaqfa -> {
                                voiceResultText = ""
                                snackbarHostState.showSnackbar(res.reason)
                            }
                            is KeyboardAiResult.Error -> {
                                copyToSystemAndKeyboardClipboard(spoken, "حُفظ النص المنطوق (${res.message})")
                            }
                        }
                        isRamblerBusy = false
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!partial.isNullOrBlank()) voiceResultText = partial
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching {
            sr.startListening(intent)
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("تعذر بدء الاستماع الصوتي.") }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("كيبورد سَنَد الذكي — الأدوات والتخصيص") },
                navigationIcon = {
                    IconButton(onClick = onClose, modifier = Modifier.testTag("keyboard_tools_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
            )
        },
    ) { innerPadding ->
        val imm = remember(context) { context.getSystemService(InputMethodManager::class.java) }
        val lifecycleOwner = LocalLifecycleOwner.current
        val windowInfo = LocalWindowInfo.current
        var imeTick by remember { mutableIntStateOf(0) }
        var testDraft by rememberSaveable { mutableStateOf("") }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) imeTick += 1
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(windowInfo.isWindowFocused) {
            if (windowInfo.isWindowFocused) imeTick += 1
        }

        val isImeEnabled = remember(imeTick, context) {
            imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
        }
        val isImeDefault = remember(imeTick, context) {
            val current = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            }.getOrNull()
            current?.startsWith(context.packageName) == true
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 0. Quick Keyboard Switch & Live Test Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Keyboard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("تشغيل وتجربة كيبورد سَنَد", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = when {
                            isImeDefault -> "كيبورد سَنَد يعمل الآن كلوحة مفاتيح نشطة ✓."
                            isImeEnabled -> "مفعّل في القائمة فقط — اضغط الزر بالأسفل لاختيار «كيبورد سَنَد» بدلاً من Gboard."
                            else -> "الخطوة 1: فعّله في الإعدادات، ثم الخطوة 2: اختره من القائمة."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            val enabledNow = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
                            imeTick += 1
                            if (!enabledNow) {
                                context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } else {
                                imm?.showInputMethodPicker()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tools_switch_keyboard_button"),
                    ) {
                        Text(
                            when {
                                isImeDefault -> "تبديل الكيبورد (كيبورد سَنَد نشط ✓)"
                                isImeEnabled -> "اختَر «كيبورد سَنَد» ليعمل الآن ⇄"
                                else -> "تفعيل كيبورد سَنَد في الإعدادات"
                            }
                        )
                    }
                    OutlinedTextField(
                        value = testDraft,
                        onValueChange = { testDraft = it },
                        label = { Text("مربع تجربة الكيبورد") },
                        placeholder = { Text("اضغط هنا لفتح الكيبورد وتجربته فوراً...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tools_keyboard_test_input"),
                    )
                }
            }

            // 1. OCR Camera / Photo Scanner Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("مسح النص من الورق والصور (OCR)", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = if (initialSection == KeyboardToolsActivity.SECTION_OCR) {
                            "التقط صورة لورقة بالكاميرا أو اختر صورة من المعرض لاستخراج النص العربي والإنجليزي وإرساله لحافظة الكيبورد مباشرة."
                        } else {
                            "صوّر أي ورقة أو صفحة أو اختر صورة من جهازك ليقرأها الذكاء الاصطناعي ويحولها لنص جاهز للنسخ."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (cameraGranted) {
                                    launchCameraCapture()
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            enabled = !isOcrBusy,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ocr_camera_button"),
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تصوير ورقة")
                        }
                        OutlinedButton(
                            onClick = {
                                ocrPhotoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !isOcrBusy,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("ocr_gallery_button"),
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("اختيار صورة")
                        }
                    }
                    if (isOcrBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Text("جارٍ قراءة النص من الصورة عبر Gemini Vision...")
                        }
                    }
                    if (ocrExtractedText.isNotBlank()) {
                        Text(
                            text = ocrExtractedText,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(
                            onClick = { copyToSystemAndKeyboardClipboard(ocrExtractedText, "تم النسخ للحافظة!") },
                            modifier = Modifier.testTag("copy_ocr_result_button"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("نسخ النص المستخرج")
                        }
                    }
                }
            }

            // 2. Voice & Rambler Permission / Test Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("الإملاء الصوتي وRambler الذكي", style = MaterialTheme.typography.titleLarge)
                    }
                    Text(
                        text = if (micGranted) {
                            "إذن الميكروفون ممنوح ✓ — يمكنك الإملاء مباشرة داخل الكيبورد أو تجربة Rambler هنا لتنسيق كلامك تلقائياً."
                        } else {
                            "اضغط لمنح إذن الميكروفون لتفعيل الكتابة بالصوت وRambler بالذكاء الاصطناعي داخل الكيبورد."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!micGranted) {
                        Button(
                            onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_mic_permission_button"),
                        ) {
                            Text("منح إذن الميكروفون")
                        }
                    } else {
                        Button(
                            onClick = {
                                if (isSpeechListening) {
                                    speechRecognizer?.stopListening()
                                    isSpeechListening = false
                                } else {
                                    startVoiceRamblerTest()
                                }
                            },
                            enabled = !isRamblerBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_rambler_button"),
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isSpeechListening) "إيقاف الاستماع" else "تجربة Rambler (إملاء وتنسيق ذكي)")
                        }
                    }
                    if (isRamblerBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp))
                            Text("جارٍ تنسيق النص بـ Rambler AI...")
                        }
                    }
                    if (voiceResultText.isNotBlank()) {
                        Text(voiceResultText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // 3. Themes, Custom Photo & Layout Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("الثيمات، الشكل، والميزات الذكية", style = MaterialTheme.typography.titleLarge)
                    }

                    Text("ثيم الكيبورد:", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(
                            KeyboardThemePreset.MIDNIGHT_SAPPHIRE,
                            KeyboardThemePreset.SANAD_PEARL,
                            KeyboardThemePreset.OCEAN_BREEZE,
                            KeyboardThemePreset.MIDNIGHT_SLATE,
                            KeyboardThemePreset.WARM_AMBER,
                        ).forEach { preset ->
                            FilterChip(
                                selected = prefs.themePreset == preset,
                                onClick = {
                                    store.setThemePreset(preset)
                                    prefs = store.loadPreferences()
                                },
                                label = { Text(preset.titleAr, maxLines = 1) },
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            themePhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_keyboard_wallpaper_button"),
                    ) {
                        Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("اختيار صورة من جهازك كخلفية للكيبورد")
                    }

                    prefs.customPhotoPath?.let { path ->
                        val preview = remember(path) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
                        if (preview != null) {
                            Image(
                                bitmap = preview.asImageBitmap(),
                                contentDescription = "معاينة خلفية الكيبورد",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(100.dp),
                            )
                        }
                    }

                    Text("وضع الاستخدام:", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        KeyboardLayoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = prefs.layoutMode == mode,
                                onClick = {
                                    store.setLayoutMode(mode)
                                    prefs = store.loadPreferences()
                                },
                                label = { Text(mode.titleAr) },
                            )
                        }
                    }

                    Text("ارتفاع الكيبورد: ${(heightSlider * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = heightSlider,
                        onValueChange = {
                            heightSlider = it
                            store.setHeightScale(it)
                            prefs = store.loadPreferences()
                        },
                        valueRange = 0.85f..1.25f,
                    )

                    SettingSwitchRow("الكتابة بالسحب (Glide Typing)", prefs.glideTypingEnabled) {
                        store.setGlideTypingEnabled(it); prefs = store.loadPreferences()
                    }
                    SettingSwitchRow("التصحيح التلقائي والاقتراحات", prefs.autoCorrectEnabled) {
                        store.setAutoCorrectEnabled(it); prefs = store.loadPreferences()
                    }
                    SettingSwitchRow("تحويل الفرانكو إلى عربي تلقائياً", prefs.francoModeEnabled) {
                        store.setFrancoModeEnabled(it); prefs = store.loadPreferences()
                    }
                    SettingSwitchRow("إظهار صف الأرقام بالأعلى", prefs.showNumberRow) {
                        store.setShowNumberRow(it); prefs = store.loadPreferences()
                    }

                    OutlinedButton(
                        onClick = {
                            val imm = context.getSystemService(InputMethodManager::class.java)
                            val enabled = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
                            if (!enabled) {
                                context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } else {
                                imm?.showInputMethodPicker()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تفعيل / اختيار كيبورد سَنَد الآن")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun decodeBitmapFromUri(context: android.content.Context, uri: Uri): Bitmap? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            android.provider.MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    }.getOrNull()
}

private fun copyThemePhotoToInternalStorage(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        val dir = File(context.filesDir, "keyboard_themes").apply { mkdirs() }
        val out = File(dir, "custom_bg.jpg")
        val bmp = decodeBitmapFromUri(context, uri) ?: return null
        val maxEdge = maxOf(bmp.width, bmp.height)
        val scaled = if (maxEdge > 1280) {
            val r = 1280f / maxEdge.toFloat()
            Bitmap.createScaledBitmap(bmp, (bmp.width * r).toInt(), (bmp.height * r).toInt(), true)
        } else {
            bmp
        }
        FileOutputStream(out).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, fos)
        }
        out.absolutePath
    }.getOrNull()
}
