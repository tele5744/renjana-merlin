package com.fesu.renjana.proxy

import com.fesu.renjana.utils.RenjanaLog
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.URI

/**
 * Merlin addition — per-instance proxy routing.
 *
 * Renjana's InstanceConfig had `isolateNetwork: Boolean` with the comment
 * "hooks are not wired" — there was no network proxy at all.
 *
 * This applies the proxy ONLY inside the virtual (guest) process, via
 * System properties + a ProxySelector:
 *   socksProxyHost / socksProxyPort, http.proxyHost / https.proxyHost
 * Host apps in other processes are untouched.
 *
 * LIMIT — be honest: apps using OkHttp / HttpURLConnection respect
 * ProxySelector. Apps using raw sockets or native networking can bypass
 * an HTTP proxy. SOCKS5 covers more, but not native connect() calls.
 * A full per-app VPN (VpnService + tun2socks) is the next step, not
 * included here. Use a sticky/static proxy session, not rotating —
 * GMS login + captcha must see the same IP.
 */
object ProxyManager {
    private const val TAG = "ProxyManager"

    fun applyToVirtualProcess(config: ProxyConfig) {
        if (!config.isEnabled) {
            clear()
            RenjanaLog.i(TAG, "Proxy disabled — direct networking")
            return
        }
        if (config.type == ProxyConfig.Type.SOCKS5) {
            System.setProperty("socksProxyHost", config.host)
            System.setProperty("socksProxyPort", config.port.toString())
            System.setProperty("socksProxyVersion", "5")
            if (config.username.isNotBlank()) {
                System.setProperty("java.net.socks.username", config.username)
                System.setProperty("java.net.socks.password", config.password)
            }
        }
        System.setProperty("http.proxyHost", config.host)
        System.setProperty("http.proxyPort", config.port.toString())
        System.setProperty("https.proxyHost", config.host)
        System.setProperty("https.proxyPort", config.port.toString())
        System.setProperty("http.nonProxyHosts", "localhost|127.0.0.1")

        val addr = InetSocketAddress(config.host, config.port)
        ProxySelector.setDefault(object : ProxySelector() {
            override fun select(uri: URI): List<Proxy> {
                val host = uri.host
                if (host == null || host == "localhost" || host == "127.0.0.1") {
                    return listOf(Proxy.NO_PROXY)
                }
                val type = if (config.type == ProxyConfig.Type.SOCKS5) Proxy.Type.SOCKS else Proxy.Type.HTTP
                return listOf(Proxy(type, addr))
            }
            override fun connectFailed(uri: URI, sa: java.net.SocketAddress, ioe: java.io.IOException) {
                RenjanaLog.w(TAG, "Proxy connect failed for $uri: $ioe")
            }
        })
        RenjanaLog.i(TAG, "Proxy applied to virtual process: ${config.toProxyUrl()}")
    }

    fun clear() {
        listOf("http.proxyHost", "http.proxyPort", "https.proxyHost", "https.proxyPort",
            "socksProxyHost", "socksProxyPort", "socksProxyVersion")
            .forEach { System.clearProperty(it) }
    }
}
