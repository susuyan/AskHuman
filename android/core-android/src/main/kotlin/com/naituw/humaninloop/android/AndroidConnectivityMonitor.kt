package com.naituw.humaninloop.android

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Primary active transport classification of the device's default network path.
 */
enum class NetworkTransport(val tag: String) {
    WIFI("wifi"),
    CELLULAR("cell"),
    ETHERNET("eth"),
    VPN("vpn"),
    OTHER("other"),
    NONE("none"),
}

/**
 * Snapshot of the system default network path.
 *
 * [generation] increments whenever [isConnected] or [interfaceFingerprint] changes so the
 * transport/session layer can wake reconnect backoff or probe a half-open socket immediately.
 */
data class NetworkAvailability(
    val isConnected: Boolean = false,
    val isValidated: Boolean = false,
    val isMetered: Boolean = false,
    val transport: NetworkTransport = NetworkTransport.NONE,
    val transports: Set<NetworkTransport> = emptySet(),
    val interfaceFingerprint: String = "none",
    val generation: Long = 0L,
)

/**
 * Pure state-transition evaluator mapping Android [NetworkCapabilities] into [NetworkAvailability].
 */
object ConnectivityEvaluator {
    fun linkFingerprint(
        interfaceName: String?,
        routes: List<String>,
        dnsServers: List<String>,
        addresses: List<String>,
    ): String {
        // Route and address order is immaterial. DNS priority is significant.
        val hash = listOf(routes.sorted(), dnsServers, addresses.sorted()).hashCode()
        return "${interfaceName.orEmpty()}:${hash.toUInt().toString(16)}"
    }

    fun evaluate(
        capabilities: NetworkCapabilities?,
        networkId: String?,
        previous: NetworkAvailability,
        linkProperties: LinkProperties? = null,
    ): NetworkAvailability {
        if (capabilities == null) {
            return transition(
                previous = previous,
                isConnected = false,
                isValidated = false,
                isMetered = false,
                transports = emptySet(),
                networkId = null,
            )
        }
        val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val isMetered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        val transports = linkedSetOf<NetworkTransport>()
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transports += NetworkTransport.WIFI
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) transports += NetworkTransport.CELLULAR
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transports += NetworkTransport.ETHERNET
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transports += NetworkTransport.VPN
        if (transports.isEmpty() && hasInternet) transports += NetworkTransport.OTHER

        return transition(
            previous = previous,
            isConnected = hasInternet,
            isValidated = hasInternet && isValidated,
            isMetered = isMetered,
            transports = transports,
            networkId = networkId,
            linkFingerprint = linkProperties?.let { link ->
                linkFingerprint(
                    link.interfaceName,
                    link.routes.map { it.toString() },
                    link.dnsServers.map { it.hostAddress.orEmpty() },
                    link.linkAddresses.map { it.toString() },
                )
            },
        )
    }

    fun transition(
        previous: NetworkAvailability,
        isConnected: Boolean,
        isValidated: Boolean,
        isMetered: Boolean,
        transports: Set<NetworkTransport>,
        networkId: String?,
        linkFingerprint: String? = null,
    ): NetworkAvailability {
        val primary = when {
            !isConnected -> NetworkTransport.NONE
            NetworkTransport.ETHERNET in transports -> NetworkTransport.ETHERNET
            NetworkTransport.WIFI in transports -> NetworkTransport.WIFI
            NetworkTransport.CELLULAR in transports -> NetworkTransport.CELLULAR
            NetworkTransport.VPN in transports -> NetworkTransport.VPN
            transports.isNotEmpty() -> transports.first()
            else -> NetworkTransport.OTHER
        }

        val sortedTags = if (transports.isEmpty()) "none" else transports.map { it.tag }.sorted().joinToString(",")
        val fingerprint = buildString {
            append(sortedTags)
            append("|m=")
            append(if (isMetered) 1 else 0)
            append("|v=")
            append(if (isValidated) 1 else 0)
            if (!networkId.isNullOrBlank()) {
                append("|n=")
                append(networkId)
            }
            if (linkFingerprint != null) append("|link=").append(linkFingerprint)
        }

        val changed = previous.isConnected != isConnected || previous.interfaceFingerprint != fingerprint
        return NetworkAvailability(
            isConnected = isConnected,
            isValidated = isValidated,
            isMetered = isMetered,
            transport = primary,
            transports = transports,
            interfaceFingerprint = fingerprint,
            generation = if (changed) previous.generation + 1L else previous.generation,
        )
    }
}

/**
 * Observes Android default network changes via [ConnectivityManager.NetworkCallback] and publishes
 * updates to [availability] (mirroring iOS `NetworkPathWatcher`).
 */
class AndroidConnectivityMonitor(
    context: Context,
) {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val lock = Any()
    private var registered: Boolean = false
    private var activeNetwork: Network? = null

    private val _availability = MutableStateFlow(NetworkAvailability())
    val availability: StateFlow<NetworkAvailability> = _availability.asStateFlow()

    private var capabilities: NetworkCapabilities? = null
    private var activeLinkProperties: LinkProperties? = null

    private val callback = object : ConnectivityManager.NetworkCallback() {
        // API 26+ supplies capabilities and link properties immediately after onAvailable.
        // Keep both snapshots for the same network. Synchronous reads here can be stale.
        override fun onAvailable(network: Network) {
            synchronized(lock) {
                if (!registered || activeNetwork == network) return
                activeNetwork = network
                capabilities = null
                activeLinkProperties = null
            }
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            synchronized(lock) {
                if (activeNetwork != network) return
                capabilities = networkCapabilities
                if (activeLinkProperties != null) publish()
            }
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            synchronized(lock) {
                if (activeNetwork != network) return
                activeLinkProperties = linkProperties
                if (capabilities != null) publish()
            }
        }

        override fun onLost(network: Network) {
            synchronized(lock) {
                if (activeNetwork == network) clearNetwork()
            }
        }

        override fun onUnavailable() {
            synchronized(lock) { clearNetwork() }
        }
    }

    private fun clearNetwork() {
        activeNetwork = null
        capabilities = null
        activeLinkProperties = null
        publish()
    }

    private fun publish() {
        _availability.value = ConnectivityEvaluator.evaluate(
            capabilities = capabilities,
            networkId = activeNetwork?.networkHandle?.toString(),
            previous = _availability.value,
            linkProperties = activeLinkProperties,
        )
    }

    fun start() {
        val cm = connectivityManager ?: return
        synchronized(lock) {
            if (registered) return
            registered = true
        }
        try {
            val current = cm.activeNetwork
            synchronized(lock) {
                activeNetwork = current
                capabilities = current?.let(cm::getNetworkCapabilities)
                activeLinkProperties = current?.let(cm::getLinkProperties)
                publish()
            }
            cm.registerDefaultNetworkCallback(callback)
        } catch (error: RuntimeException) {
            synchronized(lock) { registered = false }
            throw error
        }
    }

    fun stop() {
        val cm = connectivityManager ?: return
        synchronized(lock) {
            if (!registered) return
            registered = false
            clearNetwork()
        }
        cm.unregisterNetworkCallback(callback)
    }
}
