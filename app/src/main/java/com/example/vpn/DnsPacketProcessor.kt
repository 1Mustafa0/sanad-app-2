package com.example.vpn

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Pure IPv4 / IPv6 UDP/53 and TCP/53 DNS packet parser and builder for VpnService TUN forwarding.
 * Never extracts, stores, or logs domain names or browsing history.
 */
object DnsPacketProcessor {

    const val FAMILY_DNS_IPV4_PRIMARY = "1.1.1.3"
    const val FAMILY_DNS_IPV4_SECONDARY = "1.0.0.3"
    const val FAMILY_DNS_IPV6_PRIMARY = "2606:4700:4700::1113"
    const val FAMILY_DNS_IPV6_SECONDARY = "2606:4700:4700::1003"
    const val DNS_PORT = 53

    private const val PROTOCOL_TCP = 6
    private const val PROTOCOL_UDP = 17
    private const val IPV4_MIN_HEADER = 20
    private const val IPV6_HEADER_SIZE = 40
    private const val UDP_HEADER_SIZE = 8
    private const val TCP_MIN_HEADER_SIZE = 20

    const val TCP_FLAG_FIN = 0x01
    const val TCP_FLAG_SYN = 0x02
    const val TCP_FLAG_RST = 0x04
    const val TCP_FLAG_PSH = 0x08
    const val TCP_FLAG_ACK = 0x10

    data class ParsedDnsPacket(
        val ipVersion: Int,
        val sourceAddress: ByteArray,
        val destinationAddress: ByteArray,
        val sourcePort: Int,
        val destinationPort: Int,
        val dnsPayload: ByteArray,
    ) {
        fun targetUpstreamHost(): InetAddress {
            return if (ipVersion == 6) {
                val dst = InetAddress.getByAddress(destinationAddress)
                if (dst is Inet6Address) dst else InetAddress.getByName(FAMILY_DNS_IPV6_PRIMARY)
            } else {
                val dst = InetAddress.getByAddress(destinationAddress)
                if (dst is Inet4Address) dst else InetAddress.getByName(FAMILY_DNS_IPV4_PRIMARY)
            }
        }
    }

    data class ParsedTcpPacket(
        val ipVersion: Int,
        val sourceAddress: ByteArray,
        val destinationAddress: ByteArray,
        val sourcePort: Int,
        val destinationPort: Int,
        val sequenceNumber: Long,
        val acknowledgmentNumber: Long,
        val flags: Int,
        val windowSize: Int,
        val payload: ByteArray,
    ) {
        val isSyn: Boolean get() = (flags and TCP_FLAG_SYN) != 0
        val isAck: Boolean get() = (flags and TCP_FLAG_ACK) != 0
        val isFin: Boolean get() = (flags and TCP_FLAG_FIN) != 0
        val isRst: Boolean get() = (flags and TCP_FLAG_RST) != 0

        fun targetUpstreamHost(): InetAddress {
            return if (ipVersion == 6) {
                val dst = InetAddress.getByAddress(destinationAddress)
                if (dst is Inet6Address) dst else InetAddress.getByName(FAMILY_DNS_IPV6_PRIMARY)
            } else {
                val dst = InetAddress.getByAddress(destinationAddress)
                if (dst is Inet4Address) dst else InetAddress.getByName(FAMILY_DNS_IPV4_PRIMARY)
            }
        }
    }

    private data class TransportSlice(
        val ipVersion: Int,
        val protocol: Int,
        val srcAddr: ByteArray,
        val dstAddr: ByteArray,
        val transportOffset: Int,
        val totalEnd: Int,
    )

