package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.LocalPrefsRepository
import com.example.policy.DevicePolicyController
import com.example.vpn.NotificationHelper
import com.example.vpn.VpnController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores the Sanad VPN, RemoteControlService, and any unfinished mandatory Waqfa reminder
 * after device reboot or app update.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Re-enforce Device Owner restrictions first (no-op unless the person enabled them).
                DevicePolicyController.reapplyIfRequested(appContext)

                val prefs = LocalPrefsRepository(appContext)
                val config = prefs.getSnapshot()

                if (config.isPairedAsProtectedDevice) {
                    VpnController.ensureRemoteControlServiceRunning(appContext)
                }

                if (config.blockingDesiredLocal && VpnController.isVpnPermissionGranted(appContext)) {
                    VpnController.startBlocking(appContext)
                }

                if (config.waqfaConsentAccepted && config.mandatoryWaqfaActive) {
                    NotificationHelper.notifyWaqfaPauseRequired(appContext)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to restore services on $action: ${e.message}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
    }
}
