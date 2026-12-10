package com.example.vpn

import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.example.data.LocalPrefsRepository
import com.example.policy.DevicePolicyController
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

data class VpnServiceState(
    val isRunning: Boolean = false,
    val isAlwaysOnSystemStart: Boolean = false,
    val sessionFilteredCount: Long = 0L,
    val totalQueriesForwarded: Long = 0L,
    val lastError: String? = null,
)

class FamilyBlockVpnService : VpnService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tunnelJob: Job? = null
    private var tunInterface: ParcelFileDescriptor? = null
    private var tcpDnsProxy: TcpDnsProxy? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val writeMutex = Mutex()
    private val forwardLimiter = Semaphore(48)
    private val pendingTotalQueries = AtomicLong(0L)
    private val pendingBlockedQueries = AtomicLong(0L)
    private lateinit var prefsRepository: LocalPrefsRepository

    override fun onCreate() {
        super.onCreate()
        prefsRepository = LocalPrefsRepository(applicationContext)
        NotificationHelper.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopVpnInternal(clearDesiredFlag = intent.getBooleanExtra(EXTRA_CLEAR_DESIRED, true))
            return START_NOT_STICKY
        }

        val startedByApp = intent?.getBooleanExtra(EXTRA_STARTED_BY_APP, false) == true
        val isAlwaysOnSystem = !startedByApp

        serviceScope.launch {
            val config = prefsRepository.getSnapshot()
            val notification = NotificationHelper.buildStatusNotification(
                context = this@FamilyBlockVpnService,
                blockingActive = true,
                remoteControlLinked = config.isPairedAsProtectedDevice,
                managerName = config.pairedManagerName,
                alwaysOnSystemStart = isAlwaysOnSystem,
            )
            startForegroundCompat(notification)
            if (isAlwaysOnSystem) {
                prefsRepository.setBlockingDesiredLocal(true)
            }
            startTunnelIfNeeded(isAlwaysOnSystem)
        }

        return START_STICKY
    }

    override fun onRevoke() {
        Log.w(TAG, "VPN permission revoked by user or another VPN app")
        // Under the Device Owner lockdown the "desired" flag must survive a revoke, so that
        // always-on / boot can bring blocking back instead of leaving it off for good.
        stopVpnInternal(clearDesiredFlag = !DevicePolicyController.isLockdownActive(this))
        super.onRevoke()
    }

    override fun onDestroy() {
        flushPendingStatsSync()
        closeTunnelOnly()
        _state.update { it.copy(isRunning = false, isAlwaysOnSystemStart = false) }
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
    private fun startTunnelIfNeeded(isAlwaysOnSystem: Boolean) {
        if (tunInterface != null && tunnelJob?.isActive == true) {
            _state.update {
                it.copy(
                    isRunning = true,
                    isAlwaysOnSystemStart = isAlwaysOnSystem,
                    lastError = null,
                )
            }
            return
        }

        closeTunnelOnly()

        val builder = Builder()
            .setSession("حماية سَنَد (DNS العائلي)")
            .setMtu(1500)
            // IPv4 TUN + only Family DNS IPs routed (rest of internet flows directly without interruption)
            .addAddress(TUN_IPV4_ADDRESS, 32)
            .addRoute(DnsPacketProcessor.FAMILY_DNS_IPV4_PRIMARY, 32)
            .addRoute(DnsPacketProcessor.FAMILY_DNS_IPV4_SECONDARY, 32)
            .addDnsServer(DnsPacketProcessor.FAMILY_DNS_IPV4_PRIMARY)
            .addDnsServer(DnsPacketProcessor.FAMILY_DNS_IPV4_SECONDARY)
            // IPv6 TUN + IPv6 Family DNS IPs
            .addAddress(TUN_IPV6_ADDRESS, 128)
            .addRoute(DnsPacketProcessor.FAMILY_DNS_IPV6_PRIMARY, 128)
            .addRoute(DnsPacketProcessor.FAMILY_DNS_IPV6_SECONDARY, 128)
            .addDnsServer(DnsPacketProcessor.FAMILY_DNS_IPV6_PRIMARY)
            .addDnsServer(DnsPacketProcessor.FAMILY_DNS_IPV6_SECONDARY)
            .setBlocking(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }
        runCatching { builder.addDisallowedApplication(packageName) }

        val established = try {
            builder.establish()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to establish VPN interface", e)
            null
        }

        if (established == null) {
            _state.update {
                it.copy(
                    isRunning = false,
                    lastError = "تعذر تفعيل VPN. يرجى الموافقة على صلاحية VPN من النظام.",
                )
            }
            stopSelf()
            return
        }

        tunInterface = established
        registerDefaultNetworkMonitor()
        _state.update {
            it.copy(
                isRunning = true,
                isAlwaysOnSystemStart = isAlwaysOnSystem,
                lastError = null,
            )
        }

        tunnelJob = serviceScope.launch {
            runPacketLoop(established)
        }
    }

    private fun registerDefaultNetworkMonitor() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        cm.activeNetwork?.let { active ->
            val caps = cm.getNetworkCapabilities(active)
            if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true) {
                runCatching { setUnderlyingNetworks(arrayOf(active)) }
            }
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val caps = cm.getNetworkCapabilities(network)
                if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) == true) {
                    runCatching { setUnderlyingNetworks(arrayOf(network)) }
                }
            }

            override fun onLost(network: Network) {
                runCatching { setUnderlyingNetworks(null) }
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }.onFailure {
            Log.w(TAG, "Could not register default network callback: ${it.message}")
        }
    }

    private fun unregisterDefaultNetworkMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    private suspend fun runPacketLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val packetBuffer = ByteArray(32767)

        val proxy = TcpDnsProxy(
            scope = serviceScope,
            protectSocket = { sock -> protect(sock) },
            writeTunPacket = { pkt -> writeTunPacketSafely(output, pfd, pkt) },
            onDnsResponseProcessed = { blocked -> recordDnsAnswerStats(blocked) },
        )
        tcpDnsProxy = proxy

        try {
            while (serviceScope.isActive && tunInterface === pfd) {
                val readBytes = input.read(packetBuffer)
                if (readBytes <= 0) {
                    if (readBytes < 0) break
                    continue
                }

                val udpRequest = DnsPacketProcessor.parseUdpDnsPacket(packetBuffer, readBytes)
                if (udpRequest != null) {
                    serviceScope.launch {
                        forwardLimiter.withPermit {
                            forwardUdpDnsAndReply(udpRequest, output, pfd)
                        }
                    }
                    continue
                }

                val tcpRequest = DnsPacketProcessor.parseTcpDnsPacket(packetBuffer, readBytes)
                if (tcpRequest != null) {
                    proxy.handlePacket(tcpRequest)
                }
            }
        } catch (e: IOException) {
            if (tunInterface === pfd) {
                Log.w(TAG, "TUN read loop closed: ${e.message}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in VPN TUN loop", e)
        } finally {
            proxy.closeAll()
        }
    }

    private suspend fun writeTunPacketSafely(
        output: FileOutputStream,
        expectedPfd: ParcelFileDescriptor,
        packet: ByteArray,
    ) {
        writeMutex.withLock {
            if (tunInterface === expectedPfd) {
                try {
                    output.write(packet)
                } catch (e: IOException) {
                    Log.w(TAG, "TUN write failed: ${e.message}")
                }
            }
        }
    }

    private suspend fun forwardUdpDnsAndReply(
        request: DnsPacketProcessor.ParsedDnsPacket,
        output: FileOutputStream,
        expectedPfd: ParcelFileDescriptor,
    ) {
        val dnsResponse = queryUpstreamUdpDns(request) ?: return
        val responsePacket = DnsPacketProcessor.buildResponsePacket(request, dnsResponse)
        writeTunPacketSafely(output, expectedPfd, responsePacket)

        val blocked = DnsPacketProcessor.isBlockedDnsResponse(dnsResponse)
        recordDnsAnswerStats(blocked)
    }

    private suspend fun recordDnsAnswerStats(blocked: Boolean) {
        _state.update { current ->
            current.copy(
                totalQueriesForwarded = current.totalQueriesForwarded + 1L,
                sessionFilteredCount = if (blocked) current.sessionFilteredCount + 1L else current.sessionFilteredCount,
            )
        }
        val queuedTotal = pendingTotalQueries.incrementAndGet()
        if (blocked) {
            pendingBlockedQueries.incrementAndGet()
        }
        if (blocked || queuedTotal >= STATS_FLUSH_THRESHOLD) {
            flushPendingStats()
        }
    }

    private suspend fun flushPendingStats() {
        val totalDelta = pendingTotalQueries.getAndSet(0L)
        val blockedDelta = pendingBlockedQueries.getAndSet(0L)
        if (totalDelta > 0L || blockedDelta > 0L) {
            prefsRepository.recordDnsStats(
                totalDelta = totalDelta,
                blockedDelta = blockedDelta,
            )
        }
    }

    private fun flushPendingStatsSync() {
        val totalDelta = pendingTotalQueries.getAndSet(0L)
        val blockedDelta = pendingBlockedQueries.getAndSet(0L)
        if (totalDelta > 0L || blockedDelta > 0L) {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    prefsRepository.recordDnsStats(
                        totalDelta = totalDelta,
                        blockedDelta = blockedDelta,
                    )
                }
            }
        }
    }

    private fun queryUpstreamUdpDns(request: DnsPacketProcessor.ParsedDnsPacket): ByteArray? {
        val primaryTarget = request.targetUpstreamHost()
        val firstTry = sendProtectedDnsDatagram(primaryTarget, request.dnsPayload)
        if (firstTry != null) return firstTry

        // Fallback to IPv4 Family DNS if IPv6 connectivity is unavailable on the current network
        val fallbackHost = if (request.ipVersion == 6) {
            InetAddress.getByName(DnsPacketProcessor.FAMILY_DNS_IPV4_PRIMARY)
        } else {
            InetAddress.getByName(DnsPacketProcessor.FAMILY_DNS_IPV4_SECONDARY)
        }
        return sendProtectedDnsDatagram(fallbackHost, request.dnsPayload)
    }

    private fun sendProtectedDnsDatagram(host: InetAddress, payload: ByteArray): ByteArray? {
        var socket: DatagramSocket? = null
        return try {
            socket = DatagramSocket()
            if (!protect(socket)) {
                Log.w(TAG, "protect(socket) returned false")
                return null
            }
            socket.soTimeout = DNS_TIMEOUT_MS
            val outPacket = DatagramPacket(payload, payload.size, host, DnsPacketProcessor.DNS_PORT)
            socket.send(outPacket)

            val responseBuf = ByteArray(4096)
            val inPacket = DatagramPacket(responseBuf, responseBuf.size)
            socket.receive(inPacket)
            responseBuf.copyOf(inPacket.length)
        } catch (e: Exception) {
            Log.d(TAG, "Upstream UDP DNS query failed for ${host.hostAddress}: ${e.message}")
            null
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun stopVpnInternal(clearDesiredFlag: Boolean) {
        closeTunnelOnly()
        _state.update {
            it.copy(
                isRunning = false,
                isAlwaysOnSystemStart = false,
            )
        }
        serviceScope.launch {
            flushPendingStats()
            if (clearDesiredFlag) {
                prefsRepository.setBlockingDesiredLocal(false)
            }
            val config = prefsRepository.getSnapshot()
            NotificationHelper.updateNotification(
                context = this@FamilyBlockVpnService,
                blockingActive = false,
                remoteControlLinked = config.isPairedAsProtectedDevice,
                managerName = config.pairedManagerName,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    @Synchronized
    private fun closeTunnelOnly() {
        unregisterDefaultNetworkMonitor()
        tcpDnsProxy?.closeAll()
        tcpDnsProxy = null
        tunnelJob?.cancel()
        tunnelJob = null
        try {
            tunInterface?.close()
        } catch (_: Exception) {
        }
        tunInterface = null
    }

    companion object {
        private const val TAG = "FamilyBlockVpn"
        private const val TUN_IPV4_ADDRESS = "10.120.0.1"
        private const val TUN_IPV6_ADDRESS = "fd00:10:120::1"
        private const val DNS_TIMEOUT_MS = 3000
        private const val STATS_FLUSH_THRESHOLD = 10L

        const val ACTION_START = "com.example.vpn.ACTION_START"
        const val ACTION_STOP = "com.example.vpn.ACTION_STOP"
        const val EXTRA_STARTED_BY_APP = "extra_started_by_app"
        const val EXTRA_CLEAR_DESIRED = "extra_clear_desired"

        private val _state = MutableStateFlow(VpnServiceState())
        val state: StateFlow<VpnServiceState> = _state.asStateFlow()
    }
}
