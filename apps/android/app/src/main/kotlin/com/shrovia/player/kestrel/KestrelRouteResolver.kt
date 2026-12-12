package com.shrovia.player.kestrel

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.shrovia.player.playback.NetworkSpeedometer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

enum class RouteKind(val label: String) {
    LAN("Home LAN"),
    TAILSCALE("Tailscale"),
    LOCAL("Localhost"),
    EMULATOR("Emulator Host"),
    CUSTOM("Custom")
}

data class RouteProbeResult(
    val endpoint: String,
    val routeKind: RouteKind,
    val rttMs: Long?,
    val reachable: Boolean,
    val isActive: Boolean
)

data class ActiveRouteSnapshot(
    val endpoint: String = KestrelPlugin.DEFAULT_ENDPOINT,
    val routeKind: RouteKind = RouteKind.TAILSCALE,
    val rttMs: Long = 0L,
    val serverId: String? = null,
    val libraryVersion: Long? = null,
    val discoveredNsdEndpoint: String? = null
)

/**
 * Automatic multi-route resolver for Kestrel:
 * - Probes mDNS (`MX.local`), NSD `_kestrel._tcp` (2.5s scoped `MulticastLock` fallback),
 *   saved LAN bookmark, Tailscale MagicDNS (`kestrel-server.tailedf685.ts.net`), and fallback IP.
 * - Verifies `serverId` when pinned so foreign LAN hosts on port 8484 are never promoted.
 * - Automatically re-races routes when `ConnectivityManager` sees a network change.
 */
