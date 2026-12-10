package com.example.ui.onboarding

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.SanadPath
import com.example.vpn.VpnController

@Composable
fun OnboardingScreen(
    initialPath: SanadPath = SanadPath.RECOVERY_PERSONAL,
    onCompleteOnboarding: (StartupPermissionDecision) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var stage by rememberSaveable { mutableStateOf(OnboardingStage.INTRO_1) }
    val unifiedPath = remember(initialPath) { SanadPath.RECOVERY_PERSONAL }

    val initialNotifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    var notificationsGranted by remember { mutableStateOf(initialNotifGranted) }
    var notificationsRefused by rememberSaveable { mutableStateOf(false) }

    var vpnGranted by remember { mutableStateOf(VpnController.isVpnPermissionGranted(context)) }
    var vpnRefused by rememberSaveable { mutableStateOf(false) }

    var waqfaApproved by rememberSaveable { mutableStateOf(false) }
    var waqfaRefused by rememberSaveable { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted
        notificationsRefused = !granted
        stage = OnboardingStage.PERM_VPN
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val grantedNow = result.resultCode == Activity.RESULT_OK ||
            VpnController.isVpnPermissionGranted(context)
        vpnGranted = grantedNow
        vpnRefused = !grantedNow
        stage = OnboardingStage.PERM_WAQFA
    }

    val previousStage = stage.previous()
    if (previousStage != null) {
        BackHandler { stage = previousStage }
    }

    val ambientForest = MaterialTheme.colorScheme.primary
    val ambientMint = MaterialTheme.colorScheme.primaryContainer

    fun completeWithCurrentChoices() {
        onCompleteOnboarding(
            StartupPermissionDecision(
                path = unifiedPath,
                notificationsRefused = notificationsRefused,
                vpnRefused = vpnRefused,
                waqfaRefused = waqfaRefused,
                waqfaConsentAccepted = waqfaApproved && !waqfaRefused,
            )
        )
    }

    fun refuseRemainingAndComplete() {
        val notifRefusedFinal = when (stage) {
            OnboardingStage.PERM_NOTIFICATIONS -> true
            OnboardingStage.PERM_VPN, OnboardingStage.PERM_WAQFA -> notificationsRefused
            else -> true
        }
        val vpnRefusedFinal = when (stage) {
            OnboardingStage.PERM_NOTIFICATIONS, OnboardingStage.PERM_VPN -> true
            OnboardingStage.PERM_WAQFA -> vpnRefused
            else -> true
        }
        onCompleteOnboarding(
            StartupPermissionDecision(
                path = unifiedPath,
                notificationsRefused = notifRefusedFinal,
                vpnRefused = vpnRefusedFinal,
                waqfaRefused = true,
                waqfaConsentAccepted = false,
            )
        )
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            modifier = modifier,
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawCircle(
                            color = ambientForest.copy(alpha = 0.06f),
                            radius = size.width * 0.55f,
                            center = Offset(size.width * 0.12f, size.height * 0.06f),
                        )
                        drawCircle(
                            color = ambientMint.copy(alpha = 0.24f),
                            radius = size.width * 0.42f,
                            center = Offset(size.width * 0.92f, size.height * 0.88f),
                        )
                    }
                    .padding(innerPadding),
            ) {
                val isWideScreen = maxWidth >= 680.dp
                val scrollState = rememberScrollState()
                LaunchedEffect(stage) {
                    scrollState.scrollTo(0)
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = if (isWideScreen) 32.dp else 18.dp, vertical = 16.dp)
                        .navigationBarsPadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val isIntroStage = stage == OnboardingStage.INTRO_1 ||
                        stage == OnboardingStage.INTRO_2 ||
                        stage == OnboardingStage.INTRO_3

                    OnboardingStepProgressHeader(
                        stage = stage,
                        onSkipIntro = if (isIntroStage) {
                            { stage = OnboardingStage.PERM_NOTIFICATIONS }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                    )

                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            val forward = targetState.stepIndex >= initialState.stepIndex
                            val springSpec = spring<IntOffset>(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            )
                            val slideOffset: (Int) -> Int = { fullWidth ->
                                if (forward) -fullWidth / 3 else fullWidth / 3
                            }
                            (slideInHorizontally(animationSpec = springSpec, initialOffsetX = slideOffset) +
                                fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) +
                                scaleIn(initialScale = 0.96f)) togetherWith
                                (slideOutHorizontally(animationSpec = springSpec, targetOffsetX = { -slideOffset(it) }) +
                                    fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium)))
                        },
                        label = "onboarding_stage_transition",
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                    ) { activeStage ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            when (activeStage) {
                                OnboardingStage.INTRO_1 -> {
                                    OnboardingIntroCardStep(
                                        spec = SANAD_INTRO_CARDS[0],
                                        canGoBack = false,
                                        onBack = {},
                                        onNext = { stage = OnboardingStage.INTRO_2 },
                                    )
                                }

                                OnboardingStage.INTRO_2 -> {
                                    OnboardingIntroCardStep(
                                        spec = SANAD_INTRO_CARDS[1],
                                        canGoBack = true,
                                        onBack = { stage = OnboardingStage.INTRO_1 },
                                        onNext = { stage = OnboardingStage.INTRO_3 },
                                    )
                                }

                                OnboardingStage.INTRO_3 -> {
                                    OnboardingIntroCardStep(
                                        spec = SANAD_INTRO_CARDS[2],
                                        canGoBack = true,
                                        onBack = { stage = OnboardingStage.INTRO_2 },
                                        onNext = { stage = OnboardingStage.PERM_NOTIFICATIONS },
                                    )
                                }

                                OnboardingStage.PERM_NOTIFICATIONS -> {
                                    OnboardingSinglePermissionStep(
                                        permissionIndex = 1,
                                        totalPermissions = 3,
                                        icon = Icons.Filled.Notifications,
                                        title = "إذن الإشعارات",
                                        subtitle = "الخطوة ١ من ٣ • تنبيهات هادئة بدون إحراج",
                                        whyNeededText = "يحتاجه نظام أندرويد لإظهار إشعار التصفية الهادئة أثناء تشغيل الحماية، ولإيصالك بتنبيهات التهدئة أو طلبات المتابعة من صديق الرحلة.",
                                        privacyGuaranteeText = "تظهر الإشعارات بعبارات لطيفة وحيادية تماماً، ولا تحتوي على أي ألفاظ محرجة أو تفاصيل عن المواقع.",
                                        ifRefusedText = "يمكنك رفض الإشعارات الآن والاستمرار بشكل طبيعي في التطبيق وتفعيلها لاحقاً إن رغبت.",
                                        statusText = when {
                                            notificationsRefused -> "تم اختيار الرفض — يمكنك المتابعة بدونه"
                                            notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                                                "ممنوح بالفعل ✓"
                                            notificationsGranted -> "مسموح من النظام (ويمكنك كتمه أو رفضه)"
                                            else -> "اختياري — بانتظار قرارك"
                                        },
                                        granted = notificationsGranted && !notificationsRefused,
                                        refused = notificationsRefused,
                                        backLabel = "العودة للشرح",
                                        grantLabel = if (notificationsGranted && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                            "متابعة بإذن الإشعارات"
                                        } else {
                                            "منح إذن الإشعارات"
                                        },
                                        refuseLabel = "رفض الآن والانتقال للتالي",
                                        cardTag = "perm_step_notifications_card",
                                        grantTag = "perm_grant_notifications_button",
                                        refuseTag = "perm_refuse_notifications_button",
                                        onBack = { stage = OnboardingStage.INTRO_3 },
                                        onGrant = {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
                                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                            } else {
                                                notificationsGranted = true
                                                notificationsRefused = false
                                                stage = OnboardingStage.PERM_VPN
                                            }
                                        },
                                        onRefuse = {
                                            notificationsGranted = false
                                            notificationsRefused = true
                                            stage = OnboardingStage.PERM_VPN
                                        },
                                        onRefuseAllAndEnter = ::refuseRemainingAndComplete,
                                    )
                                }

                                OnboardingStage.PERM_VPN -> {
                                    OnboardingSinglePermissionStep(
                                        permissionIndex = 2,
                                        totalPermissions = 3,
                                        icon = Icons.Filled.VpnKey,
                                        title = "إذن نفق الحماية (VPN)",
                                        subtitle = "الخطوة ٢ من ٣ • تصفية DNS العائلي محلياً",
                                        whyNeededText = "يُنشئ نفقاً محلياً على جهازك لتوجيه استعلامات عناوين المواقع (DNS) فقط إلى خوادم التصفية العائلية 1.1.1.3 / 1.0.0.3 دون قطع الإنترنت أو إبطائه.",
                                        privacyGuaranteeText = "تتم الفلترة على جهازك مباشرة؛ لا يمر محتوى تصفحك عبر خوادم خارجية ولا يُحفظ سجل أي موقع تزوره.",
                                        ifRefusedText = "إذا رفضته الآن، سيعمل التطبيق كمساحة للتهدئة والإدارة عن بُعد دون تفعيل حجب المواقع عبر VPN.",
                                        statusText = when {
                                            vpnRefused -> "تم اختيار الرفض — سيعمل بدون حجب VPN"
                                            vpnGranted -> "ممنوح بالفعل ✓"
                                            else -> "اختياري — بانتظار قرارك"
                                        },
                                        granted = vpnGranted && !vpnRefused,
                                        refused = vpnRefused,
                                        backLabel = "إذن الإشعارات",
                                        grantLabel = if (vpnGranted) "متابعة بإذن VPN" else "منح إذن VPN",
                                        refuseLabel = "تخطي / رفض الحجب الآن",
                                        cardTag = "perm_step_vpn_card",
                                        grantTag = "perm_grant_vpn_button",
                                        refuseTag = "perm_refuse_vpn_button",
                                        onBack = { stage = OnboardingStage.PERM_NOTIFICATIONS },
                                        onGrant = {
                                            val prepareIntent = VpnController.prepareVpnIntent(context)
                                            if (prepareIntent != null) {
                                                vpnLauncher.launch(prepareIntent)
                                            } else {
                                                vpnGranted = true
                                                vpnRefused = false
                                                stage = OnboardingStage.PERM_WAQFA
                                            }
                                        },
                                        onRefuse = {
                                            vpnGranted = false
                                            vpnRefused = true
                                            stage = OnboardingStage.PERM_WAQFA
                                        },
                                        onRefuseAllAndEnter = ::refuseRemainingAndComplete,
                                    )
                                }

                                OnboardingStage.PERM_WAQFA -> {
                                    OnboardingSinglePermissionStep(
                                        permissionIndex = 3,
                                        totalPermissions = 3,
                                        icon = Icons.Filled.Keyboard,
                                        title = "ميزة «وقفة» (كيبورد سَنَد)",
                                        subtitle = "الخطوة ٣ من ٣ • مساندة ذكية عند البحث",
                                        whyNeededText = "عند تفعيل كيبورد سَنَد، يكتشف كلمات البحث غير المناسبة لحظة كتابتها ليفتح لك شاشة التهدئة «محتاج مساعدة» فوراً قبل الوصول للمحتوى.",
                                        privacyGuaranteeText = "يفحص الكلمات داخل ذاكرة الهاتف مؤقتاً فقط دون حفظ أو إرسال أي حرف، ويتجاهل تماماً كلمات المرور والبحث الطبي.",
                                        ifRefusedText = "لن يتغير كيبورد جهازك الحالي إطلاقاً، ويمكنك تفعيل ميزة «وقفة» لاحقاً من تبويب الحماية متى أردت.",
                                        statusText = when {
                                            waqfaRefused -> "تم الرفض — لن يتم تفعيل الفحص أو الكيبورد"
                                            waqfaApproved -> "موافق عليه ✓ (يمكنك تفعيل الكيبورد من إعدادات النظام)"
                                            else -> "اختياري — بانتظار قرارك"
                                        },
                                        granted = waqfaApproved && !waqfaRefused,
                                        refused = waqfaRefused,
                                        backLabel = "إذن VPN",
                                        grantLabel = if (waqfaApproved) "تمت الموافقة على «وقفة» ✓" else "موافقة على ميزة «وقفة»",
                                        refuseLabel = "رفض والدخول بدون وقفة",
                                        cardTag = "perm_step_waqfa_card",
                                        grantTag = "perm_grant_waqfa_button",
                                        refuseTag = "perm_refuse_waqfa_button",
                                        onBack = { stage = OnboardingStage.PERM_VPN },
                                        onGrant = {
                                            waqfaApproved = true
                                            waqfaRefused = false
                                        },
                                        onRefuse = {
                                            waqfaApproved = false
                                            waqfaRefused = true
                                            completeWithCurrentChoices()
                                        },
                                        onRefuseAllAndEnter = ::refuseRemainingAndComplete,
                                        approvedNextContent = if (waqfaApproved && !waqfaRefused) {
                                            {
                                                OutlinedButton(
                                                    onClick = {
                                                        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        }
                                                        runCatching { context.startActivity(intent) }
                                                    },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("open_ime_settings_onboarding_button"),
                                                    shape = RoundedCornerShape(16.dp),
                                                ) {
                                                    Text("فتح إعدادات لوحة المفاتيح الآن (اختياري)")
                                                }

                                                Button(
                                                    onClick = ::completeWithCurrentChoices,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 56.dp)
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("onboarding_continue_button"),
                                                    shape = RoundedCornerShape(18.dp),
                                                ) {
                                                    Text(
                                                        "حفظ اختياراتي والدخول إلى سَنَد",
                                                        style = MaterialTheme.typography.titleMedium,
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}
