package com.example.vpn

import android.content.Context
import android.content.Intent

interface ProtectionGateway {
    fun isVpnPermissionGranted(): Boolean
    fun prepareVpnIntent(): Intent?
    fun startBlocking(): Boolean
    fun stopBlocking()
    fun ensureRemoteControlServiceRunning()
}

class AndroidProtectionGateway(context: Context) : ProtectionGateway {
    private val appContext = context.applicationContext

    override fun isVpnPermissionGranted(): Boolean {
        return VpnController.isVpnPermissionGranted(appContext)
    }

    override fun prepareVpnIntent(): Intent? {
        return VpnController.prepareVpnIntent(appContext)
    }

    override fun startBlocking(): Boolean {
        return VpnController.startBlocking(appContext)
    }

    override fun stopBlocking() {
        VpnController.stopBlocking(appContext, clearDesiredFlag = true)
    }

    override fun ensureRemoteControlServiceRunning() {
        VpnController.ensureRemoteControlServiceRunning(appContext)
    }
}
