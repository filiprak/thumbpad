package com.thumbpad.desktop.net

import com.thumbpad.core.protocol.Protocol
import java.net.Inet4Address
import javax.jmdns.JmDNS
import javax.jmdns.ServiceInfo

/**
 * Advertises `_thumbpad._udp` on every LAN address so phones list this PC. The record holds only
 * public information (name, port, key id); the handshake proves who answers.
 */
class MdnsAdvertiser(private val name: String, private val port: Int, private val keyId: String) : AutoCloseable {
    private val instances = HashMap<Inet4Address, JmDNS>()

    /** (Re)registers on the current addresses; call again when the network changes. */
    @Synchronized
    fun refresh(addresses: List<Inet4Address>) {
        (instances.keys - addresses.toSet()).forEach { addr -> instances.remove(addr)?.let { runCatching { it.close() } } }
        for (addr in addresses - instances.keys) {
            runCatching {
                val jmdns = JmDNS.create(addr, LocalNetwork.hostName())
                jmdns.registerService(
                    ServiceInfo.create(
                        "${Protocol.SERVICE_TYPE}.local.",
                        name,
                        port,
                        0,
                        0,
                        mapOf(Protocol.TXT_ID to keyId, Protocol.TXT_VERSION to Protocol.VERSION.toString()),
                    )
                )
                instances[addr] = jmdns
            }
        }
    }

    @Synchronized
    override fun close() {
        instances.values.forEach { runCatching { it.unregisterAllServices(); it.close() } }
        instances.clear()
    }
}
