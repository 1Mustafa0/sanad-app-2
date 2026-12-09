package com.example.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import com.example.remote.RemoteControlService

object VpnController {

    fun prepareVpnIntent(context: Context): Intent? {
        return VpnService.prepare(context)
    }

    fun isVpnPermissionGranted(context: Context): Boolean {
        return VpnService.prepare(context) == null
    }

    fun startBlocking(context: Context): Boolean {
        if (!isVpnPermissionGranted(context)) return false
        val intent = Intent(context, FamilyBlockVpnService::class.java).apply {
            action = FamilyBlockVpnService.ACTION_START
            putExtra(FamilyBlockVpnService.EXTRA_STARTED_BY_APP, true)
        }
        startForegroundServiceCompat(context, intent)
        return true
    }

    fun stopBlocking(context: Context, clearDesiredFlag: Boolean = true) {
        val intent = Intent(context, FamilyBlockVpnService::class.java).apply {
            action = FamilyBlockVpnService.ACTION_STOP
            putExtra(FamilyBlockVpnService.EXTRA_CLEAR_DESIRED, clearDesiredFlag)
        }
        context.startService(intent)
    }

    fun ensureRemoteControlServiceRunning(context: Context) {
        val intent = Intent(context, RemoteControlService::class.java).apply {
            action = RemoteControlService.ACTION_ENSURE_RUNNING
        }
        startForegroundServiceCompat(context, intent)
    }

    private fun startForegroundServiceCompat(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }
}
