package com.example

import android.app.Application
import com.example.policy.DevicePolicyController
import com.example.vpn.NotificationHelper

class FamilyBlockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
        // Idempotent: re-enforces the Device Owner restrictions only if the person enabled them.
        runCatching { DevicePolicyController.reapplyIfRequested(this) }
    }
}
