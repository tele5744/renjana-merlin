package com.fesu.renjana.proxy

/** Merlin addition — per-instance proxy config. Stored in InstanceConfig, never in git. */
data class ProxyConfig(
    val type: Type = Type.NONE,
    val host: String = "",
    val port: Int = 0,
    val username: String = "",
    val password: String = ""
) {
    enum class Type { NONE, SOCKS5, HTTP }

    val isEnabled: Boolean get() = type != Type.NONE && host.isNotBlank() && port > 0

    fun toProxyUrl(): String {
        val scheme = if (type == Type.SOCKS5) "socks5" else "http"
        return if (username.isNotBlank()) "$scheme://$username:***@$host:$port"
        else "$scheme://$host:$port"
    }

    companion object {
        fun none() = ProxyConfig()
        fun fromInstance(
            type: String, host: String, port: Int, username: String, password: String
        ): ProxyConfig {
            val t = when (type.uppercase()) {
                "SOCKS5" -> Type.SOCKS5
                "HTTP" -> Type.HTTP
                else -> Type.NONE
            }
            return ProxyConfig(t, host, port, username, password)
        }
    }
}
