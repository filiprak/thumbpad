package com.thumbpad.android.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import com.thumbpad.core.protocol.Protocol
import java.net.Inet4Address
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A PC advertising Thumbpad on this network. Unauthenticated: only a hint where to connect. */
data class FoundPc(val serviceName: String, val keyId: String, val addresses: List<String>, val port: Int)

/** Lists Thumbpad PCs on the local network via mDNS / DNS-SD (Android's NsdManager). */
class NsdDiscovery(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val executor = Executors.newSingleThreadExecutor()

    private val _found = MutableStateFlow<Map<String, FoundPc>>(emptyMap()) // by serviceName
    val found: StateFlow<Map<String, FoundPc>> = _found.asStateFlow()

    private var listener: NsdManager.DiscoveryListener? = null
    private val infoCallbacks = HashMap<String, NsdManager.ServiceInfoCallback>()
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    @Synchronized
    fun start() {
        if (listener != null) return
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Log.w(TAG, "discovery failed: $errorCode")
                synchronized(this@NsdDiscovery) { listener = null }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) = resolve(info)
            override fun onServiceLost(info: NsdServiceInfo) {
                _found.update { it - info.serviceName }
                synchronized(this@NsdDiscovery) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        infoCallbacks.remove(info.serviceName)?.let { runCatching { nsd.unregisterServiceInfoCallback(it) } }
                    }
                }
            }
        }
        listener = l
        runCatching { nsd.discoverServices(Protocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
            .onFailure { listener = null }
    }

    @Synchronized
    fun stop() {
        listener?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        listener = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            infoCallbacks.values.forEach { runCatching { nsd.unregisterServiceInfoCallback(it) } }
        }
        infoCallbacks.clear()
        resolveQueue.clear()
        _found.value = emptyMap()
    }

    private fun resolve(info: NsdServiceInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            synchronized(this) {
                if (infoCallbacks.containsKey(info.serviceName)) return
                val cb = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {}
                    override fun onServiceUpdated(updated: NsdServiceInfo) =
                        publish(updated, updated.hostAddresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress })
                    override fun onServiceLost() {
                        _found.update { it - info.serviceName }
                    }
                    override fun onServiceInfoCallbackUnregistered() {}
                }
                infoCallbacks[info.serviceName] = cb
                runCatching { nsd.registerServiceInfoCallback(info, executor, cb) }
            }
        } else {
            synchronized(this) { resolveQueue += info }
            resolveNext()
        }
    }

    // Before Android 14 only one resolve may run at a time
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val info = synchronized(this) {
            if (resolving) return
            resolveQueue.removeFirstOrNull()?.also { resolving = true } ?: return
        }
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = done()
            override fun onServiceResolved(resolved: NsdServiceInfo) {
                val host = resolved.host
                publish(resolved, listOfNotNull((host as? Inet4Address)?.hostAddress))
                done()
            }

            private fun done() {
                synchronized(this@NsdDiscovery) { resolving = false }
                resolveNext()
            }
        })
    }

    private fun publish(info: NsdServiceInfo, addresses: List<String>) {
        val attrs = info.attributes
        val id = attrs[Protocol.TXT_ID]?.toString(Charsets.UTF_8) ?: return
        val version = attrs[Protocol.TXT_VERSION]?.toString(Charsets.UTF_8)?.toIntOrNull()
        if (version != Protocol.VERSION || addresses.isEmpty()) return
        _found.update { it + (info.serviceName to FoundPc(info.serviceName, id, addresses, info.port)) }
    }

    private companion object {
        const val TAG = "NsdDiscovery"
    }
}