    private fun extractTransportSlice(packet: ByteArray, length: Int): TransportSlice? {
        if (length < IPV4_MIN_HEADER || length > packet.size) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        return when (version) {
            4 -> {
                val ihl = (packet[0].toInt() and 0x0F) * 4
                if (ihl < IPV4_MIN_HEADER || length < ihl) return null
                val ipTotalLength = readUInt16(packet, 2).coerceAtMost(length)
                if (ipTotalLength < ihl) return null
                val protocol = packet[9].toInt() and 0xFF
                TransportSlice(
                    ipVersion = 4,
                    protocol = protocol,
                    srcAddr = packet.copyOfRange(12, 16),
                    dstAddr = packet.copyOfRange(16, 20),
                    transportOffset = ihl,
                    totalEnd = ipTotalLength,
                )
            }
            6 -> {
                if (length < IPV6_HEADER_SIZE) return null
                val payloadLen = readUInt16(packet, 4)
                val totalEnd = (IPV6_HEADER_SIZE + payloadLen).coerceAtMost(length)
                if (totalEnd < IPV6_HEADER_SIZE) return null

                var nextHeader = packet[6].toInt() and 0xFF
                var offset = IPV6_HEADER_SIZE
                var extCount = 0
                while (nextHeader in IPV6_EXT_HEADERS && extCount < 6 && offset + 2 <= totalEnd) {
                    extCount++
                    val newNext = packet[offset].toInt() and 0xFF
                    val extLen = if (nextHeader == 44) {
                        8 // Fragment header is fixed 8 bytes
                    } else {
                        ((packet[offset + 1].toInt() and 0xFF) + 1) * 8
                    }
                    if (offset + extLen > totalEnd) return null
                    nextHeader = newNext
                    offset += extLen
                }

                TransportSlice(
                    ipVersion = 6,
                    protocol = nextHeader,
                    srcAddr = packet.copyOfRange(8, 24),
                    dstAddr = packet.copyOfRange(24, 40),
                    transportOffset = offset,
                    totalEnd = totalEnd,
                )
            }
            else -> null
        }
    }

    fun parseUdpDnsPacket(packet: ByteArray, length: Int = packet.size): ParsedDnsPacket? {
        val slice = extractTransportSlice(packet, length) ?: return null
        if (slice.protocol != PROTOCOL_UDP) return null
        val tOff = slice.transportOffset
        if (tOff + UDP_HEADER_SIZE > slice.totalEnd) return null

        val srcPort = readUInt16(packet, tOff)
        val dstPort = readUInt16(packet, tOff + 2)
        if (dstPort != DNS_PORT) return null

        val udpLength = readUInt16(packet, tOff + 4)
        if (udpLength < UDP_HEADER_SIZE || tOff + udpLength > slice.totalEnd) return null

        val dnsPayload = packet.copyOfRange(tOff + UDP_HEADER_SIZE, tOff + udpLength)
        if (dnsPayload.size < 12) return null

        return ParsedDnsPacket(
            ipVersion = slice.ipVersion,
            sourceAddress = slice.srcAddr,
            destinationAddress = slice.dstAddr,
            sourcePort = srcPort,
            destinationPort = dstPort,
            dnsPayload = dnsPayload,
        )
    }

    fun parseTcpDnsPacket(packet: ByteArray, length: Int = packet.size): ParsedTcpPacket? {
        val slice = extractTransportSlice(packet, length) ?: return null
        if (slice.protocol != PROTOCOL_TCP) return null
        val tOff = slice.transportOffset
        if (tOff + TCP_MIN_HEADER_SIZE > slice.totalEnd) return null

        val srcPort = readUInt16(packet, tOff)
        val dstPort = readUInt16(packet, tOff + 2)
        if (dstPort != DNS_PORT) return null

        val dataOffsetBytes = ((packet[tOff + 12].toInt() ushr 4) and 0x0F) * 4
        if (dataOffsetBytes < TCP_MIN_HEADER_SIZE || tOff + dataOffsetBytes > slice.totalEnd) return null

        val seqNum = readUInt32(packet, tOff + 4)
        val ackNum = readUInt32(packet, tOff + 8)
        val flags = packet[tOff + 13].toInt() and 0x3F
        val windowSize = readUInt16(packet, tOff + 14)
        val payload = packet.copyOfRange(tOff + dataOffsetBytes, slice.totalEnd)

        return ParsedTcpPacket(
            ipVersion = slice.ipVersion,
            sourceAddress = slice.srcAddr,
            destinationAddress = slice.dstAddr,
            sourcePort = srcPort,
            destinationPort = dstPort,
            sequenceNumber = seqNum,
            acknowledgmentNumber = ackNum,
            flags = flags,
            windowSize = windowSize,
            payload = payload,
        )
    }

    fun buildResponsePacket(request: ParsedDnsPacket, dnsResponse: ByteArray): ByteArray {
        return if (request.ipVersion == 6) {
            buildIpv6UdpResponse(
                srcAddr = request.destinationAddress,
                dstAddr = request.sourceAddress,
                srcPort = request.destinationPort,
                dstPort = request.sourcePort,
                payload = dnsResponse,
            )
        } else {
            buildIpv4UdpResponse(
                srcAddr = request.destinationAddress,
                dstAddr = request.sourceAddress,
                srcPort = request.destinationPort,
                dstPort = request.sourcePort,
                payload = dnsResponse,
            )
        }
    }

