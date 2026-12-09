package com.example.vpn

import android.util.Log
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lightweight L3->L4 TCP/53 DNS proxy for VpnService TUN forwarding (IPv4 & IPv6).
 * Forwards DNS-over-TCP streams over protected Sockets to Cloudflare Family DNS and inspects
 * only the 2-byte length-prefixed DNS answers for block indicators (0.0.0.0 / ::) to maintain
 * real numeric counters without recording domain names.
 */
class TcpDnsProxy(
    private val scope: CoroutineScope,
    private val protectSocket: (Socket) -> Boolean,
    private val writeTunPacket: suspend (ByteArray) -> Unit,
    private val onDnsResponseProcessed: suspend (blocked: Boolean) -> Unit,
) {

    private data class SessionKey(
        val ipVersion: Int,
        val srcIpHex: String,
        val srcPort: Int,
        val dstIpHex: String,
        val dstPort: Int,
    )

    private inner class TcpSession(
        val key: SessionKey,
        val ipVersion: Int,
        val clientAddr: ByteArray,
        val serverAddr: ByteArray,
        val clientPort: Int,
        val serverPort: Int,
        initialClientSeq: Long,
    ) {
        val lock = Any()
        var clientNextSeq: Long = (initialClientSeq + 1L) and UINT32_MASK
        var serverSeq: Long = nextInitialSeq()
        var upstreamSocket: Socket? = null
        var readerJob: Job? = null
        var closed: Boolean = false
    }

    private val sessions = ConcurrentHashMap<SessionKey, TcpSession>()
    private val seqSeed = AtomicLong(0x10203040L)

    private fun nextInitialSeq(): Long {
        return seqSeed.addAndGet(0x01010101L) and UINT32_MASK
    }

    fun handlePacket(packet: DnsPacketProcessor.ParsedTcpPacket) {
        val key = SessionKey(
            ipVersion = packet.ipVersion,
            srcIpHex = packet.sourceAddress.toHex(),
            srcPort = packet.sourcePort,
            dstIpHex = packet.destinationAddress.toHex(),
            dstPort = packet.destinationPort,
        )

        if (packet.isRst) {
            closeSession(key, sendRst = false)
            return
        }

        if (packet.isSyn && !packet.isAck) {
            // Replace any stale session for the same 4-tuple
            closeSession(key, sendRst = false)
            if (sessions.size >= MAX_CONCURRENT_SESSIONS) {
                sendControlPacket(
                    ipVersion = packet.ipVersion,
                    srcAddr = packet.destinationAddress,
                    dstAddr = packet.sourceAddress,
                    srcPort = packet.destinationPort,
                    dstPort = packet.sourcePort,
                    seq = 0L,
                    ack = (packet.sequenceNumber + 1L) and UINT32_MASK,
                    flags = DnsPacketProcessor.TCP_FLAG_RST or DnsPacketProcessor.TCP_FLAG_ACK,
                )
                return
            }

            val session = TcpSession(
                key = key,
                ipVersion = packet.ipVersion,
                clientAddr = packet.sourceAddress,
                serverAddr = packet.destinationAddress,
                clientPort = packet.sourcePort,
                serverPort = packet.destinationPort,
                initialClientSeq = packet.sequenceNumber,
            )
            sessions[key] = session

            scope.launch(Dispatchers.IO) {
                val sock = connectProtectedUpstream(packet.targetUpstreamHost(), packet.ipVersion)
                if (sock == null) {
                    closeSession(key, sendRst = true)
                    return@launch
                }
                synchronized(session.lock) {
                    if (session.closed) {
                        runCatching { sock.close() }
                        return@launch
                    }
                    session.upstreamSocket = sock
                }

                // Reply SYN+ACK
                val synAckSeq: Long
                val synAckAck: Long
                synchronized(session.lock) {
                    synAckSeq = session.serverSeq
                    synAckAck = session.clientNextSeq
                    session.serverSeq = (session.serverSeq + 1L) and UINT32_MASK
                }
                writeTunPacket(
                    DnsPacketProcessor.buildTcpPacket(
                        ipVersion = session.ipVersion,
                        srcAddr = session.serverAddr,
                        dstAddr = session.clientAddr,
                        srcPort = session.serverPort,
                        dstPort = session.clientPort,
                        sequenceNumber = synAckSeq,
                        acknowledgmentNumber = synAckAck,
                        flags = DnsPacketProcessor.TCP_FLAG_SYN or DnsPacketProcessor.TCP_FLAG_ACK,
                    )
                )

                session.readerJob = scope.launch(Dispatchers.IO) {
                    pumpUpstreamToTun(session, sock)
                }
            }
            return
        }

        val session = sessions[key] ?: return

        if (packet.payload.isNotEmpty()) {
            var bytesToForward: ByteArray? = null
            var ackToSend: Long? = null
            var seqToSend = 0L
            synchronized(session.lock) {
                if (!session.closed && packet.sequenceNumber == session.clientNextSeq) {
                    session.clientNextSeq = (session.clientNextSeq + packet.payload.size.toLong()) and UINT32_MASK
                    bytesToForward = packet.payload
                    ackToSend = session.clientNextSeq
                    seqToSend = session.serverSeq
                }
            }
            if (bytesToForward != null && ackToSend != null) {
                scope.launch(Dispatchers.IO) {
                    writeTunPacket(
                        DnsPacketProcessor.buildTcpPacket(
                            ipVersion = session.ipVersion,
                            srcAddr = session.serverAddr,
                            dstAddr = session.clientAddr,
                            srcPort = session.serverPort,
                            dstPort = session.clientPort,
                            sequenceNumber = seqToSend,
                            acknowledgmentNumber = ackToSend!!,
                            flags = DnsPacketProcessor.TCP_FLAG_ACK,
                        )
                    )
                    val sock = synchronized(session.lock) { session.upstreamSocket }
                    try {
                        sock?.getOutputStream()?.apply {
                            write(bytesToForward)
                            flush()
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "TCP DNS upstream write failed: ${e.message}")
                        closeSession(key, sendRst = true)
                    }
                }
            }
        }

        if (packet.isFin) {
            val finSeq: Long
            val finAck: Long
            synchronized(session.lock) {
                if (session.closed) return
                session.clientNextSeq = (packet.sequenceNumber + packet.payload.size.toLong() + 1L) and UINT32_MASK
                finSeq = session.serverSeq
                finAck = session.clientNextSeq
                session.serverSeq = (session.serverSeq + 1L) and UINT32_MASK
            }
            scope.launch(Dispatchers.IO) {
                writeTunPacket(
                    DnsPacketProcessor.buildTcpPacket(
                        ipVersion = session.ipVersion,
                        srcAddr = session.serverAddr,
                        dstAddr = session.clientAddr,
                        srcPort = session.serverPort,
                        dstPort = session.clientPort,
                        sequenceNumber = finSeq,
                        acknowledgmentNumber = finAck,
                        flags = DnsPacketProcessor.TCP_FLAG_FIN or DnsPacketProcessor.TCP_FLAG_ACK,
                    )
                )
                closeSession(key, sendRst = false)
            }
        }
    }

    private suspend fun pumpUpstreamToTun(session: TcpSession, sock: Socket) {
        val frameAccumulator = ByteArrayOutputStream()
        val buf = ByteArray(2048)
        try {
            val input = sock.getInputStream()
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                val chunk = buf.copyOf(read)

                // Parse 2-byte length-prefixed DNS frames to update real query counters
                frameAccumulator.write(chunk)
                drainDnsFrames(frameAccumulator)

                // Forward raw TCP payload chunk back to TUN
                var offset = 0
                while (offset < chunk.size) {
                    val segLen = minOf(MAX_TCP_SEGMENT, chunk.size - offset)
                    val segment = chunk.copyOfRange(offset, offset + segLen)
                    offset += segLen

                    val pktSeq: Long
                    val pktAck: Long
                    synchronized(session.lock) {
                        if (session.closed) return
                        pktSeq = session.serverSeq
                        pktAck = session.clientNextSeq
                        session.serverSeq = (session.serverSeq + segment.size.toLong()) and UINT32_MASK
                    }

                    writeTunPacket(
                        DnsPacketProcessor.buildTcpPacket(
                            ipVersion = session.ipVersion,
                            srcAddr = session.serverAddr,
                            dstAddr = session.clientAddr,
                            srcPort = session.serverPort,
                            dstPort = session.clientPort,
                            sequenceNumber = pktSeq,
                            acknowledgmentNumber = pktAck,
                            flags = DnsPacketProcessor.TCP_FLAG_PSH or DnsPacketProcessor.TCP_FLAG_ACK,
                            payload = segment,
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "TCP DNS upstream read ended: ${e.message}")
        } finally {
            // Send FIN+ACK if session wasn't already closed by client
            var shouldSendFin = false
            var finSeq = 0L
            var finAck = 0L
            synchronized(session.lock) {
                if (!session.closed) {
                    shouldSendFin = true
                    finSeq = session.serverSeq
                    finAck = session.clientNextSeq
                    session.serverSeq = (session.serverSeq + 1L) and UINT32_MASK
                }
            }
            if (shouldSendFin) {
                writeTunPacket(
                    DnsPacketProcessor.buildTcpPacket(
                        ipVersion = session.ipVersion,
                        srcAddr = session.serverAddr,
                        dstAddr = session.clientAddr,
                        srcPort = session.serverPort,
                        dstPort = session.clientPort,
                        sequenceNumber = finSeq,
                        acknowledgmentNumber = finAck,
                        flags = DnsPacketProcessor.TCP_FLAG_FIN or DnsPacketProcessor.TCP_FLAG_ACK,
                    )
                )
            }
            closeSession(session.key, sendRst = false)
        }
    }

    private suspend fun drainDnsFrames(accumulator: ByteArrayOutputStream) {
        var bytes = accumulator.toByteArray()
        var pos = 0
        while (pos + 2 <= bytes.size) {
            val msgLen = ((bytes[pos].toInt() and 0xFF) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
            if (msgLen <= 0) {
                pos += 2
                continue
            }
            if (pos + 2 + msgLen > bytes.size) break
            val dnsMsg = bytes.copyOfRange(pos + 2, pos + 2 + msgLen)
            val blocked = DnsPacketProcessor.isBlockedDnsResponse(dnsMsg)
            onDnsResponseProcessed(blocked)
            pos += 2 + msgLen
        }
        if (pos > 0) {
            val remaining = if (pos < bytes.size) bytes.copyOfRange(pos, bytes.size) else ByteArray(0)
            accumulator.reset()
            if (remaining.isNotEmpty()) {
                accumulator.write(remaining)
            }
        }
    }

    private fun connectProtectedUpstream(primaryHost: InetAddress, ipVersion: Int): Socket? {
        val candidates = buildList {
            add(primaryHost)
            if (ipVersion == 6) {
                add(InetAddress.getByName(DnsPacketProcessor.FAMILY_DNS_IPV4_PRIMARY))
                add(InetAddress.getByName(DnsPacketProcessor.FAMILY_DNS_IPV4_SECONDARY))
            } else {
                add(InetAddress.getByName(DnsPacketProcessor.FAMILY_DNS_IPV4_SECONDARY))
            }
        }
        for (host in candidates) {
            var socket: Socket? = null
            try {
                socket = Socket()
                if (!protectSocket(socket)) {
                    socket.close()
                    continue
                }
                socket.soTimeout = TCP_TIMEOUT_MS
                socket.connect(InetSocketAddress(host, DnsPacketProcessor.DNS_PORT), TCP_TIMEOUT_MS)
                return socket
            } catch (e: Exception) {
                Log.d(TAG, "TCP DNS upstream connect failed (${host.hostAddress}): ${e.message}")
                runCatching { socket?.close() }
            }
        }
        return null
    }

    private fun sendControlPacket(
        ipVersion: Int,
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seq: Long,
        ack: Long,
        flags: Int,
    ) {
        scope.launch(Dispatchers.IO) {
            writeTunPacket(
                DnsPacketProcessor.buildTcpPacket(
                    ipVersion = ipVersion,
                    srcAddr = srcAddr,
                    dstAddr = dstAddr,
                    srcPort = srcPort,
                    dstPort = dstPort,
                    sequenceNumber = seq,
                    acknowledgmentNumber = ack,
                    flags = flags,
                )
            )
        }
    }

    private fun closeSession(key: SessionKey, sendRst: Boolean) {
        val session = sessions.remove(key) ?: return
        var rstSeq = 0L
        var rstAck = 0L
        synchronized(session.lock) {
            if (session.closed) return
            session.closed = true
            rstSeq = session.serverSeq
            rstAck = session.clientNextSeq
            runCatching { session.upstreamSocket?.close() }
            session.upstreamSocket = null
        }
        session.readerJob?.cancel()
        if (sendRst) {
            sendControlPacket(
                ipVersion = session.ipVersion,
                srcAddr = session.serverAddr,
                dstAddr = session.clientAddr,
                srcPort = session.serverPort,
                dstPort = session.clientPort,
                seq = rstSeq,
                ack = rstAck,
                flags = DnsPacketProcessor.TCP_FLAG_RST or DnsPacketProcessor.TCP_FLAG_ACK,
            )
        }
    }

    fun closeAll() {
        val keys = sessions.keys.toList()
        keys.forEach { closeSession(it, sendRst = false) }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    companion object {
        private const val TAG = "TcpDnsProxy"
        private const val UINT32_MASK = 0xFFFF_FFFFL
        private const val MAX_CONCURRENT_SESSIONS = 64
        private const val MAX_TCP_SEGMENT = 1360
        private const val TCP_TIMEOUT_MS = 10_000
    }
}
