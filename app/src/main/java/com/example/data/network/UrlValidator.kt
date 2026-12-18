package com.example.data.network

import java.net.URI
import java.net.URLEncoder

sealed class UrlValidationResult {
    data class Valid(
        val manifestUrl: String,
        val baseUrl: String,
        val isHttps: Boolean,
        val convertedFromLegacyStremioScheme: Boolean,
        val warningMessage: String? = null
    ) : UrlValidationResult()

    data class Invalid(val reason: String) : UrlValidationResult()
}

object UrlValidator {
    private val ALLOWED_SCHEMES = setOf("http", "https")

    fun validateManifestUrl(rawInput: String): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Please enter a Stremio add-on manifest URL.")
        }
        if (trimmed.contains(" ") || trimmed.contains("\n") || trimmed.contains("\r")) {
            return UrlValidationResult.Invalid("URL must not contain spaces or line breaks.")
        }

        // Recognize Stremio legacy transport URLs (stremio://...)
        var convertedLegacy = false
        val normalizedInput = when {
            trimmed.startsWith("stremio://", ignoreCase = true) -> {
                convertedLegacy = true
                "https://" + trimmed.substring("stremio://".length)
            }
            trimmed.startsWith("stremio:", ignoreCase = true) -> {
                convertedLegacy = true
                val remainder = trimmed.substring("stremio:".length).trimStart('/')
                "https://$remainder"
            }
            else -> trimmed
        }

        // Reject common non-web / dangerous schemes explicitly
        val uri = try {
            URI(normalizedInput)
        } catch (_: Exception) {
            return UrlValidationResult.Invalid("The URL format is invalid. Example: https://example.com/manifest.json")
        }

        val scheme = uri.scheme?.lowercase()
        if (scheme == null || scheme !in ALLOWED_SCHEMES) {
            return UrlValidationResult.Invalid(
                "Unsupported URL scheme (${scheme ?: "missing"}). Use https://, http://, or stremio://."
            )
        }

        val host = uri.host
        if (host.isNullOrBlank()) {
            return UrlValidationResult.Invalid("The URL must include a valid host name.")
        }

        // Guard against importing raw M3U/M3U8 playlist files as an add-on
        val rawPath = (uri.rawPath ?: "").lowercase()
        if (rawPath.endsWith(".m3u") || rawPath.endsWith(".m3u8")) {
            return UrlValidationResult.Invalid(
                "This looks like an M3U/M3U8 playlist URL, not a Stremio add-on manifest. Enter a Stremio manifest.json URL."
            )
        }

        // Ensure path ends with /manifest.json when user pasted only the add-on base URL
        val finalPath = when {
            rawPath.endsWith("/manifest.json") -> uri.rawPath
            rawPath.isEmpty() || rawPath == "/" -> "/manifest.json"
            rawPath.endsWith("/") -> "${uri.rawPath}manifest.json"
            else -> "${uri.rawPath}/manifest.json"
        }

        val portPart = if (uri.port != -1) ":${uri.port}" else ""
        val queryPart = if (!uri.rawQuery.isNullOrBlank()) "?${uri.rawQuery}" else ""
        val baseDirPath = finalPath.removeSuffix("/manifest.json").trimEnd('/')
        val baseUrl = "$scheme://$host$portPart$baseDirPath"
        val manifestUrl = "$scheme://$host$portPart$finalPath$queryPart"

        val isHttps = scheme == "https"
        val warning = buildList {
            if (!isHttps) add("This add-on uses unencrypted HTTP instead of HTTPS.")
            if (convertedLegacy) add("Converted legacy stremio:// transport URL to HTTPS.")
        }.joinToString(" ").ifBlank { null }

        return UrlValidationResult.Valid(
            manifestUrl = manifestUrl,
            baseUrl = baseUrl,
            isHttps = isHttps,
            convertedFromLegacyStremioScheme = convertedLegacy,
            warningMessage = warning
        )
    }

    fun isSafeHttpUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase()
            scheme in ALLOWED_SCHEMES && !uri.host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun isHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            URI(rawUrl.trim()).scheme?.equals("https", ignoreCase = true) == true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Encodes a single URL path segment according to RFC 3986 path encoding rules
     * (space -> %20, not +, while preserving safe unreserved characters).
     */
    fun encodePathSegment(segment: String): String {
        return URLEncoder.encode(segment, "UTF-8")
            .replace("+", "%20")
            .replace("%7E", "~")
    }

    /**
     * Encodes Stremio extra query segment formatted as key=value&key2=value2
     */
    fun encodeExtraSegment(extras: List<Pair<String, String>>): String {
        return extras.joinToString("&") { (key, value) ->
            "${encodePathSegment(key)}=${encodePathSegment(value)}"
        }
    }
}