    fun buildIpv4UdpResponse(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val udpLength = UDP_HEADER_SIZE + payload.size
        val totalLength = IPV4_MIN_HEADER + udpLength
        val out = ByteArray(totalLength)

        out[0] = 0x45.toByte()
        out[1] = 0x00
        writeUInt16(out, 2, totalLength)
        writeUInt16(out, 4, 0)
        out[6] = 0x40.toByte()
        out[7] = 0x00
        out[8] = 64.toByte()
        out[9] = PROTOCOL_UDP.toByte()
        System.arraycopy(srcAddr, 0, out, 12, 4)
        System.arraycopy(dstAddr, 0, out, 16, 4)
        val ipChecksum = onesComplementChecksum(out, 0, IPV4_MIN_HEADER)
        writeUInt16(out, 10, ipChecksum)

        writeUInt16(out, IPV4_MIN_HEADER, srcPort)
        writeUInt16(out, IPV4_MIN_HEADER + 2, dstPort)
        writeUInt16(out, IPV4_MIN_HEADER + 4, udpLength)
        writeUInt16(out, IPV4_MIN_HEADER + 6, 0)
        System.arraycopy(payload, 0, out, IPV4_MIN_HEADER + UDP_HEADER_SIZE, payload.size)

        val udpChecksum = computeTransportChecksum(
            ipVersion = 4,
            protocol = PROTOCOL_UDP,
            srcAddr = srcAddr,
            dstAddr = dstAddr,
            buffer = out,
            transportOffset = IPV4_MIN_HEADER,
            transportLength = udpLength,
        )
        writeUInt16(out, IPV4_MIN_HEADER + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)

        return out
    }

    fun buildIpv6UdpResponse(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
    ): ByteArray {
        val udpLength = UDP_HEADER_SIZE + payload.size
        val totalLength = IPV6_HEADER_SIZE + udpLength
        val out = ByteArray(totalLength)

        out[0] = 0x60.toByte()
        out[1] = 0x00
        out[2] = 0x00
        out[3] = 0x00
        writeUInt16(out, 4, udpLength)
        out[6] = PROTOCOL_UDP.toByte()
        out[7] = 64.toByte()
        System.arraycopy(srcAddr, 0, out, 8, 16)
        System.arraycopy(dstAddr, 0, out, 24, 16)

        writeUInt16(out, IPV6_HEADER_SIZE, srcPort)
        writeUInt16(out, IPV6_HEADER_SIZE + 2, dstPort)
        writeUInt16(out, IPV6_HEADER_SIZE + 4, udpLength)
        writeUInt16(out, IPV6_HEADER_SIZE + 6, 0)
        System.arraycopy(payload, 0, out, IPV6_HEADER_SIZE + UDP_HEADER_SIZE, payload.size)

        val udpChecksum = computeTransportChecksum(
            ipVersion = 6,
            protocol = PROTOCOL_UDP,
            srcAddr = srcAddr,
            dstAddr = dstAddr,
            buffer = out,
            transportOffset = IPV6_HEADER_SIZE,
            transportLength = udpLength,
        )
        writeUInt16(out, IPV6_HEADER_SIZE + 6, if (udpChecksum == 0) 0xFFFF else udpChecksum)

        return out
    }

    fun buildTcpPacket(
        ipVersion: Int,
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        sequenceNumber: Long,
        acknowledgmentNumber: Long,
        flags: Int,
        windowSize: Int = 65535,
        payload: ByteArray = ByteArray(0),
    ): ByteArray {
        return if (ipVersion == 6) {
            buildIpv6TcpPacket(
                srcAddr = srcAddr,
                dstAddr = dstAddr,
                srcPort = srcPort,
                dstPort = dstPort,
                sequenceNumber = sequenceNumber,
                acknowledgmentNumber = acknowledgmentNumber,
                flags = flags,
                windowSize = windowSize,
                payload = payload,
            )
        } else {
            buildIpv4TcpPacket(
                srcAddr = srcAddr,
                dstAddr = dstAddr,
                srcPort = srcPort,
                dstPort = dstPort,
                sequenceNumber = sequenceNumber,
                acknowledgmentNumber = acknowledgmentNumber,
                flags = flags,
                windowSize = windowSize,
                payload = payload,
            )
        }
    }

