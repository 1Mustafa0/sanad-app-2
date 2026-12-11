package com.example.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import com.example.policy.DevicePolicyController
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.security.StopDelayGate
import com.example.security.StopGateState
import kotlinx.coroutines.delay

/** The gate's state, re-read every second so the countdown moves. A null gate is always open. */
@Composable
fun rememberGateState(gate: StopDelayGate?, refreshKey: Int = 0): State<StopGateState> =
    produceState<StopGateState>(
        initialValue = gate?.state() ?: StopGateState.Open,
        gate,
        refreshKey,
    ) {
        while (true) {
            value = gate?.state() ?: StopGateState.Open
            delay(1_000L)
        }
    }

/** "05:12:09" style countdown. */
fun formatCountdown(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) + 999L) / 1000L
    val h = totalSeconds / 3600L
    val m = (totalSeconds % 3600L) / 60L
    val s = totalSeconds % 60L
    return "%02d:%02d:%02d".format(h, m, s)
}

/**
 * What the person sees in place of the password field while the wait has not finished:
 * an explanation + "start the wait" or the countdown + "cancel".
 * [actionLabel] is the action being protected, e.g. "إيقاف الحجب".
 */
@Composable
fun StopGatePanel(
    gate: StopDelayGate,
    state: StopGateState,
    actionLabel: String,
    onChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (state) {
            StopGateState.Open -> Unit

            StopGateState.Idle -> {
                Text(
                    text = "لحمايتك من القرار اللحظي، $actionLabel يحتاج انتظار ${StopDelayGate.label(gate.delayMs())}. " +
                        "اضغط ابدأ، وارجع بعد انتهاء المدة وأدخل كلمة المرور لتأكيد القرار.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = {
                        gate.request()
                        onChanged()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stop_gate_start_button"),
                ) {
                    Text("ابدأ العدّ التنازلي")
                }
            }

            is StopGateState.Waiting -> {
                Text(
                    text = "المتبقي لـ$actionLabel:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = formatCountdown(state.remainingMs),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("stop_gate_countdown"),
                )
                Text(
                    text = "خُد وقتك. لو غيّرت رأيك، الحماية ما زالت شغّالة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        gate.cancel()
                        onChanged()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stop_gate_cancel_button"),
                ) {
                    Text("إلغاء الطلب والإبقاء على الحماية")
                }
            }

            is StopGateState.Ready -> {
                Text(
                    text = "انتهت مدة الانتظار. أكّد خلال ${formatCountdown(state.windowRemainingMs)} وإلا يبدأ العدّ من جديد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A counter to bump when the gate was changed by a button, so the state is re-read at once. */
@Composable
fun rememberGateRefresh(): Pair<Int, () -> Unit> {
    var tick by remember { mutableIntStateOf(0) }
    return tick to { tick++ }
}

/**
 * Solo mode only: how long stopping blocking / releasing the lockdown makes you wait.
 * Raising the wait is always allowed. Shortening it is allowed only while the protected action
 * is itself allowed right now, otherwise it would be a way around the wait.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StopDelaySettingsCard(
    isBlockingActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val stopGate = remember(context) { StopDelayGate(context, "stop") }
    val releaseGate = remember(context) { StopDelayGate(context, "release") }
    var selected by remember { mutableStateOf(stopGate.delayMs()) }
    var message by remember { mutableStateOf<String?>(null) }

    Card(modifier = modifier.fillMaxWidth().testTag("stop_delay_card")) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("مهلة الإيقاف (بدون مدير)", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "لمنع قرار اللحظة: لإيقاف الحجب أو فك القفل القوي تطلب أولاً ثم تنتظر هذه المدة، وبعدها تؤكد بكلمة المرور. تُطبَّق فقط عندما لا يكون عندك مدير.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StopDelayGate.PRESETS_MS.forEach { preset ->
                    FilterChip(
                        selected = selected == preset,
                        onClick = {
                            val lowering = preset < selected
                            val lockdownOn = DevicePolicyController.isLockdownActive(context)
                            val allowed = !lowering || (
                                (!isBlockingActive || stopGate.canLowerDelay()) &&
                                    (!lockdownOn || releaseGate.canLowerDelay())
                                )
                            if (allowed) {
                                stopGate.setDelayMs(preset)
                                releaseGate.setDelayMs(preset)
                                selected = preset
                                message = null
                            } else {
                                message = "لا يمكن تقصير المهلة والحماية شغّالة. لتقصيرها: أوقف الحماية (أو فك القفل) عبر المهلة الحالية أولاً."
                            }
                        },
                        label = { Text(StopDelayGate.label(preset)) },
                        modifier = Modifier.testTag("stop_delay_chip_$preset"),
                    )
                }
            }
            message?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
