package com.example.ui.help

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.LocalAppConfig
import com.example.data.SanadPath
import com.example.ui.theme.SanadCream
import com.example.ui.theme.SanadForest
import com.example.ui.theme.SanadForestDeep
import com.example.ui.theme.SanadMint
import com.example.ui.theme.SanadSage
import com.example.vpn.NotificationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val MANDATORY_BREATHING_TARGET_SECONDS = 28

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpNowScreen(
    localConfig: LocalAppConfig,
    mandatoryWaqfaMode: Boolean = false,
    onSaveSelfHelpNote: (String) -> Unit,
    onSaveCompanionPhone: (String, String) -> Unit,
    onMarkUrgeResisted: () -> Unit,
    onCompleteMandatoryWaqfa: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isChildPath = localConfig.sanadPath == SanadPath.PARENTAL_CHILD
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    BackHandler {
        if (mandatoryWaqfaMode) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    if (isChildPath) {
                        "أكمل لعبة التنفس (28 ثانية) والخطوات الثلاث أولاً للخروج بأمان."
                    } else {
                        "أكمل تمرين التنفس (28 ثانية) والخطوات الثلاث أولاً للخروج بأمان."
                    }
                )
            }
        } else {
            onClose()
        }
    }

    // Automatically activate LockTask if Device Owner permits silent pinning
    LaunchedEffect(mandatoryWaqfaMode) {
        if (mandatoryWaqfaMode) {
            val activity = context.findActivity()
            val dpm = context.getSystemService(DevicePolicyManager::class.java)
            if (activity != null && dpm != null && dpm.isLockTaskPermitted(context.packageName)) {
                runCatching { activity.startLockTask() }
            }
        }
    }

    // 15-minute offline timer state
    var remainingSeconds by rememberSaveable { mutableIntStateOf(HelpNowLogic.DEFAULT_URGE_TIMER_SECONDS) }
    var isTimerRunning by rememberSaveable { mutableStateOf(true) }
    var completedCurrentCycle by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(isTimerRunning) {
        while (isTimerRunning && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds -= 1
            if (remainingSeconds == 0 && !completedCurrentCycle) {
                completedCurrentCycle = true
                isTimerRunning = false
                onMarkUrgeResisted()
                snackbarHostState.showSnackbar("مضت الـ 15 دقيقة بسلام — عاش ثباتك!")
            }
        }
    }

    // 4-4-6 Breathing coach state (auto-starts in mandatory Waqfa mode)
    var isBreathingRunning by rememberSaveable(mandatoryWaqfaMode) { mutableStateOf(mandatoryWaqfaMode) }
    var breathingElapsed by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(isBreathingRunning) {
        while (isBreathingRunning) {
            delay(1000L)
            breathingElapsed += 1
        }
    }

    val breathingPhase = remember(breathingElapsed, isBreathingRunning) {
        if (isBreathingRunning) {
            HelpNowLogic.breathingPhaseForElapsedSeconds(breathingElapsed)
        } else {
            BreathingPhase.EXHALE
        }
    }
    val breathScale by animateFloatAsState(
        targetValue = if (isBreathingRunning) breathingPhase.targetScale else 0.72f,
        animationSpec = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
        label = "breath_orb_scale",
    )

    // Session checklist steps
    val stepTitles = remember(isChildPath) {
        if (isChildPath) {
            listOf(
                "اترك الهاتف أو الجهاز اللوحي جانباً الآن",
                "انهض واشرب كوب ماء بارد وحرّك جسمك قليلاً",
                "اجلس مع أسرتك أو مارس لعبة حركية ممتعة",
            )
        } else {
            listOf(
                "اترك الموبايل الآن — ضعه بعيداً عن يدك لدقائق",
                "غيّر مكانك فوراً — انهض واشرب كوب ماء بارد",
                "اقعد وسط ناس — اخرج لصالة البيت أو امشِ في الهواء",
            )
        }
    }
    val stepChecked = remember { mutableStateListOf(false, false, false) }

    val breathingDone = breathingElapsed >= MANDATORY_BREATHING_TARGET_SECONDS
    val stepsDone = stepChecked.all { it }
    val canCompleteWaqfa = breathingDone && stepsDone

    // Dialog editors
    var showEditLetterDialog by rememberSaveable { mutableStateOf(false) }
    var showEditContactDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = when {
                            isChildPath && mandatoryWaqfaMode -> "استراحة أمان مؤقتة"
                            isChildPath -> "استراحة هادئة"
                            mandatoryWaqfaMode -> "وقفة تهدئة إلزامية"
                            else -> "محتاج مساعدة الآن"
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    if (!mandatoryWaqfaMode) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("help_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع",
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Reassuring Hero + Offline Badge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.verticalGradient(listOf(SanadForest, SanadForestDeep)))
                    .padding(20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (mandatoryWaqfaMode) Icons.Filled.Lock else Icons.Filled.SelfImprovement,
                                contentDescription = null,
                                tint = SanadSage,
                            )
                            Text(
                                text = when {
                                    isChildPath && mandatoryWaqfaMode -> "استراحة ذكية لحمايتك"
                                    isChildPath -> "خذ استراحة لطيفة عن الشاشة!"
                                    mandatoryWaqfaMode -> "وقفة لحمايتك الآن"
                                    else -> "خذ نَفَساً — الموجة بتمر"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = SanadCream,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SanadSage.copy(alpha = 0.22f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.WifiOff,
                                    contentDescription = null,
                                    tint = SanadMint,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "بدون إنترنت",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SanadMint,
                                )
                            }
                        }
                    }
                    Text(
                        text = when {
                            isChildPath && mandatoryWaqfaMode ->
                                "تم إيقاف الكتابة لحمايتك من محتوى غير مناسب. أكمل لعبة التنفس والخطوات الثلاث بالأسفل للعودة."
                            isChildPath ->
                                "الابتعاد قليلاً عن الشاشة ينشط ذهنك ويريح عينيك. عدد الاستراحات المكتملة حتى الآن: ${localConfig.resistedUrgesCount}."
                            mandatoryWaqfaMode ->
                                "رصد كيبورد سَنَد محاولة بحث قد تضرك الآن؛ تم إيقاف الكتابة لحمايتك. أكمل التنفس والخطوات الثلاث بالأسفل لإلغاء القفل."
                            else ->
                                "الرغبة مهما بدت قوية فهي موجة مؤقتة وتهدأ خلال 15 دقيقة. أنت مش لوحدك، ورصيدك حتى الآن: ${localConfig.resistedUrgesCount} موجة متجاوزة."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SanadMint.copy(alpha = 0.94f),
                    )
                }
            }

            // Mandatory Waqfa Completion Card (only when triggered by Waqfa keyboard)
            if (mandatoryWaqfaMode) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "شروط إتمام الوقفة وفك قفل الكيبورد:",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = if (breathingDone) {
                                "✓ تم إتمام تمرين التنفس (28 ثانية)"
                            } else {
                                "○ أكمل تمرين التنفس الهادئ بالأسفل (${breathingElapsed}/$MANDATORY_BREATHING_TARGET_SECONDS ثانية)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = if (stepsDone) {
                                "✓ تم تنفيذ الخطوات العملية الثلاث"
                            } else {
                                "○ حدّد الخطوات العملية الثلاث بالأسفل بعد تنفيذها (${stepChecked.count { it }}/3)"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )

                        Button(
                            onClick = {
                                NotificationHelper.clearWaqfaNotification(context)
                                runCatching { context.findActivity()?.stopLockTask() }
                                onCompleteMandatoryWaqfa()
                            },
                            enabled = canCompleteWaqfa,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("complete_mandatory_waqfa_button"),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                text = if (canCompleteWaqfa) {
                                    "أتممت التهدئة — العودة بأمان"
                                } else {
                                    "أكمل التنفس والخطوات لفك القفل"
                                },
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                runCatching { context.findActivity()?.startLockTask() }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("pin_waqfa_screen_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("تثبيت هذه الشاشة لمنع الخروج (Screen Pinning)")
                        }
                    }
                }
            }

            // 1. 15-Minute Countdown Timer Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isChildPath) "مؤقت الاستراحة (15 دقيقة)" else "مؤقت الهدوء (15 دقيقة)",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }

                    Text(
                        text = HelpNowLogic.formatCountdownSeconds(remainingSeconds),
                        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("urge_timer_text"),
                    )

                    val progress = 1f - (remainingSeconds.toFloat() / HelpNowLogic.DEFAULT_URGE_TIMER_SECONDS.toFloat())
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                if (remainingSeconds == 0) {
                                    remainingSeconds = HelpNowLogic.DEFAULT_URGE_TIMER_SECONDS
                                    completedCurrentCycle = false
                                }
                                isTimerRunning = !isTimerRunning
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("urge_timer_toggle_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(
                                imageVector = if (isTimerRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = null,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isTimerRunning) "إيقاف مؤقت" else "استئناف")
                        }
                        OutlinedButton(
                            onClick = {
                                isTimerRunning = false
                                remainingSeconds = HelpNowLogic.DEFAULT_URGE_TIMER_SECONDS
                                completedCurrentCycle = false
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("urge_timer_reset_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = "إعادة ضبط")
                        }
                    }

                    if (!mandatoryWaqfaMode) {
                        OutlinedButton(
                            onClick = {
                                onMarkUrgeResisted()
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (isChildPath) {
                                            "أحسنت! تم تسجيل استراحة هادئة في رصيدك."
                                        } else {
                                            "رائع! تم تسجيل تجاوز هذه الموجة في رصيدك."
                                        }
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("mark_urge_resisted_button"),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Icon(Icons.Filled.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isChildPath) "أنهيت الاستراحة بنجاح" else "هدأت الموجة وتجاوزتها بنجاح")
                        }
                    }
                }
            }

            // 2. Breathing Exercise Card (4-4-6)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Air, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (isChildPath) "لعبة البالون الهادئ (4 - 4 - 6)" else "تمرين تنفس هادئ (4 - 4 - 6)",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(138.dp)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .scale(breathScale)
                                .clip(CircleShape)
                                .background(SanadSage.copy(alpha = 0.38f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (isBreathingRunning) breathingPhase.titleAr else "جاهز",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    Text(
                        text = if (isBreathingRunning) {
                            breathingPhase.instructionAr
                        } else {
                            "اضغط ابدأ واتبع حركة الدائرة لتهدئة نبضات القلب والتوتر."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )

                    Button(
                        onClick = {
                            if (!isBreathingRunning && !mandatoryWaqfaMode) breathingElapsed = 0
                            isBreathingRunning = !isBreathingRunning
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("breathing_toggle_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                    ) {
                        Text(if (isBreathingRunning) "إيقاف تمرين التنفس" else "ابدأ تمرين التنفس")
                    }
                }
            }

            // 3. Immediate Action Steps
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
                    Text("خطوات عملية الآن", style = MaterialTheme.typography.titleLarge)
                    stepTitles.forEachIndexed { index, title ->
                        val checked = stepChecked[index]
                        Surface(
                            onClick = { stepChecked[index] = !checked },
                            shape = RoundedCornerShape(14.dp),
                            color = if (checked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("help_step_$index"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (checked) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = null,
                                    tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            // 4. User's Self-Letter Card (Offline DataStore)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isChildPath) "ملاحظة تشجيعية منك أو من أسرتك" else "رسالتك لنفسك وقت الصفاء",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        IconButton(
                            onClick = { showEditLetterDialog = true },
                            modifier = Modifier.testTag("edit_self_letter_button"),
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "تعديل الرسالة")
                        }
                    }
                    Text(
                        text = localConfig.selfHelpNote.ifBlank {
                            if (isChildPath) {
                                "أضف رسالة لطيفة تذكّرك بهواياتك وأهدافك المفضلة بعيداً عن الشاشة."
                            } else {
                                "لم تكتب رسالتك بعد. اضغط القلم واكتب تذكيراً صادقاً لنفسك بالسبب الذي بدأت من أجله هذه الرحلة."
                            }
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // 5. Call Companion / Parent via Phone Network (ACTION_DIAL) — ALWAYS UNLOCKED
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
                    val savedName = localConfig.companionPhoneName.ifBlank {
                        localConfig.pairedManagerName?.takeIf { it.isNotBlank() }
                            ?: if (isChildPath) "ولي الأمر" else "صديق / صديقة الرحلة"
                    }
                    val savedPhone = localConfig.companionPhoneNumber

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isChildPath) "اتصال سريع بوالديك أو ولي الأمر" else "تواصل مباشر عبر شبكة الهاتف",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = if (savedPhone.isNotBlank()) {
                                    "$savedName — $savedPhone"
                                } else if (isChildPath) {
                                    "أضف رقم الأم أو الأب أو ولي الأمر للاتصال السريع في أي وقت."
                                } else {
                                    "أضف رقم صديق الرحلة أو ولي الأمر للاتصال السريع حتى بدون إنترنت."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { showEditContactDialog = true },
                            modifier = Modifier.testTag("edit_companion_contact_button"),
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "تعديل رقم الاتصال")
                        }
                    }

                    Button(
                        onClick = {
                            val dialIntent = HelpNowLogic.buildDialIntent(savedPhone)
                            if (dialIntent != null) {
                                val launched = runCatching { context.startActivity(dialIntent) }.isSuccess
                                if (!launched) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("تعذر فتح تطبيق الهاتف على هذا الجهاز.")
                                    }
                                }
                            } else {
                                showEditContactDialog = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("call_companion_button"),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Filled.Phone, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (savedPhone.isNotBlank()) "اتصال بـ $savedName" else "إضافة رقم الاتصال والاتصال",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
            }

            // 6. Calm Non-Clinical / Child-Appropriate Disclaimer
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocalHospital,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = if (isChildPath) {
                            "هذه الاستراحة مخصصة لمساعدتك على تنظيم وقت الشاشة بهدوء. يمكنك التحدث مع والديك في أي وقت."
                        } else {
                            "سَنَد أداة مساندة سلوكية وتقنية، وليس بديلاً عن الطبيب أو المختص النفسي. طلب الاستشارة المتخصصة خطوة قوة متى احتجت إليها."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showEditLetterDialog) {
        EditSelfLetterDialog(
            initialText = localConfig.selfHelpNote,
            onDismiss = { showEditLetterDialog = false },
            onSave = { note ->
                onSaveSelfHelpNote(note)
                showEditLetterDialog = false
            },
        )
    }

    if (showEditContactDialog) {
        EditCompanionContactDialog(
            initialName = localConfig.companionPhoneName,
            initialPhone = localConfig.companionPhoneNumber,
            onDismiss = { showEditContactDialog = false },
            onSave = { name, phone ->
                onSaveCompanionPhone(name, phone)
                showEditContactDialog = false
            },
        )
    }
}

@Composable
private fun EditSelfLetterDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رسالتك لنفسك") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(1000) },
                label = { Text("اكتب لماذا بدأت هذه الرحلة وماذا تذكّر به نفسك") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("self_letter_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(text) },
                modifier = Modifier.testTag("save_self_letter_button"),
            ) {
                Text("حفظ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}

@Composable
private fun EditCompanionContactDialog(
    initialName: String,
    initialPhone: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var phone by remember(initialPhone) { mutableStateOf(initialPhone) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رقم صديق / صديقة الرحلة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("الاسم (مثال: صديقي أحمد / والدي)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("companion_name_input"),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it.take(24) },
                    label = { Text("رقم الهاتف") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("companion_phone_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name, HelpNowLogic.sanitizeDialNumber(phone)) },
                enabled = HelpNowLogic.sanitizeDialNumber(phone).count { it in '0'..'9' } >= 3,
                modifier = Modifier.testTag("save_companion_contact_button"),
            ) {
                Text("حفظ الرقم")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}