    fun buildIpv4TcpPacket(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        sequenceNumber: Long,
        acknowledgmentNumber: Long,
        flags: Int,
        windowSize: Int = 65535,
        payload: ByteArray = ByteArray(0),
    ): ByteArray {
        val tcpLength = TCP_MIN_HEADER_SIZE + payload.size
        val totalLength = IPV4_MIN_HEADER + tcpLength
        val out = ByteArray(totalLength)

        out[0] = 0x45.toByte()
        out[1] = 0x00
        writeUInt16(out, 2, totalLength)
        writeUInt16(out, 4, 0)
        out[6] = 0x40.toByte()
        out[7] = 0x00
        out[8] = 64.toByte()
        out[9] = PROTOCOL_TCP.toByte()
        System.arraycopy(srcAddr, 0, out, 12, 4)
        System.arraycopy(dstAddr, 0, out, 16, 4)
        writeUInt16(out, 10, onesComplementChecksum(out, 0, IPV4_MIN_HEADER))

        writeTcpHeaderAndPayload(
            out = out,
            tcpOffset = IPV4_MIN_HEADER,
            srcPort = srcPort,
            dstPort = dstPort,
            sequenceNumber = sequenceNumber,
            acknowledgmentNumber = acknowledgmentNumber,
            flags = flags,
            windowSize = windowSize,
            payload = payload,
        )

        val tcpChecksum = computeTransportChecksum(
            ipVersion = 4,
            protocol = PROTOCOL_TCP,
            srcAddr = srcAddr,
            dstAddr = dstAddr,
            buffer = out,
            transportOffset = IPV4_MIN_HEADER,
            transportLength = tcpLength,
        )
        writeUInt16(out, IPV4_MIN_HEADER + 16, tcpChecksum)
        return out
    }

    fun buildIpv6TcpPacket(
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        srcPort: Int,
        dstPort: Int,
        sequenceNumber: Long,
        acknowledgmentNumber: Long,
        flags: Int,
        windowSize: Int = 65535,
        payload: ByteArray = ByteArray(0),
    ): ByteArray {
        val tcpLength = TCP_MIN_HEADER_SIZE + payload.size
        val totalLength = IPV6_HEADER_SIZE + tcpLength
        val out = ByteArray(totalLength)

        out[0] = 0x60.toByte()
        out[1] = 0x00
        out[2] = 0x00
        out[3] = 0x00
        writeUInt16(out, 4, tcpLength)
        out[6] = PROTOCOL_TCP.toByte()
        out[7] = 64.toByte()
        System.arraycopy(srcAddr, 0, out, 8, 16)
        System.arraycopy(dstAddr, 0, out, 24, 16)

        writeTcpHeaderAndPayload(
            out = out,
            tcpOffset = IPV6_HEADER_SIZE,
            srcPort = srcPort,
            dstPort = dstPort,
            sequenceNumber = sequenceNumber,
            acknowledgmentNumber = acknowledgmentNumber,
            flags = flags,
            windowSize = windowSize,
            payload = payload,
        )

        val tcpChecksum = computeTransportChecksum(
            ipVersion = 6,
            protocol = PROTOCOL_TCP,
            srcAddr = srcAddr,
            dstAddr = dstAddr,
            buffer = out,
            transportOffset = IPV6_HEADER_SIZE,
            transportLength = tcpLength,
        )
        writeUInt16(out, IPV6_HEADER_SIZE + 16, tcpChecksum)
        return out
    }

