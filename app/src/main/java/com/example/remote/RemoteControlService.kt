package com.example.remote

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.example.data.LocalAppConfig
import com.example.data.LocalPrefsRepository
import com.example.vpn.FamilyBlockVpnService
import com.example.vpn.NotificationHelper
import com.example.vpn.VpnController
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Persistent foreground service that keeps listening for remote Firestore START/STOP commands
 * and sends heartbeats even when DNS blocking is stopped.
 * Waits for actual VPN state verification before acknowledging command completion.
 */
class RemoteControlService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefsRepository: LocalPrefsRepository
    private lateinit var remoteRepository: RemoteControlRepository

    private var listenerJob: Job? = null
    private var heartbeatJob: Job? = null
    private var lastSyncedDeviceId: String? = null
    private var lastReportedRunning: Boolean? = null

    override fun onCreate() {
        super.onCreate()
        prefsRepository = LocalPrefsRepository(applicationContext)
        remoteRepository = RemoteControlRepository(applicationContext)
        NotificationHelper.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        serviceScope.launch {
            val config = prefsRepository.getSnapshot()
            val vpnRunning = FamilyBlockVpnService.state.value.isRunning
            val notification = NotificationHelper.buildStatusNotification(
                context = this@RemoteControlService,
                blockingActive = vpnRunning,
                remoteControlLinked = config.isPairedAsProtectedDevice,
                managerName = config.pairedManagerName,
            )
            startForegroundCompat(notification)

            if (!config.isPairedAsProtectedDevice) {
                Log.i(TAG, "Device is no longer paired; stopping RemoteControlService.")
                stopSelf()
                return@launch
            }

            ensureListenersStarted(config)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        listenerJob?.cancel()
        heartbeatJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NotificationHelper.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NotificationHelper.NOTIFICATION_ID, notification)
        }
    }

    @Synchronized
    private fun ensureListenersStarted(initialConfig: LocalAppConfig) {
        val deviceId = initialConfig.pairedDeviceDocId ?: return
        if (listenerJob?.isActive == true && lastSyncedDeviceId == deviceId) return

        lastSyncedDeviceId = deviceId
        listenerJob?.cancel()
        heartbeatJob?.cancel()

        // 1. Observe remote device document for commands + observe local VPN state changes
        listenerJob = serviceScope.launch {
            if (Firebase.auth.currentUser == null) {
                Log.w(TAG, "No authenticated user in RemoteControlService; skipping Firestore listener.")
                return@launch
            }

            launch {
                combine(
                    prefsRepository.configFlow,
                    FamilyBlockVpnService.state,
                ) { cfg, vpnState -> cfg to vpnState }
                    .collectLatest { (cfg, vpnState) ->
                        if (!cfg.isPairedAsProtectedDevice) {
                            stopSelf()
                            return@collectLatest
                        }
                        NotificationHelper.updateNotification(
                            context = this@RemoteControlService,
                            blockingActive = vpnState.isRunning,
                            remoteControlLinked = true,
                            managerName = cfg.pairedManagerName,
                            alwaysOnSystemStart = vpnState.isAlwaysOnSystemStart,
                        )
                        if (lastReportedRunning != vpnState.isRunning && Firebase.auth.currentUser != null) {
                            lastReportedRunning = vpnState.isRunning
                            val result = when {
                                vpnState.isRunning -> CommandExecutionResult.APPLIED_ACTIVE
                                !vpnState.lastError.isNullOrBlank() -> CommandExecutionResult.FAILED
                                else -> CommandExecutionResult.APPLIED_STOPPED
                            }
                            remoteRepository.reportDeviceTelemetry(
                                deviceId = deviceId,
                                blockingActive = vpnState.isRunning,
                                alwaysOnEnabled = VpnController.isVpnPermissionGranted(applicationContext),
                                executedCommandSeq = cfg.lastExecutedCommandSeq,
                                result = result,
                                errorDetail = vpnState.lastError,
                                blockedQueriesCount = cfg.blockedQueriesCount,
                            )
                        }
                    }
            }

            remoteRepository.observeDeviceDocument(deviceId)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    Log.w(TAG, "Error observing device $deviceId: ${(firestoreError ?: error).message}")
                }
                .collectLatest { device ->
                    if (device == null) {
                        Log.w(TAG, "Device document $deviceId removed by manager; clearing local pairing.")
                        prefsRepository.clearPairingState()
                        stopSelf()
                        return@collectLatest
                    }
                    handleIncomingDeviceState(device)
                }
        }

        // 2. Periodic heartbeat so manager sees lastSeenAt even when blocking is stopped
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                if (Firebase.auth.currentUser != null) {
                    val cfg = prefsRepository.getSnapshot()
                    if (!cfg.isPairedAsProtectedDevice) break
                    val vpnState = FamilyBlockVpnService.state.value
                    val result = when {
                        vpnState.isRunning -> CommandExecutionResult.APPLIED_ACTIVE
                        !vpnState.lastError.isNullOrBlank() -> CommandExecutionResult.FAILED
                        else -> CommandExecutionResult.APPLIED_STOPPED
                    }
                    remoteRepository.reportDeviceTelemetry(
                        deviceId = deviceId,
                        blockingActive = vpnState.isRunning,
                        alwaysOnEnabled = VpnController.isVpnPermissionGranted(applicationContext),
                        executedCommandSeq = cfg.lastExecutedCommandSeq,
                        result = result,
                        errorDetail = vpnState.lastError,
                        blockedQueriesCount = cfg.blockedQueriesCount,
                    )
                }
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    /**
     * Leaves the command pending until FamilyBlockVpnService actually enters the target state,
     * or reports NEEDS_VPN_PERMISSION / FAILED if it cannot apply.
     */
    private suspend fun handleIncomingDeviceState(device: ManagedDevice) {
        val cfg = prefsRepository.getSnapshot()
        if (device.commandSeq <= cfg.lastExecutedCommandSeq) return

        val shouldEnable = when (device.parsedCommand()) {
            RemoteCommand.START -> true
            RemoteCommand.STOP -> false
            RemoteCommand.NONE -> device.desiredBlocking
        }

        if (shouldEnable) {
            if (!VpnController.isVpnPermissionGranted(applicationContext)) {
                prefsRepository.setLastExecutedCommandSeq(device.commandSeq)
                lastReportedRunning = false
                remoteRepository.reportDeviceTelemetry(
                    deviceId = device.id,
                    blockingActive = false,
                    alwaysOnEnabled = false,
                    executedCommandSeq = device.commandSeq,
                    result = CommandExecutionResult.NEEDS_VPN_PERMISSION,
                    errorDetail = "يلزم فتح التطبيق على الجهاز المحمي والموافقة على صلاحية VPN.",
                    blockedQueriesCount = cfg.blockedQueriesCount,
                )
                return
            }

            prefsRepository.setBlockingDesiredLocal(true)
            VpnController.startBlocking(applicationContext)

            val confirmedState = withTimeoutOrNull(COMMAND_CONFIRM_TIMEOUT_MS) {
                FamilyBlockVpnService.state.first { it.isRunning || !it.lastError.isNullOrBlank() }
            }
            val latestCount = prefsRepository.getSnapshot().blockedQueriesCount
            if (confirmedState?.isRunning == true) {
                prefsRepository.setLastExecutedCommandSeq(device.commandSeq)
                lastReportedRunning = true
                remoteRepository.reportDeviceTelemetry(
                    deviceId = device.id,
                    blockingActive = true,
                    alwaysOnEnabled = true,
                    executedCommandSeq = device.commandSeq,
                    result = CommandExecutionResult.APPLIED_ACTIVE,
                    errorDetail = null,
                    blockedQueriesCount = latestCount,
                )
            } else {
                val errMsg = confirmedState?.lastError ?: "انتهت مهلة تأكيد تشغيل نفق VPN على الجهاز."
                prefsRepository.setBlockingDesiredLocal(false)
                prefsRepository.setLastExecutedCommandSeq(device.commandSeq)
                lastReportedRunning = false
                remoteRepository.reportDeviceTelemetry(
                    deviceId = device.id,
                    blockingActive = false,
                    alwaysOnEnabled = VpnController.isVpnPermissionGranted(applicationContext),
                    executedCommandSeq = device.commandSeq,
                    result = CommandExecutionResult.FAILED,
                    errorDetail = errMsg,
                    blockedQueriesCount = latestCount,
                )
            }
        } else {
            prefsRepository.setBlockingDesiredLocal(false)
            VpnController.stopBlocking(applicationContext, clearDesiredFlag = true)

            val confirmedStopped = withTimeoutOrNull(COMMAND_CONFIRM_TIMEOUT_MS) {
                FamilyBlockVpnService.state.first { !it.isRunning }
            }
            val latestCount = prefsRepository.getSnapshot().blockedQueriesCount
            if (confirmedStopped != null) {
                prefsRepository.setLastExecutedCommandSeq(device.commandSeq)
                lastReportedRunning = false
                remoteRepository.reportDeviceTelemetry(
                    deviceId = device.id,
                    blockingActive = false,
                    alwaysOnEnabled = VpnController.isVpnPermissionGranted(applicationContext),
                    executedCommandSeq = device.commandSeq,
                    result = CommandExecutionResult.APPLIED_STOPPED,
                    errorDetail = null,
                    blockedQueriesCount = latestCount,
                )
            } else {
                prefsRepository.setLastExecutedCommandSeq(device.commandSeq)
                remoteRepository.reportDeviceTelemetry(
                    deviceId = device.id,
                    blockingActive = FamilyBlockVpnService.state.value.isRunning,
                    alwaysOnEnabled = VpnController.isVpnPermissionGranted(applicationContext),
                    executedCommandSeq = device.commandSeq,
                    result = CommandExecutionResult.FAILED,
                    errorDetail = "انتهت مهلة تأكيد إيقاف نفق VPN على الجهاز.",
                    blockedQueriesCount = latestCount,
                )
            }
        }
    }

    companion object {
        private const val TAG = "RemoteControlService"
        private const val HEARTBEAT_INTERVAL_MS = 60_000L
        private const val COMMAND_CONFIRM_TIMEOUT_MS = 6_000L
        const val ACTION_ENSURE_RUNNING = "com.example.remote.ACTION_ENSURE_RUNNING"
    }
}
