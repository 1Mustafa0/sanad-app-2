package com.example.vpn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class DnsPacketProcessorTest {

    @Test
    fun `parses IPv4 UDP DNS query to 1_1_1_3 and builds swapped response`() {
        val srcIp = byteArrayOf(10, 120, 0, 1)
        val dstIp = InetAddress.getByName("1.1.1.3").address
        val fakeDnsQuery = ByteArray(24) { index -> (index + 1).toByte() }

        val requestPacket = DnsPacketProcessor.buildIpv4UdpResponse(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 54321,
            dstPort = 53,
            payload = fakeDnsQuery,
        )

        val parsed = DnsPacketProcessor.parseUdpDnsPacket(requestPacket)
        assertNotNull(parsed)
        assertEquals(4, parsed!!.ipVersion)
        assertEquals(54321, parsed.sourcePort)
        assertEquals(53, parsed.destinationPort)
        assertArrayEquals(srcIp, parsed.sourceAddress)
        assertArrayEquals(dstIp, parsed.destinationAddress)
        assertArrayEquals(fakeDnsQuery, parsed.dnsPayload)

        val responsePacket = DnsPacketProcessor.buildResponsePacket(parsed, fakeDnsQuery)
        assertArrayEquals(dstIp, responsePacket.copyOfRange(12, 16))
        assertArrayEquals(srcIp, responsePacket.copyOfRange(16, 20))
        val respSrcPort = ((responsePacket[20].toInt() and 0xFF) shl 8) or (responsePacket[21].toInt() and 0xFF)
        val respDstPort = ((responsePacket[22].toInt() and 0xFF) shl 8) or (responsePacket[23].toInt() and 0xFF)
        assertEquals(53, respSrcPort)
        assertEquals(54321, respDstPort)
    }

    @Test
    fun `parses IPv6 UDP DNS query to Cloudflare IPv6 Family DNS and builds swapped response`() {
        val srcIp = InetAddress.getByName("fd00:10:120::1").address
        val dstIp = InetAddress.getByName("2606:4700:4700::1113").address
        val fakeDnsQuery = ByteArray(20) { index -> (index + 10).toByte() }

        val requestPacket = DnsPacketProcessor.buildIpv6UdpResponse(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 49152,
            dstPort = 53,
            payload = fakeDnsQuery,
        )

        val parsed = DnsPacketProcessor.parseUdpDnsPacket(requestPacket)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.ipVersion)
        assertEquals(49152, parsed.sourcePort)
        assertEquals(53, parsed.destinationPort)
        assertArrayEquals(srcIp, parsed.sourceAddress)
        assertArrayEquals(dstIp, parsed.destinationAddress)

        val responsePacket = DnsPacketProcessor.buildResponsePacket(parsed, fakeDnsQuery)
        assertArrayEquals(dstIp, responsePacket.copyOfRange(8, 24))
        assertArrayEquals(srcIp, responsePacket.copyOfRange(24, 40))
    }

    @Test
    fun `parses and builds IPv4 TCP port 53 packets for SYN and DNS payload`() {
        val srcIp = byteArrayOf(10, 120, 0, 1)
        val dstIp = InetAddress.getByName("1.1.1.3").address
        val tcpDnsFrame = byteArrayOf(0x00, 0x0C) + ByteArray(12) { 0x2A }

        val synPacket = DnsPacketProcessor.buildIpv4TcpPacket(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 45000,
            dstPort = 53,
            sequenceNumber = 1000L,
            acknowledgmentNumber = 0L,
            flags = DnsPacketProcessor.TCP_FLAG_SYN,
        )
        val parsedSyn = DnsPacketProcessor.parseTcpDnsPacket(synPacket)
        assertNotNull(parsedSyn)
        assertTrue(parsedSyn!!.isSyn)
        assertFalse(parsedSyn.isAck)
        assertEquals(1000L, parsedSyn.sequenceNumber)
        assertEquals(0, parsedSyn.payload.size)
        assertNull(DnsPacketProcessor.parseUdpDnsPacket(synPacket))

        val dataPacket = DnsPacketProcessor.buildIpv4TcpPacket(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 45000,
            dstPort = 53,
            sequenceNumber = 1001L,
            acknowledgmentNumber = 5000L,
            flags = DnsPacketProcessor.TCP_FLAG_PSH or DnsPacketProcessor.TCP_FLAG_ACK,
            payload = tcpDnsFrame,
        )
        val parsedData = DnsPacketProcessor.parseTcpDnsPacket(dataPacket)
        assertNotNull(parsedData)
        assertTrue(parsedData!!.isAck)
        assertEquals(1001L, parsedData.sequenceNumber)
        assertEquals(5000L, parsedData.acknowledgmentNumber)
        assertArrayEquals(tcpDnsFrame, parsedData.payload)
    }

    @Test
    fun `parses and builds IPv6 TCP port 53 packets`() {
        val srcIp = InetAddress.getByName("fd00:10:120::1").address
        val dstIp = InetAddress.getByName("2606:4700:4700::1003").address
        val payload = byteArrayOf(0x00, 0x0E) + ByteArray(14) { 0x55 }

        val tcpV6 = DnsPacketProcessor.buildIpv6TcpPacket(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 51000,
            dstPort = 53,
            sequenceNumber = 0xAABBCCDDL,
            acknowledgmentNumber = 0x11223344L,
            flags = DnsPacketProcessor.TCP_FLAG_PSH or DnsPacketProcessor.TCP_FLAG_ACK,
            payload = payload,
        )
        val parsed = DnsPacketProcessor.parseTcpDnsPacket(tcpV6)
        assertNotNull(parsed)
        assertEquals(6, parsed!!.ipVersion)
        assertEquals(51000, parsed.sourcePort)
        assertEquals(53, parsed.destinationPort)
        assertEquals(0xAABBCCDDL, parsed.sequenceNumber)
        assertEquals(0x11223344L, parsed.acknowledgmentNumber)
        assertArrayEquals(payload, parsed.payload)
    }

    @Test
    fun `ignores non-DNS port traffic`() {
        val srcIp = byteArrayOf(10, 120, 0, 1)
        val dstIp = byteArrayOf(1, 1, 1, 3)
        val nonDnsUdp = DnsPacketProcessor.buildIpv4UdpResponse(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 50000,
            dstPort = 443,
            payload = ByteArray(20),
        )
        assertNull(DnsPacketProcessor.parseUdpDnsPacket(nonDnsUdp))

        val nonDnsTcp = DnsPacketProcessor.buildIpv4TcpPacket(
            srcAddr = srcIp,
            dstAddr = dstIp,
            srcPort = 50000,
            dstPort = 443,
            sequenceNumber = 1L,
            acknowledgmentNumber = 0L,
            flags = DnsPacketProcessor.TCP_FLAG_SYN,
        )
        assertNull(DnsPacketProcessor.parseTcpDnsPacket(nonDnsTcp))
    }

    @Test
    fun `detects 0_0_0_0 and IPv6 unspecified blocked answers strictly while rejecting NXDOMAIN and queries`() {
        // Minimal DNS response: 1 question (a.b), 1 A answer pointing to 0.0.0.0
        val blockedIpv4Dns = byteArrayOf(
            0x12, 0x34, // ID
            0x81.toByte(), 0x80.toByte(), // QR=1, RCODE=0
            0x00, 0x01, // QDCOUNT = 1
            0x00, 0x01, // ANCOUNT = 1
            0x00, 0x00, 0x00, 0x00,
            0x01, 'a'.code.toByte(), 0x01, 'b'.code.toByte(), 0x00, // QNAME
            0x00, 0x01, 0x00, 0x01, // QTYPE=A, QCLASS=IN
            0xC0.toByte(), 0x0C, // Pointer to QNAME
            0x00, 0x01, 0x00, 0x01, // TYPE=A, CLASS=IN
            0x00, 0x00, 0x00, 0x3C, // TTL=60
            0x00, 0x04, // RDLENGTH=4
            0x00, 0x00, 0x00, 0x00, // 0.0.0.0
        )
        assertTrue(DnsPacketProcessor.isBlockedDnsResponse(blockedIpv4Dns))

        // IPv6 AAAA = ::
        val blockedIpv6Dns = byteArrayOf(
            0x12, 0x35,
            0x81.toByte(), 0x80.toByte(),
            0x00, 0x01,
            0x00, 0x01,
            0x00, 0x00, 0x00, 0x00,
            0x01, 'a'.code.toByte(), 0x01, 'b'.code.toByte(), 0x00,
            0x00, 0x1C, 0x00, 0x01, // QTYPE=AAAA
            0xC0.toByte(), 0x0C,
            0x00, 0x1C, 0x00, 0x01, // TYPE=AAAA
            0x00, 0x00, 0x00, 0x3C,
            0x00, 0x10, // RDLENGTH=16
        ) + ByteArray(16) { 0 }
        assertTrue(DnsPacketProcessor.isBlockedDnsResponse(blockedIpv6Dns))

        // Normal A record -> NOT blocked
        val allowedDns = blockedIpv4Dns.copyOf()
        allowedDns[allowedDns.size - 4] = 93
        allowedDns[allowedDns.size - 3] = 184.toByte()
        allowedDns[allowedDns.size - 2] = 216.toByte()
        allowedDns[allowedDns.size - 1] = 34
        assertFalse(DnsPacketProcessor.isBlockedDnsResponse(allowedDns))

        // NXDOMAIN (RCODE = 3) -> NOT counted as blocked
        val nxdomain = blockedIpv4Dns.copyOf()
        nxdomain[3] = 0x83.toByte()
        assertFalse(DnsPacketProcessor.isBlockedDnsResponse(nxdomain))

        // Query packet (QR = 0) -> NOT counted as blocked
        val queryPkt = blockedIpv4Dns.copyOf()
        queryPkt[2] = 0x01
        assertFalse(DnsPacketProcessor.isBlockedDnsResponse(queryPkt))
    }
}