    private fun writeTcpHeaderAndPayload(
        out: ByteArray,
        tcpOffset: Int,
        srcPort: Int,
        dstPort: Int,
        sequenceNumber: Long,
        acknowledgmentNumber: Long,
        flags: Int,
        windowSize: Int,
        payload: ByteArray,
    ) {
        writeUInt16(out, tcpOffset, srcPort)
        writeUInt16(out, tcpOffset + 2, dstPort)
        writeUInt32(out, tcpOffset + 4, sequenceNumber)
        writeUInt32(out, tcpOffset + 8, acknowledgmentNumber)
        out[tcpOffset + 12] = 0x50.toByte() // 5 * 4 = 20 byte TCP header
        out[tcpOffset + 13] = (flags and 0x3F).toByte()
        writeUInt16(out, tcpOffset + 14, windowSize.coerceIn(0, 65535))
        writeUInt16(out, tcpOffset + 16, 0) // Checksum placeholder
        writeUInt16(out, tcpOffset + 18, 0) // Urgent pointer
        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, out, tcpOffset + TCP_MIN_HEADER_SIZE, payload.size)
        }
    }

    /**
     * Checks whether a Cloudflare Family DNS response indicates a blocked domain
     * (QR=1, RCODE=NOERROR, and an Answer A=0.0.0.0 or AAAA=::)
     * without extracting, storing, or logging any domain names.
     */
    fun isBlockedDnsResponse(dnsResponse: ByteArray): Boolean {
        if (dnsResponse.size < 12) return false
        val flags = readUInt16(dnsResponse, 2)
        val isResponse = (flags and 0x8000) != 0
        val rcode = flags and 0x000F
        if (!isResponse || rcode != 0) return false

        val qdCount = readUInt16(dnsResponse, 4)
        val anCount = readUInt16(dnsResponse, 6)
        if (anCount == 0) return false

        var offset = 12
        for (q in 0 until qdCount) {
            offset = skipDnsName(dnsResponse, offset) ?: return false
            if (offset + 4 > dnsResponse.size) return false
            offset += 4
        }

        for (a in 0 until anCount) {
            offset = skipDnsName(dnsResponse, offset) ?: return false
            if (offset + 10 > dnsResponse.size) return false
            val rrType = readUInt16(dnsResponse, offset)
            val rdLength = readUInt16(dnsResponse, offset + 8)
            offset += 10
            if (offset + rdLength > dnsResponse.size) return false

            if (rrType == 1 && rdLength == 4) {
                if (dnsResponse[offset] == 0.toByte() &&
                    dnsResponse[offset + 1] == 0.toByte() &&
                    dnsResponse[offset + 2] == 0.toByte() &&
                    dnsResponse[offset + 3] == 0.toByte()
                ) {
                    return true
                }
            } else if (rrType == 28 && rdLength == 16) {
                var allZero = true
                for (i in 0 until 16) {
                    if (dnsResponse[offset + i] != 0.toByte()) {
                        allZero = false
                        break
                    }
                }
                if (allZero) return true
            }
            offset += rdLength
        }
        return false
    }

    private fun skipDnsName(data: ByteArray, startOffset: Int): Int? {
        var offset = startOffset
        var safety = 0
        while (offset < data.size && safety < 128) {
            safety++
            val len = data[offset].toInt() and 0xFF
            if (len == 0) return offset + 1
            if ((len and 0xC0) == 0xC0) {
                return if (offset + 2 <= data.size) offset + 2 else null
            }
            offset += 1 + len
        }
        return null
    }

    private fun computeTransportChecksum(
        ipVersion: Int,
        protocol: Int,
        srcAddr: ByteArray,
        dstAddr: ByteArray,
        buffer: ByteArray,
        transportOffset: Int,
        transportLength: Int,
    ): Int {
        var sum = 0L
        if (ipVersion == 6) {
            sum += sumWords(srcAddr, 0, 16)
            sum += sumWords(dstAddr, 0, 16)
            sum += (transportLength ushr 16).toLong()
            sum += (transportLength and 0xFFFF).toLong()
            sum += protocol.toLong()
        } else {
            sum += sumWords(srcAddr, 0, 4)
            sum += sumWords(dstAddr, 0, 4)
            sum += protocol.toLong()
            sum += transportLength.toLong()
        }
        sum += sumWords(buffer, transportOffset, transportLength)
        return foldChecksum(sum)
    }

    private fun onesComplementChecksum(data: ByteArray, offset: Int, length: Int): Int {
        return foldChecksum(sumWords(data, offset, length))
    }

    private fun sumWords(data: ByteArray, offset: Int, length: Int): Long {
        var sum = 0L
        var i = 0
        while (i + 1 < length) {
            val word = ((data[offset + i].toInt() and 0xFF) shl 8) or
                (data[offset + i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < length) {
            val word = (data[offset + i].toInt() and 0xFF) shl 8
            sum += word
        }
        return sum
    }

    private fun foldChecksum(initialSum: Long): Int {
        var sum = initialSum
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFF).toInt()
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun readUInt32(data: ByteArray, offset: Int): Long {
        return ((data[offset].toLong() and 0xFF) shl 24) or
            ((data[offset + 1].toLong() and 0xFF) shl 16) or
            ((data[offset + 2].toLong() and 0xFF) shl 8) or
            (data[offset + 3].toLong() and 0xFF)
    }

    private fun writeUInt16(data: ByteArray, offset: Int, value: Int) {
        data[offset] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeUInt32(data: ByteArray, offset: Int, value: Long) {
        data[offset] = ((value ushr 24) and 0xFF).toByte()
        data[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 3] = (value and 0xFF).toByte()
    }

    private val IPV6_EXT_HEADERS = setOf(
        0,  // Hop-by-Hop Options
        43, // Routing
        44, // Fragment
        60, // Destination Options
    )
}
