package com.example.ui.main

import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.VpnLock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.LocalAppConfig
import com.example.data.SanadPath
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.SanadCream
import com.example.ui.theme.SanadForest
import com.example.ui.theme.SanadForestDeep
import com.example.ui.theme.SanadMint
import com.example.ui.theme.SanadSage
import com.example.vpn.DnsPacketProcessor
import com.example.vpn.VpnServiceState

@Composable
fun ProtectionScreen(
    vpnState: VpnServiceState,
    localConfig: LocalAppConfig,
    isPasswordSet: Boolean,
    isEmergencyPasswordSet: Boolean,
    isVpnPermissionGranted: Boolean,
    onRequestStartBlocking: () -> Unit,
    onRequestStopBlocking: () -> Unit,
    onOpenPasswordSetup: () -> Unit,
    onOpenEmergencyPasswordSetup: () -> Unit,
    onSetWaqfaConsent: (Boolean) -> Unit,
    onRequestNotificationPermission: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isChildPath = localConfig.sanadPath == SanadPath.PARENTAL_CHILD
    var showWaqfaConsentDialog by rememberSaveable { mutableStateOf(false) }
    val statusColor by animateColorAsState(
        targetValue = if (vpnState.isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        label = "status_color",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Calm Sanad Hero Protection Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        colors = if (vpnState.isRunning) {
                            listOf(SanadForest, SanadForestDeep)
                        } else {
                            listOf(SanadForestDeep, Color(0xFF0A2926))
                        }
                    )
                )
                .padding(20.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (vpnState.isRunning) SanadSage.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.size(56.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_sanad_logo),
                                contentDescription = stringResource(R.string.app_name),
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isChildPath && vpnState.isRunning -> "تصفحك الآمن يعمل"
                                isChildPath -> "الحماية العائلية متوقفة"
                                vpnState.isRunning -> "حماية سَنَد نشطة"
                                else -> "حماية سَنَد متوقفة"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = SanadCream,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = when {
                                isChildPath && vpnState.isRunning ->
                                    "جهازك محمي أثناء الدراسة واللعب من المواقع الضارة دون قطع الإنترنت."
                                isChildPath ->
                                    "يمكن لولي الأمر تشغيل الحماية الآمنة لهذا الجهاز في أي وقت."
                                vpnState.isRunning ->
                                    "DNS العائلي يصفّي المحتوى الضار بهدوء دون قطع باقي الإنترنت."
                                else ->
                                    "مش لوحدك في رحلتك — اضغط تشغيل لتفعيل التصفية الآمنة."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = SanadMint.copy(alpha = 0.92f),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricPill(
                        label = "استعلامات مفلترة (DNS)",
                        value = localConfig.blockedQueriesCount.toString(),
                        modifier = Modifier.weight(1f),
                    )
                    MetricPill(
                        label = "إجمالي استعلامات الجلسة",
                        value = vpnState.totalQueriesForwarded.toString(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Password Reminder: Local Password (ONLY when unpaired) OR Manager Emergency Password (when paired)
        if (localConfig.isPairedAsProtectedDevice) {
            if (!isEmergencyPasswordSet) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "كلمة مرور الطوارئ (بيد المدير فقط)",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "لم يعيّنها المدير بعد. يضعها المدير بنفسه على هذا الجهاز سراً لتعمل بدون إنترنت.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenEmergencyPasswordSetup,
                            modifier = Modifier.testTag("set_emergency_password_button"),
                        ) {
                            Text("تعيين")
                        }
                    }
                }
            }
        } else if (!isPasswordSet) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isChildPath) "عيّن كلمة مرور ولي الأمر" else "قم بتعيين كلمة مرور الحماية",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = if (isChildPath) {
                                "يضعها ولي الأمر لحماية إعدادات الجهاز الآمن ومنع إيقافها بدون علمه."
                            } else {
                                "تحمي قرارك وقت اللحظات الصعبة وتمنع إيقاف التصفية بشكل متسرع."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenPasswordSetup,
                        modifier = Modifier.testTag("quick_setup_password_button"),
                    ) {
                        Text("تعيين")
                    }
                }
            }
        }

        // Child-Safe Healthy Guidance Card when on PARENTAL_CHILD path
        if (isChildPath) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "مساحة جهازي الآمن (للحماية الأسَرية)",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Text(
                        text = "• هذا الوضع مصمم بلغة بسيطة ومناسبة لعمر الطفل أو الطالب.\n" +
                            "• إذا ظهرت صفحة مزعجة أو احتجت استراحة من الشاشة، استخدم زر «استراحة هادئة» بالأعلى أو الأسفل للتنفس أو التحدث مع والديك.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        // Primary Start / Stop Controls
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
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (isChildPath) "التحكم في التصفح الآمن" else "حالة الحماية (${localConfig.sanadPath.titleAr})",
                    style = MaterialTheme.typography.titleLarge,
                )

                Button(
                    onClick = onRequestStartBlocking,
                    enabled = !vpnState.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("start_blocking_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isChildPath) "تشغيل التصفح الآمن" else "تشغيل الحماية", style = MaterialTheme.typography.titleMedium)
                }

                OutlinedButton(
                    onClick = onRequestStopBlocking,
                    enabled = vpnState.isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("stop_blocking_button"),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralDanger),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            localConfig.isPairedAsProtectedDevice && isEmergencyPasswordSet ->
                                "إيقاف (بكلمة مرور الطوارئ للمدير فقط)"
                            localConfig.isPairedAsProtectedDevice ->
                                "الإيقاف مقفل — بيد المدير فقط"
                            else ->
                                "إيقاف الحماية (بكلمة المرور المحلية)"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                if (localConfig.isPairedAsProtectedDevice) {
                    Text(
                        text = "تم إلغاء صلاحية كلمة المرور المحلية بعد الربط: إذا لم يصدر أمر من المدير، يستمر الحجب ولا يوقفه إلا المدير أو كلمة مرور الطوارئ للمدير (تعمل بدون إنترنت). كما أن منع إيقاف VPN من إعدادات أندرويد نفسها يتطلب وضع Device Owner.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (vpnState.lastError != null) {
                    Text(
                        text = vpnState.lastError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Remote Pairing Disclosure Banner
        if (localConfig.isPairedAsProtectedDevice) {
            val partnerFallback = if (localConfig.sanadPath == SanadPath.PARENTAL_CHILD) "ولي الأمر" else "صديق الرحلة"
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Column {
                        Text(
                            text = "المتابعة عن بُعد مفعّلة",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "هذا الجهاز مرتبط مع (${localConfig.pairedManagerName ?: partnerFallback}) لدعم التزامك ومتابعة حالة الحماية بشفافية.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        // Family DNS Details Card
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("التصفية عبر DNS العائلي (بدون قطع الإنترنت)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "يمرر سَنَد استعلامات DNS (UDP وTCP عبر IPv4 وIPv6) إلى خوادم Cloudflare العائلية فقط، وتستمر بقية تطبيقات الإنترنت بالعمل بشكل طبيعي. تُحسب الأعداد فقط دون حفظ أسماء المواقع.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DnsRow("IPv4 الأساسي", DnsPacketProcessor.FAMILY_DNS_IPV4_PRIMARY)
                DnsRow("IPv4 الاحتياطي", DnsPacketProcessor.FAMILY_DNS_IPV4_SECONDARY)
                DnsRow("IPv6 الأساسي", DnsPacketProcessor.FAMILY_DNS_IPV6_PRIMARY)
                DnsRow("IPv6 الاحتياطي", DnsPacketProcessor.FAMILY_DNS_IPV6_SECONDARY)
            }
        }

        // Always-on VPN Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = statusColor.copy(alpha = 0.08f)),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.VpnLock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Always-on VPN والعمل بعد إعادة التشغيل", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = if (isVpnPermissionGranted) {
                        "صلاحية VPN ممنوحة. لتفعيل التشغيل التلقائي دائماً، افتح إعدادات VPN في النظام واختر «سَنَد» ثم فعّل (VPN دائم التشغيل)."
                    } else {
                        "لم تُمنح صلاحية VPN بعد. عند الضغط على تشغيل الحماية سيطلب النظام موافقتك لمرة واحدة."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_VPN_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.testTag("open_vpn_settings_button"),
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("فتح إعدادات VPN في النظام")
                }
                if (onRequestNotificationPermission != null) {
                    OutlinedButton(
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier.testTag("grant_notifications_later_button"),
                    ) {
                        Icon(Icons.Filled.Notifications, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (localConfig.notificationsRefused) {
                                "تفعيل الإشعارات (مرفوضة سابقاً)"
                            } else {
                                "منح إذن الإشعارات اختيارياً"
                            }
                        )
                    }
                }
            }
        }

        // Waqfa Custom Keyboard Protection Card
        val imm = remember(context) { context.getSystemService(InputMethodManager::class.java) }
        val lifecycleOwner = LocalLifecycleOwner.current
        val windowInfo = LocalWindowInfo.current
        var imeRefreshTick by remember { mutableIntStateOf(0) }
        var keyboardTestDraft by rememberSaveable { mutableStateOf("") }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    imeRefreshTick += 1
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        LaunchedEffect(windowInfo.isWindowFocused) {
            if (windowInfo.isWindowFocused) {
                imeRefreshTick += 1
            }
        }

        val isWaqfaEnabled = remember(imeRefreshTick, context) {
            imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
        }
        val isWaqfaDefault = remember(imeRefreshTick, context) {
            val defaultIme = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            }.getOrNull()
            defaultIme?.startsWith(context.packageName) == true
        }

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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.Keyboard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("كيبورد سَنَد (وقفة) — اختياري بموافقتك", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = when {
                        !localConfig.waqfaConsentAccepted ->
                            "الحالة: متوقفة — تتطلب موافقتك الصريحة أولاً قبل تفعيل فحص البحث أو تعيين الكيبورد الافتراضي."
                        isWaqfaDefault ->
                            "الحالة: موافقتك مفعّلة والكيبورد معيّن افتراضياً ✓. عند كتابة بحث مخالف يقفل الكيبورد ويجبر فتح «محتاج مساعدة» حتى إتمام التهدئة."
                        isWaqfaEnabled ->
                            "الحالة: مفعّل في القائمة فقط، لكن لم يتم اختياره بعد! اضغط الزر (2) بالأسفل واختر «كيبورد سَنَد»."
                        else ->
                            "الحالة: تمت الموافقة ✓. اضغط الآن (1) لتفعيل كيبورد سَنَد في الإعدادات ثم (2) لاختياره كافتراضي."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "• يفحص كلمات البحث محلياً في الذاكرة المؤقتة فقط ولا يحفظ أو يرسل أي كلمة.\n" +
                        "• يتجاوز حقول كلمات المرور والبحث الطبي/التعافي تماماً.\n" +
                        "• تنبيه صادق: نظام أندرويد لا يسمح لأي تطبيق بمنع زر الإطفاء الفيزيائي، لكن قفل «وقفة» يبقى محفوظاً ويستمر بعد إعادة التشغيل.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (!localConfig.waqfaConsentAccepted) {
                    Button(
                        onClick = { showWaqfaConsentDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("request_waqfa_consent_button"),
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("مراجعة الشروط والموافقة على تفعيل «وقفة»")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enable_waqfa_keyboard_button"),
                    ) {
                        Text(
                            if (isWaqfaEnabled) {
                                "1. مفعّل في إدارة لوحات المفاتيح ✓ (إعادة الفتح)"
                            } else {
                                "1. تفعيل كيبورد سَنَد (وقفة) في الإعدادات"
                            }
                        )
                    }
                    Button(
                        onClick = {
                            val enabledNow = imm?.enabledInputMethodList?.any { it.packageName == context.packageName } == true
                            imeRefreshTick += 1
                            if (enabledNow) {
                                imm?.showInputMethodPicker()
                            } else {
                                val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pick_waqfa_keyboard_button"),
                    ) {
                        Text(
                            if (isWaqfaDefault) {
                                "2. كيبورد سَنَد نشط الآن ✓ (تبديل)"
                            } else {
                                "2. اختَر «كيبورد سَنَد» ليعمل الآن ⇄"
                            }
                        )
                    }
                    OutlinedTextField(
                        value = keyboardTestDraft,
                        onValueChange = { keyboardTestDraft = it },
                        label = { Text("جرّب الكيبورد هنا مباشرة") },
                        placeholder = { Text("اضغط هنا للكتابة وتجربة كيبورد سَنَد...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("waqfa_keyboard_test_input"),
                    )
                    if (!localConfig.isPairedAsProtectedDevice) {
                        TextButton(
                            onClick = { onSetWaqfaConsent(false) },
                            modifier = Modifier
                                .align(Alignment.End)
                                .testTag("revoke_waqfa_consent_button"),
                        ) {
                            Text("سحب الموافقة وإيقاف فحص «وقفة»")
                        }
                    } else {
                        Text(
                            text = "إيقاف ميزة «وقفة» بعد الربط يتطلب موافقة صديق/صديقة الرحلة.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val intent = Intent(context, com.example.ime.KeyboardToolsActivity::class.java).apply {
                            putExtra(
                                com.example.ime.KeyboardToolsActivity.EXTRA_SECTION,
                                com.example.ime.KeyboardToolsActivity.SECTION_CUSTOMIZE,
                            )
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_keyboard_tools_button"),
                ) {
                    Text("تخصيص الكيبورد الذكي (ثيمات، OCR، Rambler، فرانكو)")
                }
            }
        }

        // Transparent Consent Guarantee Card for Anti-Uninstall / Device Owner
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text("منع حذف التطبيق والقيود المتقدمة (بموافقة صريحة)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "لا يفرض سَنَد منع حذف التطبيق أو تقييد إعدادات VPN وPrivate DNS خفيةً أبداً. يتم ذلك اختيارياً في وضع Device Owner (المرحلة المتقدمة) فقط بعد شرح كامل للقيود وموافقة صريحة من صاحب الجهاز أو ولي الأمر وبإجراء واضح لإلغائها عبر المدير.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(76.dp))
    }

    if (showWaqfaConsentDialog) {
        AlertDialog(
            onDismissRequest = { showWaqfaConsentDialog = false },
            title = { Text("طلب موافقة تفعيل ميزة «وقفة»") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "قبل تفعيل كيبورد سَنَد وتعيينه ككيبورد افتراضي، نوضح لك بشفافية:",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "• الفحص محلي تماماً داخل ذاكرة الجهاز فقط لاكتشاف كلمات البحث الإباحية بالعربي والإنجليزي والفرانكو.\n" +
                            "• لا يتم حفظ أو تسجيل أو إرسال أي نص تكتبه.\n" +
                            "• تُستثنى تماماً خانات كلمات المرور والبحث الطبي أو طلب التعافي.\n" +
                            "• عند الاكتشاف، تُمسح الكلمة وتُفتح شاشة «محتاج مساعدة» الإلزامية حتى تُنهي دورتي تنفس والخطوات العملية.\n" +
                            "• تعيين الكيبورد الافتراضي يتم عبر اختيارك الشخصي في إعدادات أندرويد.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showWaqfaConsentDialog = false
                        onSetWaqfaConsent(true)
                    },
                    modifier = Modifier.testTag("confirm_waqfa_consent_button"),
                ) {
                    Text("أوافق وأطلب التفعيل")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showWaqfaConsentDialog = false },
                    modifier = Modifier.testTag("cancel_waqfa_consent_button"),
                ) {
                    Text("ليس الآن")
                }
            },
        )
    }
}

@Composable
private fun MetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color.White.copy(alpha = 0.14f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = SanadMint.copy(alpha = 0.85f),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = SanadCream,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun DnsRow(label: String, ip: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = ip,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
