package com.v2ray.ang.util

import java.net.URI
import java.util.Locale

/**
 * Canonical form of the account server address.
 *
 * Kept free of Android and OkHttp APIs so the rules are covered by JVM tests and so the client
 * validates an address before persisting it. The `/api/v1` suffix is optional: users may paste
 * either the Worker root or a versioned URL.
 */
object AccountAddress {

    const val API_SUFFIX = "/api/v1"

    /**
     * Returns the address without a trailing slash or `/api/v1` suffix.
     *
     * @return null when [raw] is not an absolute http(s) URL without query or fragment.
     */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.query != null || uri.fragment != null) return null
        // Embedded credentials are never part of this API and would be replayed on every call.
        if (uri.rawUserInfo != null) return null
        // Control characters and interior whitespace can smuggle a second URL past naive parsers.
        if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return null
        val host = uri.host
        if (host.isNullOrBlank()) return null
        // A password and the session token travel in these requests, so plain HTTP is accepted
        // only for a loopback or private-network host the user actually runs the panel on.
        if (scheme == "http" && !isLocalHost(host)) return null
        return trimmed
            .trimEnd('/')
            .removeSuffix(API_SUFFIX)
            .trimEnd('/')
            .takeIf { it.isNotEmpty() }
    }

    /** True when [raw] canonicalizes to an absolute http(s) address. */
    fun isValid(raw: String): Boolean = normalize(raw) != null

    /**
     * True for loopback, link-local, RFC 1918 and RFC 4193 addresses and `.local` names, the hosts
     * a self-hosted panel is reachable on without a TLS certificate.
     */
    fun isLocalHost(host: String): Boolean {
        val value = host.trim().lowercase(Locale.ROOT).removePrefix("[").removeSuffix("]")
        if (value.isEmpty()) return false
        if (value == "localhost" || value == "::1" || value == "0.0.0.0") return true
        if (value.endsWith(".local")) return true
        if (value.contains(':')) {
            if (value.startsWith("fe80:")) return true
            val first = value.substringBefore(':')
            return first.length in 2..4 && (first.startsWith("fc") || first.startsWith("fd"))
        }
        val parts = value.split('.').map { it.toIntOrNull() ?: return false }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        val first = parts[0]
        val second = parts[1]
        return first == 127 ||
            first == 10 ||
            (first == 172 && second in 16..31) ||
            (first == 192 && second == 168) ||
            (first == 169 && second == 254)
    }
}
