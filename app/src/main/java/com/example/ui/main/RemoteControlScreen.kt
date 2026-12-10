package com.example.ui.main

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AppRole
import com.example.data.LocalAppConfig
import com.example.remote.CommandExecutionResult
import com.example.remote.ManagedDevice
import com.example.remote.PairingCode
import com.example.remote.PairingStatus
import com.example.remote.UiState
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralDanger
import com.example.ui.theme.EmeraldPrimary
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@Composable
fun RemoteControlScreen(
    localConfig: LocalAppConfig,
    managedDevicesState: UiState<List<ManagedDevice>>,
    activePairingCodeState: UiState<PairingCode?>,
    linkedDeviceState: UiState<ManagedDevice?>,
    pendingConsentCode: PairingCode?,
    isBusy: Boolean,
    isEmergencyPasswordSet: Boolean,
    onRoleSelected: (AppRole) -> Unit,
    onCreatePairingCode: (String) -> Unit,
    onRevokePairingCode: (String) -> Unit,
    onSendRemoteCommand: (ManagedDevice, Boolean) -> Unit,
    onRemoveManagedDevice: (String) -> Unit,
    onLookupPairingCode: (String) -> Unit,
    onApprovePairingConsent: (String) -> Unit,
    onDismissConsent: () -> Unit,
    onUnpairWithEmergencyPassword: (CharArray) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val isRoleLocked = localConfig.isPairedAsProtectedDevice

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.40f),
        ) {
            Text(
                text = "المسار الموحّد: استخدم هذا الجهاز للتعافي والحماية الشخصية، أو بدّل إلى وضع «المدير» لمتابعة وإدارة الأجهزة الأخرى عن بُعد.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(14.dp),
            )
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
        ) {
            SegmentedButton(
                selected = localConfig.appRole == AppRole.PROTECTED_DEVICE,
                onClick = { onRoleSelected(AppRole.PROTECTED_DEVICE) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("role_protected_button"),
            ) {
                Text("هذا الجهاز (تعافي)")
            }
            SegmentedButton(
                selected = localConfig.appRole == AppRole.MANAGER,
                enabled = !isRoleLocked,
                onClick = { onRoleSelected(AppRole.MANAGER) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("role_manager_button"),
            ) {
                Text("إدارة أجهزة أخرى (مدير)")
            }
        }
        if (isRoleLocked) {
            Text(
                text = "الدور مقفل على «هذا الجهاز (تعافي)» بعد الربط، ولا يمكن تغييره إلا عبر المدير.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (localConfig.appRole == AppRole.MANAGER && !isRoleLocked) {
            ManagerPanel(
                managedDevicesState = managedDevicesState,
                activePairingCodeState = activePairingCodeState,
                isBusy = isBusy,
                onCreatePairingCode = onCreatePairingCode,
                onRevokePairingCode = onRevokePairingCode,
                onSendRemoteCommand = onSendRemoteCommand,
                onRemoveManagedDevice = onRemoveManagedDevice,
            )
        } else {
            ProtectedDevicePanel(
                localConfig = localConfig,
                linkedDeviceState = linkedDeviceState,
                isBusy = isBusy,
                isEmergencyPasswordSet = isEmergencyPasswordSet,
                onLookupPairingCode = onLookupPairingCode,
                onUnpairWithEmergencyPassword = onUnpairWithEmergencyPassword,
            )
        }

        Spacer(modifier = Modifier.height(76.dp))
    }

    if (pendingConsentCode != null) {
        PairingConsentDialog(
            pairingCode = pendingConsentCode,
            isBusy = isBusy,
            onApprove = onApprovePairingConsent,
            onDismiss = onDismissConsent,
        )
    }
}

@Composable
private fun ManagerPanel(
    managedDevicesState: UiState<List<ManagedDevice>>,
    activePairingCodeState: UiState<PairingCode?>,
    isBusy: Boolean,
    onCreatePairingCode: (String) -> Unit,
    onRevokePairingCode: (String) -> Unit,
    onSendRemoteCommand: (ManagedDevice, Boolean) -> Unit,
    onRemoveManagedDevice: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var deviceLabel by remember { mutableStateOf("") }

    // Create Single-Use High-Entropy Pairing Code Card (listing pairingCodes collection is disabled in rules)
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
            Text("ربط جهاز محمي جديد بكود مؤقت", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "ينشئ كوداً عشوائياً من 12 رمزاً صالحاً لمدة 10 دقائق ويُستخدم مرة واحدة فقط. عرض قائمة الأكواد ممنوع أمنياً في قواعد Firestore لمنع التخمين.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = deviceLabel,
                onValueChange = { deviceLabel = it.take(60) },
                label = { Text("اسم تعريفي للجهاز (اختياري، مثل: هاتف الابن)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pairing_label_input"),
                shape = RoundedCornerShape(14.dp),
            )
            Button(
                onClick = {
                    onCreatePairingCode(deviceLabel)
                    deviceLabel = ""
                },
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("create_pairing_code_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
            ) {
                Icon(Icons.Filled.AddLink, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("إنشاء كود ربط مؤقت")
            }

            if (activePairingCodeState is UiState.Success) {
                val activeCode = activePairingCodeState.data
                if (activeCode != null &&
                    activeCode.parsedStatus() == PairingStatus.PENDING &&
                    !activeCode.isExpiredNow()
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeCode.id,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = EmeraldPrimary,
                                )
                                Text(
                                    text = (activeCode.deviceLabel.ifBlank { "كود نشط لمرة واحدة" }) +
                                        " • ينتهي ${formatTimestamp(activeCode.expiresAt)}",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = { clipboard.setText(AnnotatedString(activeCode.id)) },
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "نسخ الكود")
                                }
                                IconButton(
                                    onClick = { onRevokePairingCode(activeCode.id) },
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = "إلغاء الكود")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Managed Devices List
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.Devices, contentDescription = null, tint = EmeraldPrimary)
                Text("الأجهزة المرتبطة بك", style = MaterialTheme.typography.titleLarge)
            }

            when (managedDevicesState) {
                is UiState.Loading -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    }
                }
                is UiState.Error -> {
                    Text(
                        text = managedDevicesState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                is UiState.Success -> {
                    if (managedDevicesState.data.isEmpty()) {
                        Text(
                            text = "لا توجد أجهزة مرتبطة بعد. أنشئ كود ربط مؤقت بالأعلى وفعّله من الجهاز المحمي.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        managedDevicesState.data.forEach { device ->
                            ManagedDeviceCard(
                                device = device,
                                isBusy = isBusy,
                                onStart = { onSendRemoteCommand(device, true) },
                                onStop = { onSendRemoteCommand(device, false) },
                                onRemove = { onRemoveManagedDevice(device.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManagedDeviceCard(
    device: ManagedDevice,
    isBusy: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRemove: () -> Unit,
) {
    val isPendingAck = device.commandSeq > device.executedCommandSeq
    val ackStatusText = when {
        isPendingAck -> "في الانتظار — بانتظار تأكيد التنفيذ من الجهاز (أمر #${device.commandSeq})"
        device.parsedResult() == CommandExecutionResult.NEEDS_VPN_PERMISSION ->
            "فشل التنفيذ: الجهاز بحاجة لمنح صلاحية VPN (${device.lastCommandError ?: "يرجى فتح التطبيق"})"
        device.parsedResult() == CommandExecutionResult.FAILED ->
            "فشل التنفيذ: ${device.lastCommandError ?: "تعذر تطبيق الأمر على الجهاز"}"
        device.parsedResult() == CommandExecutionResult.APPLIED_ACTIVE ->
            "تم تأكيد تشغيل الحجب ✓"
        device.parsedResult() == CommandExecutionResult.APPLIED_STOPPED ->
            "تم تأكيد إيقاف الحجب ✓"
        else -> "متصل ومستعد"
    }

    val ackColor = when {
        isPendingAck -> AmberWarning
        device.parsedResult() == CommandExecutionResult.NEEDS_VPN_PERMISSION ||
            device.parsedResult() == CommandExecutionResult.FAILED -> CoralDanger
        else -> EmeraldPrimary
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.deviceName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "آخر اتصال: ${formatTimestamp(device.lastSeenAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (device.blockingActive) EmeraldPrimary.copy(alpha = 0.16f) else CoralDanger.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = if (device.blockingActive) "الحجب نشط" else "الحجب متوقف",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (device.blockingActive) EmeraldPrimary else CoralDanger,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = when {
                        isPendingAck -> Icons.Filled.HourglassTop
                        device.parsedResult() == CommandExecutionResult.NEEDS_VPN_PERMISSION -> Icons.Filled.Warning
                        device.parsedResult() == CommandExecutionResult.FAILED -> Icons.Filled.ErrorOutline
                        else -> Icons.Filled.CheckCircle
                    },
                    contentDescription = null,
                    tint = ackColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = ackStatusText,
                    style = MaterialTheme.typography.bodySmall,
                    color = ackColor,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onStart,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("remote_start_button_${device.id}"),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("تشغيل")
                }
                OutlinedButton(
                    onClick = onStop,
                    enabled = !isBusy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("remote_stop_button_${device.id}"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralDanger),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("إيقاف")
                }
                IconButton(onClick = onRemove, enabled = !isBusy) {
                    Icon(Icons.Filled.LinkOff, contentDescription = "فك الارتباط")
                }
            }
        }
    }
}

@Composable
private fun ProtectedDevicePanel(
    localConfig: LocalAppConfig,
    linkedDeviceState: UiState<ManagedDevice?>,
    isBusy: Boolean,
    isEmergencyPasswordSet: Boolean,
    onLookupPairingCode: (String) -> Unit,
    onUnpairWithEmergencyPassword: (CharArray) -> Boolean,
) {
    var codeInput by remember { mutableStateOf("") }
    var showEmergencyUnpairDialog by remember { mutableStateOf(false) }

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
            if (!localConfig.isPairedAsProtectedDevice) {
                Text("ربط هذا الجهاز بجهاز المدير", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "أدخل الكود المؤقت الظاهر على هاتف ولي الأمر (12 رمزاً). يستخدم هذا الجهاز حسابه المستقل فقط ولا يحفظ حساب المدير أو كلمة مروره، وستظهر لك نافذة موافقة صريحة قبل الربط.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = {
                        codeInput = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(32)
                    },
                    label = { Text("كود الربط المؤقت (12 رمزاً)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pairing_code_input"),
                    shape = RoundedCornerShape(14.dp),
                )
                Button(
                    onClick = { onLookupPairingCode(codeInput) },
                    enabled = !isBusy && codeInput.length >= 10,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("verify_pairing_code_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                ) {
                    Text("التحقق من الكود وطلب الموافقة")
                }
            } else {
                Text("الجهاز مرتبط بالتحكم عن بُعد", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "المدير المصرح له: ${localConfig.pairedManagerName ?: "ولي الأمر"}",
                    style = MaterialTheme.typography.titleMedium,
                    color = EmeraldPrimary,
                )
                Text(
                    text = "يقرأ هذا الجهاز أوامر التشغيل والإيقاف الخاصة به ويكتب حالته فقط في قاعدة البيانات، ولا يملك أي صلاحيات على حساب المدير أو الأجهزة الأخرى.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (linkedDeviceState is UiState.Success && linkedDeviceState.data != null) {
                    val dev = linkedDeviceState.data
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("اسم الجهاز: ${dev.deviceName}", style = MaterialTheme.typography.bodyMedium)
                            Text("آخر اتصال مؤكد: ${formatTimestamp(dev.lastSeenAt)}", style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = "حالة الحجب الفعلية: ${if (dev.blockingActive) "مفعّلة" else "متوقفة"}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (dev.commandSeq > dev.executedCommandSeq) {
                                Text(
                                    text = "حالة الأمر: في الانتظار للتنفيذ...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AmberWarning,
                                )
                            } else if (!dev.lastCommandError.isNullOrBlank()) {
                                Text(
                                    text = "تنبيه آخر أمر: ${dev.lastCommandError}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CoralDanger,
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "لا يمكن فك الربط أو تغيير إعدادات الحجب من هذا الجهاز وحده. لإلغاء الربط: يقوم المدير بحذف الجهاز من هاتفه أو إدخال كلمة مرور الطوارئ للمدير.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedButton(
                    onClick = { showEmergencyUnpairDialog = true },
                    enabled = !isBusy && isEmergencyPasswordSet,
                    modifier = Modifier.testTag("unpair_device_button"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralDanger),
                ) {
                    Icon(Icons.Filled.LinkOff, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (isEmergencyPasswordSet) {
                            "فك الربط (بكلمة مرور الطوارئ للمدير)"
                        } else {
                            "فك الربط مقفل (عبر المدير فقط)"
                        }
                    )
                }
            }
        }
    }

    if (showEmergencyUnpairDialog) {
        VerifyPasswordToStopDialog(
            isPairedAsProtectedDevice = true,
            isEmergencyPasswordSet = isEmergencyPasswordSet,
            onDismiss = { showEmergencyUnpairDialog = false },
            onVerifyAndStop = onUnpairWithEmergencyPassword,
        )
    }
}

@Composable
private fun PairingConsentDialog(
    pairingCode: PairingCode,
    isBusy: Boolean,
    onApprove: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var deviceName by remember(pairingCode.id) { mutableStateOf(pairingCode.deviceLabel) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Shield, contentDescription = null, tint = EmeraldPrimary) },
        title = { Text("موافقة صريحة على التحكم عن بُعد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "يطلب (${pairingCode.managerDisplayName}) ربط هذا الجهاز للمتابعة والحماية عن بُعد.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "• سيتمكن المدير (صديق أو صديقة الرحلة / ولي الأمر) من تشغيل وإيقاف التصفية الآمنة عن بُعد ورؤية حالة الحماية وآخر وقت اتصال.\n" +
                        "• لن يجمع التطبيق سجل التصفح أو الرسائل أو الموقع الجغرافي.\n" +
                        "• لا يملك هذا الجهاز صلاحيات المدير ولا يحفظ كلمة مرور حسابه.\n" +
                        "• سيظهر إشعار دائم هادئ يوضح حالة الحماية والمتابعة عن بُعد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it.take(60) },
                    label = { Text("اسم هذا الجهاز (يظهر للمدير)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onApprove(deviceName) },
                enabled = !isBusy,
                modifier = Modifier.testTag("approve_pairing_button"),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
            ) {
                Text("أوافق وأربط الجهاز")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text("رفض")
            }
        },
    )
}

private fun formatTimestamp(timestamp: Timestamp?): String {
    if (timestamp == null) return "بانتظار الاتصال..."
    val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm:ss", Locale("ar"))
    return fmt.format(timestamp.toDate())
}
