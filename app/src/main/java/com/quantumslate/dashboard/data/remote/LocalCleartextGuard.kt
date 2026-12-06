package com.quantumslate.dashboard.data.remote

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Plain HTTP is allowed only to the user's own network.
 *
 * Bible §12 requires HTTPS for every API call, and every internet service this app uses is
 * HTTPS. But the local tiers — a language model and an image server on the user's PC — are
 * plain HTTP on a home network by nature, and Android's network-security config cannot say
 * "private addresses only": it matches whole host names, not address ranges. So the platform
 * rule is relaxed and this guard, installed on every HTTP client in the app, enforces the
 * narrower one in code.
 */
class LocalCleartextGuard : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url
        if (!url.isHttps && !isLocalHost(url.host)) {
            throw IOException("Plain HTTP to ${url.host} is blocked; only HTTPS may leave your own network.")
        }
        return chain.proceed(chain.request())
    }

    companion object {
        /**
         * Loopback, private (RFC 1918), link-local and unique-local addresses, the emulator's
         * host alias, single-label names ("desktop") and the home-network suffixes routers and
         * mDNS hand out. Host names are judged by name only, never resolved.
         */
        fun isLocalHost(host: String): Boolean {
            val h = host.lowercase().trim('[', ']')
            if (h == "localhost" || !h.contains('.') && !h.contains(':')) return true
            if (LOCAL_SUFFIXES.any { h.endsWith(it) }) return true
            ipv4(h)?.let { (a, b) ->
                return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
            }
            if (h.contains(':')) {
                return h == "::1" || h.startsWith("fc") || h.startsWith("fd") || h.startsWith("fe8") ||
                    h.startsWith("fe9") || h.startsWith("fea") || h.startsWith("feb")
            }
            return false
        }

        private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal")

        private fun ipv4(h: String): Pair<Int, Int>? {
            val parts = h.split('.')
            if (parts.size != 4) return null
            val nums = parts.map { it.toIntOrNull()?.takeIf { n -> n in 0..255 } ?: return null }
            return nums[0] to nums[1]
        }
    }
}
