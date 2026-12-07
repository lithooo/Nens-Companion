package com.mynotch.companion

import android.content.Context
import android.util.Log
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.Locale

/**
 * IEEE 802.3 Wake-on-LAN (Magic Packet) sender.
 *
 * Broadcasts the standard 102-byte Magic Packet (`6 x 0xFF` followed by 16 repetitions of
 * the 6-byte target MAC address) across all local IPv4 subnet broadcast addresses as well
 * as limited broadcast `255.255.255.255` on UDP ports 9 and 7.
 */
object WakeOnLanHelper {
    private const val TAG = "WakeOnLanHelper"
    private val PORTS = intArrayOf(9, 7)

    /** Normalizes any valid 12-hex MAC (`aa:bb:cc:dd:ee:ff` / `AA-BB-CC-DD-EE-FF`) to `AA:BB:CC:DD:EE:FF`. */
    fun normalizeMac(raw: String?): String? {
        val bytes = parseMacBytes(raw) ?: return null
        return bytes.joinToString(":") { b ->
            String.format(Locale.US, "%02X", b.toInt() and 0xFF)
        }
    }

    /** Parses a MAC string into 6 raw bytes, or returns null if invalid or all-zero. */
    fun parseMacBytes(raw: String?): ByteArray? {
        if (raw.isNullOrBlank()) return null
        val hex = raw.trim().replace(":", "").replace("-", "").replace(".", "")
        if (hex.length != 12) return null
        val out = ByteArray(6)
        var nonZero = false
        for (i in 0 until 6) {
            val byteVal = hex.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            if (byteVal != 0) nonZero = true
            out[i] = byteVal.toByte()
        }
        return if (nonZero) out else null
    }

    /** Builds a 102-byte Wake-on-LAN Magic Packet (`6 * 0xFF + 16 * mac`). */
    fun buildMagicPacket(macBytes: ByteArray): ByteArray {
        require(macBytes.size == 6) { "MAC address must be 6 bytes" }
        val packet = ByteArray(6 + 16 * 6)
        for (i in 0 until 6) {
            packet[i] = 0xFF.toByte()
        }
        for (rep in 0 until 16) {
            System.arraycopy(macBytes, 0, packet, 6 + rep * 6, 6)
        }
        return packet
    }

    /**
     * Sends 3 rapid UDP Magic Packet bursts (80ms apart) across local subnet broadcasts and
     * `255.255.255.255` on UDP ports 9 and 7. Safe to call on a background/IO thread.
     */
    fun sendMagicPacket(macAddress: String): Result<Int> = runCatching {
        val macBytes = parseMacBytes(macAddress)
            ?: error("No valid PC MAC address saved yet. Connect once on Wi-Fi first.")
        val payload = buildMagicPacket(macBytes)
        val targets = LinkedHashSet<InetAddress>().apply {
            addAll(NetworkHelper.lanBroadcastAddresses())
            add(InetAddress.getByName("255.255.255.255"))
        }
        var sentCount = 0
        DatagramSocket().use { sock ->
            sock.broadcast = true
            for (burst in 0 until 3) {
                for (addr in targets) {
                    for (port in PORTS) {
                        runCatching {
                            sock.send(DatagramPacket(payload, payload.size, addr, port))
                            sentCount++
                        }.onFailure { err ->
                            Log.w(TAG, "WoL send failed to ${addr.hostAddress}:$port", err)
                        }
                    }
                }
                if (burst < 2) {
                    Thread.sleep(80L)
                }
            }
        }
        if (sentCount == 0) {
            error("Unable to broadcast Wake-on-LAN packet on current network")
        }
        Log.i(TAG, "Sent $sentCount Wake-on-LAN Magic Packets for ${normalizeMac(macAddress)}")
        sentCount
    }
}
