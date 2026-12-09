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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SupervisorAccount
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.SanadPath
import com.example.ui.theme.SanadCream
import com.example.ui.theme.SanadForest
import com.example.ui.theme.SanadForestDeep
import com.example.ui.theme.SanadMint
import com.example.ui.theme.SanadSage
import com.example.vpn.VpnController

data class StartupPermissionDecision(
    val path: SanadPath,
    val notificationsRefused: Boolean,
    val vpnRefused: Boolean,
    val waqfaRefused: Boolean,
    val waqfaConsentAccepted: Boolean,
)

private data class OnboardingRoleSpec(
    val path: SanadPath,
    val badgeLabel: String,
    val shortTitle: String,
    val summary: String,
    val highlights: List<String>,
    val icon: ImageVector,
    val testTag: String,
)

private val SANAD_ROLE_SPECS = listOf(
    OnboardingRoleSpec(
        path = SanadPath.RECOVERY_PERSONAL,
        badgeLabel = "الاستخدام الشخصي",
        shortTitle = "تعافي شخصي",
        summary = "رحلة هادئة لبناء عادات أنقى، مع حجب ذكي ومساحة مساندة وقت الرغبة أو الضيق.",
        highlights = listOf(
            "حجب تلقائي عبر DNS العائلي دون قطع باقي الإنترنت",
            "زر «محتاج مساعدة» ولحظة «وقفة» للتهدئة الفورية",
            "إمكانية إضافة صديق أو صديقة رحلة للدعم عند رغبتك",
        ),
        icon = Icons.Filled.Eco,
        testTag = "path_option_recovery",
    ),
    OnboardingRoleSpec(
        path = SanadPath.PARENTAL_CHILD,
        badgeLabel = "الأسرة والأبناء",
        shortTitle = "رقابة أبوية",
        summary = "حماية واضحة ومناسبة لعمر الابن، بواجهة لطيفة ومتابعة معلنة من ولي الأمر دون خداع.",
        highlights = listOf(
            "واجهة مبسطة وآمنة ملائمة لعمر الطفل",
            "تصفية المواقع الضارة ومتابعة شفافة مع ولي الأمر",
            "استراحة هادئة بديلة عن أي محتوى غير لائق",
        ),
        icon = Icons.Filled.FamilyRestroom,
        testTag = "path_option_parental",
    ),
    OnboardingRoleSpec(
        path = SanadPath.MANAGER_PARTNER,
        badgeLabel = "المتابعة عن بُعد",
        shortTitle = "مدير",
        summary = "جهاز ولي الأمر أو صديق/صديقة الرحلة الموثوقة لمتابعة الأجهزة المرتبطة والموافقة على الطلبات.",
        highlights = listOf(
            "إصدار رمز ربط مؤقت مع موافقة صريحة من الجهاز المحمي",
            "إدارة حالة الحجب والموافقة أو الرفض على طلبات الفتح",
            "خصوصية كاملة: لا يصل لأي سجل تصفح أو رسائل أو موقع",
        ),
        icon = Icons.Filled.SupervisorAccount,
        testTag = "path_option_manager",
    ),
)

