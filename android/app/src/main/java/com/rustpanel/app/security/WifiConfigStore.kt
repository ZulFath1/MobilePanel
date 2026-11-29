package com.rustpanel.app.security

import android.content.Context

data class WifiConfig(
    val host: String,
    val port: Int,
    val pairCode: String
)

/**
 * Stores optional local Wi-Fi connection details (private LAN IPv4 + pair code only).
 * Strictly rejects public internet IP addresses or arbitrary hostnames.
 */
object WifiConfigStore {
    private const val PREFS = "rustpanel_wifi"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_CODE = "code"

    fun load(context: Context): WifiConfig? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val host = prefs.getString(KEY_HOST, null)?.trim() ?: return null
        val port = prefs.getInt(KEY_PORT, 18765)
        val code = prefs.getString(KEY_CODE, null)?.trim() ?: return null
        if (!isPrivateLanIp(host) || port !in 1..65535 || code.length < 12) return null
        return WifiConfig(host, port, code)
    }

    fun save(context: Context, host: String, port: Int, pairCode: String): String? {
        val cleanHost = host.trim()
        val cleanCode = pairCode.trim().uppercase()
        if (!isPrivateLanIp(cleanHost)) {
            return "Only private LAN IPs allowed (e.g. 192.168.x.x or 10.x.x.x)"
        }
        if (port !in 1..65535) {
            return "Port must be between 1 and 65535"
        }
        if (cleanCode.length < 12) {
            return "Enter the full Pair Code from PC System Tray (XXXX-XXXX-XXXX)"
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_HOST, cleanHost)
            .putInt(KEY_PORT, port)
            .putString(KEY_CODE, cleanCode)
            .apply()
        return null
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun isPrivateLanIp(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { s ->
            if (s.isEmpty() || s.length > 3) return false
            s.toIntOrNull()?.takeIf { it in 0..255 } ?: return false
        }
        val a = octets[0]
        val b = octets[1]
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 100 && b in 64..127)
    }
}
