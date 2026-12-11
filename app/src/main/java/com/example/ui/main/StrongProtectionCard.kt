package com.example.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.security.StopDelayGate
import com.example.policy.DevicePolicyController
import kotlinx.coroutines.delay

/**
 * "Strong protection" card: shows whether Sanad is a Device Owner, lets the person turn the
 * lockdown on (after an emergency password exists), and release it with that password.
 *
 * The status shown is read from the system every few seconds, not from a saved flag.
 */
@Composable
fun StrongProtectionCard(
    isEmergencyPasswordSet: Boolean,
    isPairedAsProtectedDevice: Boolean,
    onVerifyEmergencyPassword: (CharArray) -> Boolean,
    onOpenManageEmergencyPassword: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Solo mode (no manager): releasing waits out the cooling-off delay first.
    val releaseGate = remember(context, isPairedAsProtectedDevice) {
        if (isPairedAsProtectedDevice) null else StopDelayGate(context, "release")
    }
    var refreshTick by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var showReleaseDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(STATUS_REFRESH_MILLIS)
            refreshTick++
        }
    }

    val status = remember(refreshTick, isEmergencyPasswordSet) {
        DevicePolicyController.status(context)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("strong_protection_card"),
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
                Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("القيود القوية (Device Owner)", style = MaterialTheme.typography.titleLarge)
            }

            when {
                !status.isDeviceOwner -> NotOwnerContent(
                    command = DevicePolicyController.adbProvisioningCommand(context),
                )

                !status.lockdownRequested -> ReadyContent(
                    isEmergencyPasswordSet = isEmergencyPasswordSet,
                    onOpenManageEmergencyPassword = onOpenManageEmergencyPassword,
                    onEnable = {
                        message = DevicePolicyController.enableLockdown(context, isEmergencyPasswordSet)
                            .fold(
                                onSuccess = { "تم تطبيق القيود. راجع الحالة بالأسفل." },
                                onFailure = { it.message ?: "تعذّر تفعيل القيود." },
                            )
                        refreshTick++
                    },
                )

                else -> ActiveContent(
                    status = status,
                    onReapply = {
                        message = DevicePolicyController.enableLockdown(context, isEmergencyPasswordSet)
                            .fold(
                                onSuccess = { "تمت إعادة تطبيق القيود." },
                                onFailure = { it.message ?: "تعذّرت إعادة التطبيق." },
                            )
                        refreshTick++
                    },
                    onRelease = { showReleaseDialog = true },
                )
            }

            message?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("strong_protection_message"),
                )
            }
        }
    }

    if (showReleaseDialog) {
        ReleaseDialog(
            gate = releaseGate,
            onDismiss = { showReleaseDialog = false },
            onSubmit = { chars ->
                if (releaseGate != null && !releaseGate.state().canConfirm) {
                    chars.fill('\u0000')
                    return@ReleaseDialog ReleaseOutcome.Wrong
                }
                val lockedFor = DevicePolicyController.releaseLockoutRemainingMillis(context)
                when {
                    lockedFor > 0L -> {
                        chars.fill('\u0000')
                        ReleaseOutcome.Locked(lockedFor)
                    }

                    onVerifyEmergencyPassword(chars) -> {
                        DevicePolicyController.recordReleaseSuccess(context)
                        releaseGate?.cancel()
                        message = DevicePolicyController.releaseAll(context).fold(
                            onSuccess = { "تم فك القيود وإنهاء وضع Device Owner." },
                            onFailure = { it.message ?: "تعذّر الفك." },
                        )
                        showReleaseDialog = false
                        refreshTick++
                        ReleaseOutcome.Success
                    }

                    else -> {
                        DevicePolicyController.recordReleaseFailure(context)
                        ReleaseOutcome.Wrong
                    }
                }
            },
        )
    }
}

