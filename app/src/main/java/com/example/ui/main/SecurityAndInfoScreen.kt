package com.example.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.SanadPath
import com.example.security.PasswordManager
import com.example.ui.theme.CoralDanger

@Composable
fun SecurityAndInfoScreen(
    sanadPath: SanadPath,
    isPairedAsProtectedDevice: Boolean,
    isSignedIn: Boolean,
    userEmail: String,
    isPasswordSet: Boolean,
    isEmergencyPasswordSet: Boolean,
    isBlockingActive: Boolean,
    passwordMetadata: PasswordManager.PasswordHashMetadata?,
    emergencyPasswordMetadata: PasswordManager.PasswordHashMetadata?,
    onOpenManagePassword: () -> Unit,
    onOpenManageEmergencyPassword: () -> Unit,
    onVerifyEmergencyPassword: (CharArray) -> Boolean,
    onChangePath: () -> Unit,
    onRequestSignIn: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isChildPath = false

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Unified Sanad Path Card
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
                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "المسار الموحّد النشط",
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
                Text(
                    text = "يجمع هذا الوضع بين التعافي والحماية الشخصية على جهازك، وإدارة الأجهزة الأخرى عن بُعد كـ «مدير» من تبويب «المتابعة والمدير».",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onChangePath,
                    modifier = Modifier.testTag("change_sanad_path_button"),
                ) {
                    Text("إعادة عرض جولة التعريف والأذونات")
                }
            }
        }

        // Manager Emergency Password Card (Offline PBKDF2 + Salt set by Manager on device)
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
                    Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("كلمة مرور الطوارئ (يضعها المدير)", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    text = if (isEmergencyPasswordSet) {
                        "معيّنة بيد المدير وتعمل بدون إنترنت (PBKDF2 + Salt • ${emergencyPasswordMetadata?.iterations ?: PasswordManager.ITERATIONS} تكرار). لا تظهر أبداً للمستخدم المحمي."
                    } else {
                        "غير معيّنة بعد. يضعها المدير أو ولي الأمر بنفسه على هذا الجهاز لتسمح له بالفتح أو فك الربط حتى بدون إنترنت."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onOpenManageEmergencyPassword,
                    modifier = Modifier.testTag("manage_emergency_password_button"),
                ) {
                    Text(if (isEmergencyPasswordSet) "تغيير كلمة مرور الطوارئ" else "تعيين كلمة مرور الطوارئ (للمدير)")
                }
            }
        }

        // Device Owner lockdown: block uninstall, pin the VPN, lock the settings that bypass it.
        StrongProtectionCard(
            isEmergencyPasswordSet = isEmergencyPasswordSet,
            isPairedAsProtectedDevice = isPairedAsProtectedDevice,
            onVerifyEmergencyPassword = onVerifyEmergencyPassword,
            onOpenManageEmergencyPassword = onOpenManageEmergencyPassword,
            modifier = Modifier.widthIn(max = 600.dp),
        )

        // Solo mode only: cooling-off wait before stopping blocking / releasing the lockdown.
        if (!isPairedAsProtectedDevice) {
            StopDelaySettingsCard(
                isBlockingActive = isBlockingActive,
                modifier = Modifier.widthIn(max = 600.dp),
            )
        }

        // Local PBKDF2 Password Security Card (Revoked when paired!)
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
                    Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("كلمة المرور المحلية (للاستخدام الفردي فقط)", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    text = when {
                        isPairedAsProtectedDevice ->
                            "تم إلغاء صلاحية كلمة المرور المحلية تلقائياً بعد الربط؛ لا يستطيع صاحب الجهاز إيقاف الحماية بها ويقتصر الإيقاف على المدير أو كلمة مرور الطوارئ."
                        isPasswordSet ->
                            "كلمة المرور المحلية مفعّلة ومحمية ببصمة PBKDF2 + Salt (128-bit، ${passwordMetadata?.iterations ?: PasswordManager.ITERATIONS} تكرار)."
                        else ->
                            "لم يتم تعيين كلمة مرور محلية بعد. تُحفظ كبصمة مشفرة فقط ولا تُخزّن كنص عادي."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onOpenManagePassword,
                    enabled = !isPairedAsProtectedDevice,
                    modifier = Modifier.testTag("manage_password_button"),
                ) {
                    Text(
                        when {
                            isPairedAsProtectedDevice -> "مُلغاة بعد الربط"
                            isPasswordSet -> "تغيير كلمة المرور"
                            else -> "تعيين كلمة المرور"
                        }
                    )
                }
            }
        }

        // Honest Blocking Limitations Card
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
                    Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                    Text("حدود الحماية التقنية (بكل صراحة)", style = MaterialTheme.typography.titleLarge)
                }
                Text(
                    text = "• يعتمد سَنَد على DNS العائلي (1.1.1.3 / 1.0.0.3) عبر VpnService، لذلك قد يتأثر إذا ضُبط Private DNS في إعدادات أندرويد لمزود مختلف.\n" +
                        "• المتصفحات التي تفرض DNS-over-HTTPS (DoH) داخلياً قد تتجاوز استعلامات DNS الخاصة بالنظام.\n" +
                        "• الحماية تشمل هذا الجهاز فقط وليس أجهزة أخرى.\n" +
                        "• منع إيقاف الـ VPN من إعدادات أندرويد أو منع حذف التطبيق يتطلب وضع Device Owner، ويمكن تفعيله من بطاقة «القيود القوية» أعلاه. وحتى معه لا يمكن منع إعادة الضبط من وضع الريكفري أو استخدام adb إن كان تصحيح USB مفعّلاً.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Privacy & Transparency Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("التزام الخصوصية والشفافية", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = if (isChildPath) {
                        "• لا يجمع التطبيق سجل التصفح أو أسماء المواقع أو الرسائل أو الموقع الجغرافي.\n" +
                            "• متابعة ولي الأمر واضحة وشفافة ومخصّصة لحماية الطفل.\n" +
                            "• التطبيق أداة مساندة ولا يغني عن الحوار الأسري أو الرعاية المختصة عند الحاجة."
                    } else {
                        "• لا يجمع سَنَد سجل التصفح أو أسماء المواقع أو الرسائل أو الموقع الجغرافي.\n" +
                            "• التطبيق ظاهر على الجهاز مع إشعار هادئ لا يكشف طبيعة المشكلة.\n" +
                            "• سَنَد أداة دعم سلوكي وتقني وليست أداة تشخيص أو علاج طبي أو نفسي."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        // Account Card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier.padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("الحساب السحابي لهذا الجهاز", style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = if (isSignedIn) userEmail.ifBlank { "حساب Google" } else "الوضع المحلي فقط (غير مسجل)",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                if (isSignedIn && isPairedAsProtectedDevice) {
                    // Signing out silently cuts the remote-control channel, so while this device
                    // is paired the only way out is the emergency-password unpair flow.
                    Text(
                        text = "الخروج مقفل أثناء الربط",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("sign_out_locked_label"),
                    )
                } else if (isSignedIn) {
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button"),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralDanger),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("خروج")
                    }
                } else {
                    OutlinedButton(
                        onClick = onRequestSignIn,
                        modifier = Modifier.testTag("go_to_sign_in_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تسجيل الدخول")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(76.dp))
    }
}
