package com.thumbpad.desktop.net

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/** This PC's LAN identity: its name and the IPv4 addresses phones can reach. */
object LocalNetwork {
    private val VIRTUAL = Regex("^(docker|br-|veth|virbr|vmnet|vboxnet|lxc|lxd|tailscale|zt|tun|tap|wg)", RegexOption.IGNORE_CASE)

    fun hostName(): String =
        System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
            ?: runCatching { InetAddress.getLocalHost().hostName }.getOrNull()?.substringBefore('.')
            ?: "PC"

    /** Private IPv4 addresses of physical-looking interfaces, Wi-Fi/Ethernet first. */
    fun addresses(): List<Inet4Address> = runCatching {
        NetworkInterface.networkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !VIRTUAL.containsMatchIn(it.name) }
            .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress } }
    }.getOrDefault(emptyList())
}