class KestrelRouteResolver(
    private val context: Context?,
    private val httpClient: OkHttpClient,
    private val readSetting: suspend (String) -> String?,
    private val writeSetting: suspend (String, String) -> Unit,
    private val onRouteChanged: (() -> Unit)? = null,
    private val onDefaultNetworkChanged: (() -> Unit)? = null,
    private val onRouteRecovered: (() -> Unit)? = null,
    private val onConnectivityEvent: (() -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val probeMutex = Mutex()

    @Volatile
    var isScreenInteractive: Boolean = true

    @Volatile
    private var activeEndpoint: String? = null

    @Volatile
    private var lastKnownGoodEndpoint: String? = null

    @Volatile
    private var pinnedServerId: String? = null

    @Volatile
    private var discoveredNsdEndpoint: String? = null

    @Volatile
    private var lastFailedEndpoint: String? = null

    @Volatile
    private var lastFailedAtMs: Long = 0L

    @Volatile
    private var lastDefaultNetHandle: Long? = null

    @Volatile
    private var lastTransportTag: String? = null

    private var networkReprobeJob: Job? = null
    private var asyncProbeJob: Job? = null

    private val _snapshot = MutableStateFlow(ActiveRouteSnapshot())
    val snapshot: StateFlow<ActiveRouteSnapshot> = _snapshot.asStateFlow()

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var vpnNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        registerConnectivityObserver()
    }

    fun hasActiveEndpoint(): Boolean = !activeEndpoint.isNullOrBlank()

    fun invalidateEndpoint(failedUrlOrEndpoint: String? = null) {
        val failedBase = failedUrlOrEndpoint
            ?.takeIf { it.isNotBlank() }
            ?.let { raw ->
                val schemeEnd = raw.indexOf("://")
                if (schemeEnd >= 0) {
                    val slashIdx = raw.indexOf('/', schemeEnd + 3)
                    val base = if (slashIdx > 0) raw.substring(0, slashIdx) else raw
                    KestrelPlugin.cleanEndpoint(base)
                } else {
                    KestrelPlugin.cleanEndpoint(raw)
                }
            }
        val current = activeEndpoint
        if (failedBase == null || current == null || current == failedBase) {
            if (failedBase != null) {
                lastFailedEndpoint = failedBase
                lastFailedAtMs = System.currentTimeMillis()
            } else if (current != null) {
                lastFailedEndpoint = current
                lastFailedAtMs = System.currentTimeMillis()
            }
            if (current != null) {
                lastKnownGoodEndpoint = current
            }
            activeEndpoint = null
        }
    }

    fun currentEndpointOrFallback(fallback: String?): String {
        return activeEndpoint?.takeIf { it.isNotBlank() }
            ?: lastKnownGoodEndpoint?.takeIf { it.isNotBlank() }
            ?: fallback?.takeIf { it.isNotBlank() }?.let(KestrelPlugin::cleanEndpoint)
            ?: KestrelPlugin.DEFAULT_ENDPOINT
    }

    fun triggerAsyncReprobe(reason: String = "async") {
        if (asyncProbeJob?.isActive == true) return
        asyncProbeJob = scope.launch {
            val winner = resolveFastestEndpoint(forceReprobe = true)
            if (!winner.isNullOrBlank()) {
                Log.d("KestrelRoute", "Async reprobe ($reason) selected $winner")
                onRouteRecovered?.invoke()
            }
        }
    }

    fun classifyRouteKind(endpoint: String): RouteKind {
        val clean = endpoint.lowercase()
        return when {
            clean.contains("10.0.2.2") -> RouteKind.EMULATOR
            clean.contains("127.0.0.1") || clean.contains("localhost") -> RouteKind.LOCAL
            clean.contains(".ts.net") || clean.contains("://100.") -> RouteKind.TAILSCALE
            clean.contains(".local") ||
                clean.contains("://192.168.") ||
                clean.contains("://10.") ||
                clean.contains("://172.") -> RouteKind.LAN
            else -> RouteKind.CUSTOM
        }
    }

    suspend fun resolveFastestEndpoint(forceReprobe: Boolean = false): String? = withContext(Dispatchers.IO) {
        probeMutex.withLock {
            val storedServerId = pinnedServerId
                ?: readSetting(KestrelKeys.KESTREL_SERVER_ID_KEY)?.trim()?.takeIf { it.isNotBlank() }
                    ?.also { pinnedServerId = it }

            if (!forceReprobe) {
                activeEndpoint?.takeIf { it.isNotBlank() }?.let { cached ->
                    val ping = KestrelPlugin.pingEndpoint(httpClient, cached, storedServerId, 1_400L)
                    if (ping != null) {
                        recordWinner(ping, storedServerId)
                        return@withLock ping.endpoint
                    }
                    // Cached endpoint failed fast ping — clear it so we race cleanly below.
                    activeEndpoint = null
                }
            }

            val candidates = buildCandidateSet(skipLanOnCellular = true)
            var winner = raceCandidates(candidates, storedServerId)

            // If LAN routes missed (e.g. host DHCP shifted and Android <= 11 didn't resolve MX.local),
            // run NSD discovery only when interactive and on unmetered Wi-Fi (screen-off APF drops multicast).
            if (winner == null || classifyRouteKind(winner.endpoint) == RouteKind.TAILSCALE) {
                if (isScreenInteractive && isOnUnmeteredWifi()) {
                    val nsdUrl = discoverKestrelViaNsd()
                    if (!nsdUrl.isNullOrBlank() && nsdUrl !in candidates) {
                        discoveredNsdEndpoint = nsdUrl
                        val nsdPing = KestrelPlugin.pingEndpoint(httpClient, nsdUrl, storedServerId, 1_400L)
                        if (nsdPing != null && (winner == null || nsdPing.rttMs < winner.rttMs)) {
                            winner = nsdPing
                        }
                    }
                }
            }

            if (winner != null) {
                val previous = activeEndpoint
                recordWinner(winner, storedServerId)
                if (previous != null && previous != winner.endpoint) {
                    NetworkSpeedometer.resetForEndpointChange()
                    onRouteChanged?.invoke()
                }
                winner.endpoint
            } else {
                null
            }
        }
    }

    private suspend fun buildCandidateSet(skipLanOnCellular: Boolean = false): List<String> {
        val set = linkedSetOf<String>()
        val isCellularOnly = skipLanOnCellular && isStrictlyCellular() && !isProbablyEmulator()
        if (!isCellularOnly) {
            readSetting(KestrelKeys.KESTREL_LAN_BOOKMARK_KEY)?.trim()?.takeIf { it.isNotBlank() }?.let {
                set.add(KestrelPlugin.cleanEndpoint(it))
            }
            discoveredNsdEndpoint?.let(set::add)
            set.add(KestrelPlugin.LAN_MDNS_ENDPOINT)
            set.add(KestrelPlugin.LAN_MDNS_ALT_ENDPOINT)
        }
        readSetting(KestrelKeys.KESTREL_ENDPOINT_KEY)?.trim()?.takeIf { it.isNotBlank() }?.let {
            val clean = KestrelPlugin.cleanEndpoint(it)
            // Ignore dead stale 192.168.1.58 defaults so they don't pollute LAN probing forever.
            if (!clean.contains("192.168.1.58") && !clean.contains("192.168.1.144")) {
                if (!isCellularOnly || classifyRouteKind(clean) != RouteKind.LAN) {
                    set.add(clean)
                }
            }
        }
        readSetting(KestrelKeys.KESTREL_TAILSCALE_SHORTCUT_KEY)?.trim()?.takeIf { it.isNotBlank() }?.let {
            set.add(KestrelPlugin.cleanEndpoint(it))
        }
        set.add(KestrelPlugin.DEFAULT_ENDPOINT)
        set.add(KestrelPlugin.FALLBACK_TAILSCALE_ENDPOINT)
        if (isProbablyEmulator()) {
            set.add(KestrelPlugin.EMULATOR_ENDPOINT)
            set.add(KestrelPlugin.LOOPBACK_ENDPOINT)
        }
        return set.toList()
    }

    /**
     * Bounded, cancellation-aware parallel race across [candidates]: never stalls on hung
     * OS `.local` DNS lookups — waits at most 1.6s total and cancels cleanly on coroutine abort.
     */
    private suspend fun raceCandidates(
        candidates: List<String>,
        expectedServerId: String?
    ): KestrelPlugin.KestrelPingResult? {
        if (candidates.isEmpty()) return null
        val results = ConcurrentLinkedQueue<KestrelPlugin.KestrelPingResult>()
        withTimeoutOrNull(1_600L) {
            coroutineScope {
                candidates.map { ep ->
                    async(Dispatchers.IO) {
                        val ping = KestrelPlugin.pingEndpoint(httpClient, ep, expectedServerId, 1_400L)
                        if (ping != null) results.add(ping)
                    }
                }.awaitAll()
            }
        }
        val collected = results.toList()
        if (collected.isEmpty()) return null
        val recentlyFailed = lastFailedEndpoint?.takeIf {
            System.currentTimeMillis() - lastFailedAtMs < 8_000L
        }
        // Prefer low-RTT LAN/Local routes slightly when latency is nearly tied with Tailscale,
        // while penalizing an endpoint that just threw an upstream IO error.
        return collected.minByOrNull { ping ->
            val kind = classifyRouteKind(ping.endpoint)
            val tailscalePenalty = if (kind == RouteKind.TAILSCALE) 12L else 0L
            val failedPenalty = if (recentlyFailed != null && ping.endpoint == recentlyFailed) 5_000L else 0L
            ping.rttMs + tailscalePenalty + failedPenalty
        }
    }

    private suspend fun recordWinner(
        ping: KestrelPlugin.KestrelPingResult,
        knownServerId: String?
    ) {
        activeEndpoint = ping.endpoint
        lastKnownGoodEndpoint = ping.endpoint
        KestrelPlugin.lastResolvedEndpoint = ping.endpoint
        if (!ping.serverId.isNullOrBlank() && knownServerId.isNullOrBlank()) {
            pinnedServerId = ping.serverId
            writeSetting(KestrelKeys.KESTREL_SERVER_ID_KEY, ping.serverId)
        }
        val kind = classifyRouteKind(ping.endpoint)
        if (kind == RouteKind.LAN) {
            writeSetting(KestrelKeys.KESTREL_LAN_BOOKMARK_KEY, ping.endpoint)
        }
        NetworkSpeedometer.recordRtt(ping.rttMs)
        _snapshot.value = ActiveRouteSnapshot(
            endpoint = ping.endpoint,
            routeKind = kind,
            rttMs = ping.rttMs,
            serverId = ping.serverId ?: knownServerId,
            libraryVersion = ping.libraryVersion,
            discoveredNsdEndpoint = discoveredNsdEndpoint
        )
    }

    suspend fun probeAllRoutes(): List<RouteProbeResult> = withContext(Dispatchers.IO) {
        val storedServerId = pinnedServerId
            ?: readSetting(KestrelKeys.KESTREL_SERVER_ID_KEY)?.trim()?.takeIf { it.isNotBlank() }
        val candidates = buildCandidateSet()
        val current = activeEndpoint
        coroutineScope {
            candidates.map { ep ->
                async {
                    val ping = KestrelPlugin.pingEndpoint(httpClient, ep, storedServerId, 1_800L)
                    RouteProbeResult(
                        endpoint = ep,
                        routeKind = classifyRouteKind(ep),
                        rttMs = ping?.rttMs,
                        reachable = ping != null,
                        isActive = ep == current
                    )
                }
            }.awaitAll()
        }.sortedWith(compareByDescending<RouteProbeResult> { it.reachable }.thenBy { it.rttMs ?: Long.MAX_VALUE })
    }

    fun resolveHttpUrl(rawUri: String, fallbackEndpoint: String?, token: String?): String {
        val ep = currentEndpointOrFallback(fallbackEndpoint)
        return KestrelPlugin.resolveToHttpUrl(rawUri, ep, token)
    }

    fun isCurrentRouteDirectLan(): Boolean {
        val kind = _snapshot.value.routeKind
        return (kind == RouteKind.LAN || kind == RouteKind.LOCAL) && isOnUnmeteredWifi()
    }

    private fun isStrictlyCellular(): Boolean {
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun isOnUnmeteredWifi(): Boolean {
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
    }

    private fun transportSignature(caps: NetworkCapabilities?): String {
        if (caps == null) return "NONE"
        val t = buildString {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) append('W')
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) append('C')
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) append('E')
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) append('V')
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) append('+')
        }
        return t.ifEmpty { "OTHER" }
    }

    private fun scheduleDebouncedReprobe(clearActive: Boolean) {
        if (clearActive) {
            activeEndpoint = null
        }
        onDefaultNetworkChanged?.invoke()
        networkReprobeJob?.cancel()
        networkReprobeJob = scope.launch {
            delay(150L)
            val winner = resolveFastestEndpoint(forceReprobe = true)
            if (!winner.isNullOrBlank()) {
                onRouteRecovered?.invoke()
            }
        }
    }

    private fun registerConnectivityObserver() {
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val handle = network.networkHandle
                val changed = lastDefaultNetHandle != handle
                lastDefaultNetHandle = handle
                val caps = cm.getNetworkCapabilities(network)
                lastTransportTag = transportSignature(caps)
                if (changed || activeEndpoint == null) {
                    scheduleDebouncedReprobe(clearActive = changed)
                }
            }

            override fun onLost(network: Network) {
                if (lastDefaultNetHandle == network.networkHandle) {
                    lastDefaultNetHandle = null
                    lastTransportTag = null
                    activeEndpoint = null
                    onDefaultNetworkChanged?.invoke()
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                val sig = transportSignature(capabilities)
                val prevSig = lastTransportTag
                if (prevSig != sig) {
                    lastTransportTag = sig
                    lastDefaultNetHandle = network.networkHandle
                    val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    if (validated) {
                        scheduleDebouncedReprobe(clearActive = true)
                    }
                }
            }
        }
        networkCallback = callback
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (e: Exception) {
            Log.d("KestrelRoute", "Unable to register default network callback: ${e.message}")
            networkCallback = null
        }

        // Dedicated VPN callback: NetworkRequest.Builder() adds NOT_VPN by default, so strip it
        // (and NET_CAPABILITY_INTERNET for split-tunnel setups) to observe Tailscale transitions directly.
        val vpnCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onConnectivityEvent?.invoke()
                scheduleDebouncedReprobe(clearActive = false)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                    onConnectivityEvent?.invoke()
                    scheduleDebouncedReprobe(clearActive = false)
                }
            }

            override fun onLost(network: Network) {
                onDefaultNetworkChanged?.invoke()
                scheduleDebouncedReprobe(clearActive = false)
            }
        }
        vpnNetworkCallback = vpnCb
        try {
            val vpnRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(vpnRequest, vpnCb)
        } catch (e: Exception) {
            Log.d("KestrelRoute", "Unable to register VPN network callback: ${e.message}")
            vpnNetworkCallback = null
        }

        val wifiCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onConnectivityEvent?.invoke()
                scheduleDebouncedReprobe(clearActive = false)
            }

            override fun onLost(network: Network) {
                onDefaultNetworkChanged?.invoke()
            }
        }
        wifiNetworkCallback = wifiCb
        try {
            val wifiRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build()
            cm.registerNetworkCallback(wifiRequest, wifiCb)
        } catch (e: Exception) {
            Log.d("KestrelRoute", "Unable to register Wi-Fi network callback: ${e.message}")
            wifiNetworkCallback = null
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun discoverKestrelViaNsd(): String? {
        val ctx = context ?: return null
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return null
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lock = try {
            wifi?.createMulticastLock("shrovia_kestrel_nsd")?.apply { setReferenceCounted(false) }
        } catch (_: Exception) {
            null
        }
        return try {
            try {
                lock?.acquire()
            } catch (_: SecurityException) {
                // CHANGE_WIFI_MULTICAST_STATE missing or restricted on device; proceed anyway.
            }
            withTimeoutOrNull(2_500L) {
                suspendCancellableCoroutine { cont ->
                    val settled = AtomicBoolean(false)
                    lateinit var discoveryListener: NsdManager.DiscoveryListener
                    discoveryListener = object : NsdManager.DiscoveryListener {
                        override fun onDiscoveryStarted(regType: String) {}
                        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                            if (!serviceInfo.serviceType.contains("_kestrel._tcp")) return
                            nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                                override fun onServiceResolved(resolved: NsdServiceInfo) {
                                    val host = resolved.host?.hostAddress ?: return
                                    val port = resolved.port.takeIf { it > 0 } ?: 8484
                                    val candidate = if (host.contains(':')) {
                                        "http://[$host]:$port"
                                    } else {
                                        "http://$host:$port"
                                    }
                                    if (settled.compareAndSet(false, true)) {
                                        try { nsd.stopServiceDiscovery(discoveryListener) } catch (_: Exception) {}
                                        cont.resume(candidate)
                                    }
                                }
                            })
                        }
                        override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
                        override fun onDiscoveryStopped(serviceType: String) {}
                        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                            if (settled.compareAndSet(false, true)) cont.resume(null)
                        }
                        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
                    }
                    try {
                        nsd.discoverServices("_kestrel._tcp.", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
                    } catch (_: Exception) {
                        if (settled.compareAndSet(false, true)) cont.resume(null)
                    }
                    cont.invokeOnCancellation {
                        try { nsd.stopServiceDiscovery(discoveryListener) } catch (_: Exception) {}
                    }
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                if (lock?.isHeld == true) lock.release()
            } catch (_: Exception) {}
        }
    }

    private fun isProbablyEmulator(): Boolean {
        val fp = Build.FINGERPRINT.orEmpty()
        val model = Build.MODEL.orEmpty()
        val hw = Build.HARDWARE.orEmpty()
        return fp.startsWith("generic") ||
            fp.startsWith("unknown") ||
            model.contains("Emulator") ||
            model.contains("Android SDK built for") ||
            hw.contains("goldfish") ||
            hw.contains("ranchu")
    }

    fun dispose() {
        networkReprobeJob?.cancel()
        networkReprobeJob = null
        asyncProbeJob?.cancel()
        asyncProbeJob = null
        val cm = context?.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        networkCallback?.let { cb ->
            try { cm?.unregisterNetworkCallback(cb) } catch (_: Exception) {}
        }
        networkCallback = null
        vpnNetworkCallback?.let { cb ->
            try { cm?.unregisterNetworkCallback(cb) } catch (_: Exception) {}
        }
        vpnNetworkCallback = null
        wifiNetworkCallback?.let { cb ->
            try { cm?.unregisterNetworkCallback(cb) } catch (_: Exception) {}
        }
        wifiNetworkCallback = null
    }
}
