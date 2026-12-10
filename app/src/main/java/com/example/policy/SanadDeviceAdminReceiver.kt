package com.example.policy

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Entry point that lets Android make Sanad a Device Owner (via `dpm set-device-owner`).
 *
 * It deliberately applies NO restriction on its own when enabled. The restrictions need an
 * explicit consent step and an existing emergency password, both handled in the in-app card
 * (see StrongProtectionCard) and [DevicePolicyController.enableLockdown].
 */
class SanadDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "Sanad device admin enabled (deviceOwner=${DevicePolicyController.isDeviceOwner(context)})")
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "إيقاف مدير الجهاز يفك حماية سَنَد. يتم ذلك من داخل التطبيق بكلمة مرور الطوارئ."

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        DevicePolicyController.clearLockdownFlag(context)
        Log.i(TAG, "Sanad device admin disabled")
    }

    private companion object {
        const val TAG = "SanadDeviceAdmin"
    }
}
