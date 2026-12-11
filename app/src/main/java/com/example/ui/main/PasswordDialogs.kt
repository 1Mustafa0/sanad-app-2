package com.example.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.security.PasswordManager
import com.example.security.StopDelayGate

@Composable
fun VerifyPasswordToStopDialog(
    isPairedAsProtectedDevice: Boolean,
    isEmergencyPasswordSet: Boolean,
    onDismiss: () -> Unit,
    onVerifyAndStop: (CharArray) -> Boolean,
    /** Cooling-off gate for the solo mode (no manager). Null when a manager controls stopping. */
    gate: StopDelayGate? = null,
) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val (refreshTick, bumpRefresh) = rememberGateRefresh()
    val gateState by rememberGateState(gate, refreshTick)
    val gated = gate != null && !gateState.canConfirm

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isPairedAsProtectedDevice) Icons.Filled.AdminPanelSettings else Icons.Filled.Lock,
                contentDescription = null,
            )
        },
        title = {
            Text(
                if (isPairedAsProtectedDevice) {
                    "كلمة مرور الطوارئ (بيد المدير)"
                } else {
                    "تأكيد إيقاف الحماية"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (gate != null) {
                    StopGatePanel(
                        gate = gate,
                        state = gateState,
                        actionLabel = "إيقاف الحجب",
                        onChanged = bumpRefresh,
                    )
                }
                if (!gated) Text(
                    text = when {
                        isPairedAsProtectedDevice && !isEmergencyPasswordSet ->
                            "تم إلغاء صلاحية كلمة المرور المحلية بعد الربط. لا يمكن إيقاف الحماية إلا عبر المدير من هاتفه أو بعد أن يضع المدير كلمة مرور الطوارئ بنفسه على هذا الجهاز."
                        isPairedAsProtectedDevice ->
                            "تم إلغاء كلمة المرور المحلية بعد الربط. أدخل كلمة مرور الطوارئ التي وضعها المدير سراً (تعمل بدون إنترنت)."
                        else ->
                            "أدخل كلمة المرور المحلية لإيقاف تصفية DNS العائلي."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!gated && (!isPairedAsProtectedDevice || isEmergencyPasswordSet)) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            errorText = null
                        },
                        label = {
                            Text(if (isPairedAsProtectedDevice) "كلمة مرور الطوارئ للمدير" else "كلمة المرور")
                        },
                        singleLine = true,
                        isError = errorText != null,
                        supportingText = errorText?.let { msg -> { Text(msg) } },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showPassword) "إخفاء كلمة المرور" else "إظهار كلمة المرور",
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("stop_password_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (!gated && (!isPairedAsProtectedDevice || isEmergencyPasswordSet)) {
                Button(
                    onClick = {
                        val ok = onVerifyAndStop(password.toCharArray())
                        if (ok) {
                            password = ""
                            onDismiss()
                        } else {
                            errorText = if (isPairedAsProtectedDevice) {
                                "كلمة مرور الطوارئ غير صحيحة"
                            } else {
                                "كلمة المرور غير صحيحة"
                            }
                        }
                    },
                    modifier = Modifier.testTag("confirm_stop_password_button"),
                ) {
                    Text("إيقاف الحجب")
                }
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
fun ManagePasswordDialog(
    isPasswordAlreadySet: Boolean,
    isManagerEmergencyMode: Boolean = false,
    onDismiss: () -> Unit,
    onSetInitialPassword: (CharArray) -> Result<Unit>,
    onChangePassword: (CharArray, CharArray) -> Result<Unit>,
) {
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isManagerEmergencyMode) Icons.Filled.AdminPanelSettings else Icons.Filled.Lock,
                contentDescription = null,
            )
        },
        title = {
            Text(
                when {
                    isManagerEmergencyMode && isPasswordAlreadySet -> "تغيير كلمة مرور الطوارئ (للمدير)"
                    isManagerEmergencyMode -> "تعيين كلمة مرور الطوارئ (يضعها المدير)"
                    isPasswordAlreadySet -> "تغيير كلمة مرور الإيقاف"
                    else -> "تعيين كلمة مرور الإيقاف"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isManagerEmergencyMode) {
                        "يضعها المدير أو ولي الأمر بنفسه على هذا الجهاز دون أن يعرفها صاحب الجهاز، وتعمل بدون إنترنت عبر PBKDF2 + Salt."
                    } else {
                        "تُحفظ كلمة المرور كـ Hash + Salt عشوائي باستخدام PBKDF2 ولا تُحفظ كنص عادي أبداً."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (isPasswordAlreadySet) {
                    OutlinedTextField(
                        value = currentPassword,
                        onValueChange = {
                            currentPassword = it
                            errorText = null
                        },
                        label = {
                            Text(if (isManagerEmergencyMode) "كلمة مرور الطوارئ الحالية" else "كلمة المرور الحالية")
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("current_password_input"),
                        shape = RoundedCornerShape(14.dp),
                    )
                }

                OutlinedTextField(
                    value = newPassword,
                    onValueChange = {
                        newPassword = it
                        errorText = null
                    },
                    label = {
                        Text(
                            if (isManagerEmergencyMode) {
                                "كلمة مرور الطوارئ الجديدة (6 أحرف فأكثر)"
                            } else {
                                "كلمة المرور الجديدة (6 أحرف فأكثر)"
                            }
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_password_input"),
                    shape = RoundedCornerShape(14.dp),
                )

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        errorText = null
                    },
                    label = { Text("تأكيد كلمة المرور الجديدة") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_new_password_input"),
                    shape = RoundedCornerShape(14.dp),
                )

                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newPassword.length < PasswordManager.MIN_PASSWORD_LENGTH) {
                        errorText = "يجب ألا تقل كلمة المرور عن ${PasswordManager.MIN_PASSWORD_LENGTH} أحرف"
                        return@Button
                    }
                    if (newPassword != confirmPassword) {
                        errorText = "كلمتا المرور غير متطابقتين"
                        return@Button
                    }
                    val result = if (isPasswordAlreadySet) {
                        onChangePassword(currentPassword.toCharArray(), newPassword.toCharArray())
                    } else {
                        onSetInitialPassword(newPassword.toCharArray())
                    }
                    result.onSuccess {
                        currentPassword = ""
                        newPassword = ""
                        confirmPassword = ""
                        onDismiss()
                    }.onFailure { err ->
                        errorText = err.localizedMessage ?: "تعذر حفظ كلمة المرور"
                    }
                },
                modifier = Modifier.testTag("save_password_button"),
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