@Composable
fun OnboardingScreen(
    initialPath: SanadPath = SanadPath.RECOVERY_PERSONAL,
    onCompleteOnboarding: (StartupPermissionDecision) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var selectedPath by rememberSaveable(initialPath) { mutableStateOf(initialPath) }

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
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val grantedNow = result.resultCode == Activity.RESULT_OK || VpnController.isVpnPermissionGranted(context)
        vpnGranted = grantedNow
        vpnRefused = !grantedNow
    }

    if (step == 1) {
        BackHandler { step = 0 }
    }

    val ambientForest = MaterialTheme.colorScheme.primary
    val ambientMint = MaterialTheme.colorScheme.primaryContainer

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
                        // Subtle organic forest-and-cream background atmosphere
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
                LaunchedEffect(step) {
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
                    OnboardingStepProgressHeader(
                        step = step,
                        selectedPath = selectedPath,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                    )

                    AnimatedContent(
                        targetState = step,
                        transitionSpec = {
                            (fadeIn() togetherWith fadeOut())
                        },
                        label = "onboarding_step_transition",
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 640.dp),
                    ) { activeStep ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (activeStep == 0) {
                                OnboardingPathStep(
                                    selectedPath = selectedPath,
                                    isWideScreen = isWideScreen,
                                    onSelectPath = { selectedPath = it },
                                    onNextStep = { step = 1 },
                                )
                            } else {
                                OnboardingPermissionsStep(
                                    selectedPath = selectedPath,
                                    notificationsGranted = notificationsGranted,
                                    notificationsRefused = notificationsRefused,
                                    vpnGranted = vpnGranted,
                                    vpnRefused = vpnRefused,
                                    waqfaApproved = waqfaApproved,
                                    waqfaRefused = waqfaRefused,
                                    onBack = { step = 0 },
                                    onGrantNotifications = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else {
                                            notificationsGranted = true
                                            notificationsRefused = false
                                        }
                                    },
                                    onRefuseNotifications = {
                                        notificationsGranted = false
                                        notificationsRefused = true
                                    },
                                    onGrantVpn = {
                                        val prepareIntent = VpnController.prepareVpnIntent(context)
                                        if (prepareIntent != null) {
                                            vpnLauncher.launch(prepareIntent)
                                        } else {
                                            vpnGranted = true
                                            vpnRefused = false
                                        }
                                    },
                                    onRefuseVpn = {
                                        vpnGranted = false
                                        vpnRefused = true
                                    },
                                    onGrantWaqfa = {
                                        waqfaApproved = true
                                        waqfaRefused = false
                                    },
                                    onRefuseWaqfa = {
                                        waqfaApproved = false
                                        waqfaRefused = true
                                    },
                                    onOpenKeyboardSettings = {
                                        val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { context.startActivity(intent) }
                                    },
                                    onConfirmAndEnter = {
                                        onCompleteOnboarding(
                                            StartupPermissionDecision(
                                                path = selectedPath,
                                                notificationsRefused = notificationsRefused,
                                                vpnRefused = vpnRefused,
                                                waqfaRefused = waqfaRefused,
                                                waqfaConsentAccepted = waqfaApproved && !waqfaRefused,
                                            )
                                        )
                                    },
                                    onRefuseAllAndEnter = {
                                        onCompleteOnboarding(
                                            StartupPermissionDecision(
                                                path = selectedPath,
                                                notificationsRefused = true,
                                                vpnRefused = true,
                                                waqfaRefused = true,
                                                waqfaConsentAccepted = false,
                                            )
                                        )
                                    },
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun OnboardingStepProgressHeader(
    step: Int,
    selectedPath: SanadPath,
    modifier: Modifier = Modifier,
) {
    val targetProgress = if (step == 0) 0.5f else 1.0f
    val progress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "onboarding_progress",
    )
    val selectedSpec = SANAD_ROLE_SPECS.first { it.path == selectedPath }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            ) {
                Text(
                    text = if (step == 0) "الخطوة ١ من ٢ • اختيار المسار" else "الخطوة ٢ من ٢ • الأذونات والخصوصية",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            if (step == 1) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                ) {
                    Text(
                        text = "المسار: ${selectedSpec.shortTitle}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun OnboardingPathStep(
    selectedPath: SanadPath,
    isWideScreen: Boolean,
    onSelectPath: (SanadPath) -> Unit,
    onNextStep: () -> Unit,
) {
    // Deep Forest Green Hero Banner on Warm Cream Canvas
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp)),
        shape = RoundedCornerShape(28.dp),
        tonalElevation = 3.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(SanadForest, SanadForestDeep)
                    )
                )
                .drawBehind {
                    drawCircle(
                        color = SanadMint.copy(alpha = 0.14f),
                        radius = size.height * 0.72f,
                        center = Offset(size.width * 0.08f, size.height * 0.15f),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    drawCircle(
                        color = SanadCream.copy(alpha = 0.08f),
                        radius = size.height * 0.55f,
                        center = Offset(size.width * 0.92f, size.height * 0.90f),
                    )
                }
                .padding(horizontal = 24.dp, vertical = 24.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = SanadCream.copy(alpha = 0.14f),
                    border = BorderStroke(1.5.dp, SanadMint.copy(alpha = 0.45f)),
                    modifier = Modifier.size(88.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_sanad_logo),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(18.dp)),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.displaySmall,
                    color = SanadCream,
                    fontWeight = FontWeight.Bold,
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = SanadMint.copy(alpha = 0.18f),
                ) {
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.titleMedium,
                        color = SanadMint,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                Text(
                    text = "بداية هادئة وآمنة بخصوصية كاملة. حدد دور هذا الجهاز لنجهز لك الواجهة والأدوات المناسبة.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SanadCream.copy(alpha = 0.90f),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "كيف ستستخدم سَنَد على هذا الجهاز؟",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (isWideScreen) {
            // Spacious layout on wider tablets/foldables while preserving single-focus clarity
            SANAD_ROLE_SPECS.forEach { spec ->
                PathSelectionCard(
                    spec = spec,
                    selected = selectedPath == spec.path,
                    onClick = { onSelectPath(spec.path) },
                )
            }
        } else {
            SANAD_ROLE_SPECS.forEach { spec ->
                PathSelectionCard(
                    spec = spec,
                    selected = selectedPath == spec.path,
                    onClick = { onSelectPath(spec.path) },
                )
            }
        }
    }

    // Privacy & Honesty Pledge Card in Warm Cream Surface
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.PrivacyTip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "شفافية كاملة وخصوصية محفوظة",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "• يعتمد الحجب على DNS العائلي (1.1.1.3 / 1.0.0.3 + IPv6) دون قطع الإنترنت.\n" +
                        "• لا يجمع سجل التصفح أو أسماء المواقع أو الرسائل أو الموقع الجغرافي.\n" +
                        "• سَنَد أداة مساندة سلوكية وتقنية، وليس بديلاً عن الرعاية الطبية أو النفسية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val chosenSpec = SANAD_ROLE_SPECS.first { it.path == selectedPath }
    Button(
        onClick = onNextStep,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .minimumInteractiveComponentSize()
            .testTag("onboarding_next_to_permissions_button"),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        Text(
            text = "التالي: مراجعة الأذونات (${chosenSpec.shortTitle})",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun PathSelectionCard(
    spec: OnboardingRoleSpec,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val elevation by animateDpAsState(
        targetValue = if (selected) 4.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "card_elevation_${spec.path.wireValue}",
    )

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .testTag(spec.testTag),
        shape = RoundedCornerShape(24.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            },
        ),
        tonalElevation = elevation,
        shadowElevation = if (selected) 2.dp else 0.dp,
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                    },
                    modifier = Modifier.size(52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    ) {
                        Text(
                            text = spec.badgeLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                        )
                    }

                    Text(
                        text = spec.shortTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Icon(
                    imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = if (selected) "مختار" else "غير مختار",
                    tint = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    },
                    modifier = Modifier.size(26.dp),
                )
            }

            Text(
                text = spec.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AnimatedVisibility(
                visible = selected,
                enter = expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    )
                    spec.highlights.forEach { bullet ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VerifiedUser,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp),
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingPermissionsStep(
    selectedPath: SanadPath,
    notificationsGranted: Boolean,
    notificationsRefused: Boolean,
    vpnGranted: Boolean,
    vpnRefused: Boolean,
    waqfaApproved: Boolean,
    waqfaRefused: Boolean,
    onBack: () -> Unit,
    onGrantNotifications: () -> Unit,
    onRefuseNotifications: () -> Unit,
    onGrantVpn: () -> Unit,
    onRefuseVpn: () -> Unit,
    onGrantWaqfa: () -> Unit,
    onRefuseWaqfa: () -> Unit,
    onOpenKeyboardSettings: () -> Unit,
    onConfirmAndEnter: () -> Unit,
    onRefuseAllAndEnter: () -> Unit,
) {
    val selectedSpec = SANAD_ROLE_SPECS.first { it.path == selectedPath }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        TextButton(
            onClick = onBack,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("onboarding_back_to_path_button"),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("تغيير المسار")
        }
        Text(
            text = "حرية كاملة في القبول أو الرفض",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = SanadForest,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "أذونات سَنَد لمسار «${selectedSpec.shortTitle}»",
                style = MaterialTheme.typography.headlineSmall,
                color = SanadCream,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "يعرض لك سَنَد كل الأذونات الآن بشفافية. لك كامل الحق في قبول كل إذن أو رفضه والبدء بدونه — ولن يطلب أي إذن إضافي قسراً.",
                style = MaterialTheme.typography.bodyMedium,
                color = SanadMint,
            )
        }
    }

    // 1. Notifications Permission Card
    PermissionChoiceCard(
        icon = Icons.Filled.Notifications,
        title = "1. إذن الإشعارات",
        description = "يُستخدم لإشعار الحماية الهادئ، وطلبات صديق/صديقة الرحلة، وتنبيه التهدئة. يمكنك رفضه ومتابعة التطبيق.",
        statusText = when {
            notificationsRefused -> "تم الرفض بناءً على رغبتك"
            notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> "ممنوح ✓"
            notificationsGranted -> "مسموح من النظام (ويمكنك كتمه أو رفضه)"
            else -> "اختياري — بانتظار قرارك"
        },
        granted = notificationsGranted && !notificationsRefused,
        refused = notificationsRefused,
        grantLabel = "منح إذن الإشعارات",
        refuseLabel = "رفض",
        grantTag = "perm_grant_notifications_button",
        refuseTag = "perm_refuse_notifications_button",
        onGrant = onGrantNotifications,
        onRefuse = onRefuseNotifications,
    )

    // 2. VPN Permission Card
    PermissionChoiceCard(
        icon = Icons.Filled.VpnKey,
        title = "2. إذن نفق الحماية (VPN)",
        description = "يوجه استعلامات DNS إلى خوادم التصفية العائلية (1.1.1.3 / 1.0.0.3) فقط دون قطع الإنترنت أو حفظ المواقع. لو رفضته يعمل سَنَد كأداة تعافٍ بدون حجب.",
        statusText = when {
            vpnRefused -> "تم الرفض — سيعمل بدون حجب VPN"
            vpnGranted -> "ممنوح ✓"
            else -> "اختياري — بانتظار قرارك"
        },
        granted = vpnGranted && !vpnRefused,
        refused = vpnRefused,
        grantLabel = "منح إذن VPN",
        refuseLabel = "رفض",
        grantTag = "perm_grant_vpn_button",
        refuseTag = "perm_refuse_vpn_button",
        onGrant = onGrantVpn,
        onRefuse = onRefuseVpn,
    )

    // 3. Waqfa Keyboard Opt-in Card
    PermissionChoiceCard(
        icon = Icons.Filled.Keyboard,
        title = "3. إذن ميزة «وقفة» (كيبورد الفحص المحلي)",
        description = "يفحص كلمات البحث الإباحية محلياً في الذاكرة فقط دون حفظ أو إرسال أي نص، ويتجاوز كلمات المرور والبحث الطبي. لو رفضته لا يتغير كيبورد جهازك.",
        statusText = when {
            waqfaRefused -> "تم الرفض — لن يتم تفعيل الفحص أو الكيبورد"
            waqfaApproved -> "موافق عليه ✓ (تعيينه افتراضياً يتم باختيارك من إعدادات النظام)"
            else -> "اختياري — بانتظار قرارك"
        },
        granted = waqfaApproved && !waqfaRefused,
        refused = waqfaRefused,
        grantLabel = "موافقة على وقفة",
        refuseLabel = "رفض",
        grantTag = "perm_grant_waqfa_button",
        refuseTag = "perm_refuse_waqfa_button",
        onGrant = onGrantWaqfa,
        onRefuse = onRefuseWaqfa,
        extraContent = if (waqfaApproved && !waqfaRefused) {
            {
                OutlinedButton(
                    onClick = onOpenKeyboardSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_ime_settings_onboarding_button"),
                ) {
                    Text("فتح إعدادات لوحة المفاتيح الآن (أو لاحقاً من الحماية)")
                }
            }
        } else {
            null
        },
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                text = "لا يطلب سَنَد في البداية أذونات الموقع أو جهات الاتصال أو إجراء المكالمات، وأي قيد متقدم (مثل منع حذف التطبيق) لا يعمل إلا بموافقة صريحة منفصلة لاحقاً.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }

    Button(
        onClick = onConfirmAndEnter,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .minimumInteractiveComponentSize()
            .testTag("onboarding_continue_button"),
        shape = RoundedCornerShape(18.dp),
    ) {
        Text("حفظ اختياراتي والدخول إلى سَنَد", style = MaterialTheme.typography.titleMedium)
    }

    OutlinedButton(
        onClick = onRefuseAllAndEnter,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .minimumInteractiveComponentSize()
            .testTag("onboarding_refuse_all_button"),
        shape = RoundedCornerShape(18.dp),
    ) {
        Text("رفض كل الأذونات الاختيارية والدخول الآن")
    }
}

@Composable
private fun PermissionChoiceCard(
    icon: ImageVector,
    title: String,
    description: String,
    statusText: String,
    granted: Boolean,
    refused: Boolean,
    grantLabel: String,
    refuseLabel: String,
    grantTag: String,
    refuseTag: String,
    onGrant: () -> Unit,
    onRefuse: () -> Unit,
    extraContent: (@Composable () -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (granted) 1.5.dp else 1.dp,
            color = when {
                granted -> MaterialTheme.colorScheme.primary
                refused -> MaterialTheme.colorScheme.outlineVariant
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = when {
                    granted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    refused -> MaterialTheme.colorScheme.surfaceVariant
                    else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                },
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onGrant,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(grantTag),
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(grantLabel)
                }
                OutlinedButton(
                    onClick = onRefuse,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(refuseTag),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(refuseLabel)
                }
            }
            extraContent?.invoke()
        }
    }
}