@Composable
private fun NotOwnerContent(command: String) {
    Text(
        text = "غير مفعّلة. من غيرها يقدر أي شخص يحذف التطبيق أو يفصل الـ VPN من إعدادات الموبايل.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = "خطوات التفعيل (مرة واحدة، من كمبيوتر):\n" +
            "١. احذف كل الحسابات (Google وغيرها) من الموبايل، وتأكد إن فيه مستخدم واحد فقط.\n" +
            "٢. فعّل «خيارات المطور» ثم «تصحيح USB» ووصّل الموبايل بالكمبيوتر.\n" +
            "٣. نفّذ الأمر التالي:",
        style = MaterialTheme.typography.bodyMedium,
    )
    SelectionContainer {
        Text(
            text = command,
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag("device_owner_adb_command"),
        )
    }
    Text(
        text = "٤. ارجع هنا وستتحدث الحالة تلقائياً. جرّب على موبايل تجريبي أولاً.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ReadyContent(
    isEmergencyPasswordSet: Boolean,
    onOpenManageEmergencyPassword: () -> Unit,
    onEnable: () -> Unit,
) {
    Text(
        text = "التطبيق جاهز (Device Owner)، لكن القيود لسه غير مفعّلة. عند التفعيل سيتم:",
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = DevicePolicyController.plannedPolicyLabels().joinToString(separator = "\n") { "• $it" },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = "فك القيود بعدها لا يتم إلا بكلمة مرور الطوارئ. مكالمات الطوارئ والاتصال لا تتأثر.",
        style = MaterialTheme.typography.bodyMedium,
    )
    if (!isEmergencyPasswordSet) {
        Text(
            text = "لازم تعيّن كلمة مرور الطوارئ أولاً (يحتفظ بها صاحبك)، لأنها طريقة الفك الوحيدة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        OutlinedButton(
            onClick = onOpenManageEmergencyPassword,
            modifier = Modifier.testTag("strong_protection_set_emergency_button"),
        ) {
            Text("تعيين كلمة مرور الطوارئ")
        }
    }
    Button(
        onClick = onEnable,
        enabled = isEmergencyPasswordSet,
        modifier = Modifier.testTag("strong_protection_enable_button"),
    ) {
        Text("تفعيل القيود القوية")
    }
}

@Composable
private fun ActiveContent(
    status: DevicePolicyController.LockdownStatus,
    onReapply: () -> Unit,
    onRelease: () -> Unit,
) {
    Text(
        text = if (status.fullyActive) {
            "✓ القيود مفعّلة بالكامل"
        } else {
            "⚠ بعض القيود غير مطبّقة (قد لا يدعمها إصدار أندرويد أو الشركة المصنّعة)"
        },
        style = MaterialTheme.typography.titleMedium,
        color = if (status.fullyActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("strong_protection_state"),
    )
    Text(
        text = status.lines.joinToString(separator = "\n") { line ->
            val mark = when {
                !line.supported -> "–"
                line.active -> "✓"
                else -> "✗"
            }
            buildString {
                append("$mark ${line.label}")
                line.note?.let { append(" ($it)") }
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (!status.fullyActive) {
        OutlinedButton(
            onClick = onReapply,
            modifier = Modifier.testTag("strong_protection_reapply_button"),
        ) {
            Text("إعادة تطبيق القيود")
        }
    }
    OutlinedButton(
        onClick = onRelease,
        modifier = Modifier.testTag("strong_protection_release_button"),
    ) {
        Text("فك القيود (كلمة مرور الطوارئ)")
    }
}

private sealed interface ReleaseOutcome {
    data object Success : ReleaseOutcome
    data object Wrong : ReleaseOutcome
    data class Locked(val remainingMillis: Long) : ReleaseOutcome
}

@Composable
private fun ReleaseDialog(
    gate: StopDelayGate?,
    onDismiss: () -> Unit,
    onSubmit: (CharArray) -> ReleaseOutcome,
) {
    var input by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    val (refreshTick, bumpRefresh) = rememberGateRefresh()
    val gateState by rememberGateState(gate, refreshTick)
    val gated = gate != null && !gateState.canConfirm

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("فك القيود القوية") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (gate != null) {
                    StopGatePanel(
                        gate = gate,
                        state = gateState,
                        actionLabel = "فك القيود",
                        onChanged = bumpRefresh,
                    )
                }
                if (!gated) Text("أدخل كلمة مرور الطوارئ لفك كل القيود وإنهاء وضع Device Owner.")
                if (!gated) OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        errorText = null
                    },
                    singleLine = true,
                    isError = errorText != null,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text("كلمة مرور الطوارئ") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("release_password_field"),
                )
                errorText?.let { text ->
                    Text(
                        text = text,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("release_error_text"),
                    )
                }
            }
        },
        confirmButton = {
            if (!gated) TextButton(
                onClick = {
                    errorText = when (val outcome = onSubmit(input.toCharArray())) {
                        ReleaseOutcome.Success -> null
                        ReleaseOutcome.Wrong -> "كلمة المرور غير صحيحة"
                        is ReleaseOutcome.Locked -> {
                            val minutes = ((outcome.remainingMillis + 59_999L) / 60_000L).coerceAtLeast(1L)
                            "محاولات كثيرة خاطئة. حاول بعد $minutes دقيقة."
                        }
                    }
                },
                enabled = input.isNotEmpty(),
                modifier = Modifier.testTag("release_confirm_button"),
            ) {
                Text("فك القيود")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("إلغاء")
            }
        },
    )
}

private const val STATUS_REFRESH_MILLIS = 3_000L
