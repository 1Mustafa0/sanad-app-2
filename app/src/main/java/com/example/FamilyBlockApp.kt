package com.example

import android.app.Application
import com.example.vpn.NotificationHelper

class FamilyBlockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
    }
}
