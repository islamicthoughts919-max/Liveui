package com.example.data.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/**
 * Hardened HTTP client for communicating with third-party Stremio add-ons.
 * - Uses platform default TLS verification (never disables certificate checks)
 * - Enforces request/connect/read timeouts
 * - Encodes path parameters per RFC 3986
 * - Never logs sensitive credentials or headers
 */
class StremioApiClient(
    val okHttpClient: OkHttpClient = defaultOkHttpClient(),
    private val parser: StremioJsonParser = StremioJsonParser()
) {

    suspend fun fetchAndValidateManifest(rawUrl: String): Result<ManifestCompatibilityReport> =
        withContext(Dispatchers.IO) {
            val validation = UrlValidator.validateManifestUrl(rawUrl)
            if (validation is UrlValidationResult.Invalid) {
                return@withContext Result.failure(StremioNetworkException(validation.reason))
            }
            val valid = validation as UrlValidationResult.Valid

            val body = executeGet(valid.manifestUrl).getOrElse { return@withContext Result.failure(it) }
            val manifest = parser.parseManifest(body).getOrElse {
                return@withContext Result.failure(
                    StremioNetworkException("Invalid manifest JSON: ${it.message ?: "malformed structure"}")
                )
            }
            Result.success(parser.evaluateCompatibility(manifest, valid))
        }

    suspend fun fetchCatalogPage(
        baseUrl: String,
        catalog: StremioCatalogDef,
        skip: Int = 0,
        searchQuery: String? = null,
        genre: String? = null,
        dateIso: String? = null
    ): Result<List<StremioMetaItem>> = withContext(Dispatchers.IO) {
        val extras = buildList {
            if (!searchQuery.isNullOrBlank() && catalog.supportsSearch) {
                add("search" to searchQuery.trim())
            }
            if (!genre.isNullOrBlank() && catalog.supportsGenre) {
                add("genre" to genre.trim())
            }
            if (!dateIso.isNullOrBlank() && catalog.supportsDate) {
                add("date" to dateIso.trim())
            }
            if (skip > 0 && catalog.supportsSkipPagination) {
                add("skip" to skip.toString())
            }
        }

        val encodedType = UrlValidator.encodePathSegment(catalog.type)
        val encodedCatalogId = UrlValidator.encodePathSegment(catalog.id)
        val url = if (extras.isEmpty()) {
            "$baseUrl/catalog/$encodedType/$encodedCatalogId.json"
        } else {
            val extraSegment = UrlValidator.encodeExtraSegment(extras)
            "$baseUrl/catalog/$encodedType/$encodedCatalogId/$extraSegment.json"
        }

        val body = executeGet(url).getOrElse { return@withContext Result.failure(it) }
        parser.parseCatalogMetas(body, catalog).recoverCatching {
            throw StremioNetworkException("Malformed catalog response from ${catalog.name}: ${it.message}")
        }
    }

    suspend fun fetchMeta(
        baseUrl: String,
        type: String,
        itemId: String
    ): Result<StremioMetaItem?> = withContext(Dispatchers.IO) {
        val url = "$baseUrl/meta/${UrlValidator.encodePathSegment(type)}/${UrlValidator.encodePathSegment(itemId)}.json"
        val body = executeGet(url).getOrElse { return@withContext Result.failure(it) }
        parser.parseMetaResponse(body, fallbackType = type, fallbackId = itemId)
    }

    suspend fun fetchStreams(
        baseUrl: String,
        type: String,
        channelId: String
    ): Result<List<StremioStream>> = withContext(Dispatchers.IO) {
        // For live TV items of type tv/channel, always use the exact channel ID as videoId.
        val url = "$baseUrl/stream/${UrlValidator.encodePathSegment(type)}/${UrlValidator.encodePathSegment(channelId)}.json"
        val body = executeGet(url).getOrElse { return@withContext Result.failure(it) }
        parser.parseStreams(body).recoverCatching {
            throw StremioNetworkException("Malformed stream response: ${it.message}")
        }
    }

    private fun executeGet(url: String): Result<String> {
        if (!UrlValidator.isSafeHttpUrl(url)) {
            return Result.failure(StremioNetworkException("Refused unsafe URL scheme."))
        }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "LiveTV-Android/1.0")
            .get()
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (!response.isSuccessful) {
                    val message = when (code) {
                        401, 403 -> "Access denied by add-on (HTTP $code). Check if the add-on requires authentication or configuration."
                        404 -> "Endpoint not found on add-on (HTTP 404). Verify the manifest URL is correct."
                        429 -> "Add-on is rate-limiting requests (HTTP 429). Please wait a moment and try again."
                        in 500..599 -> "Add-on server error (HTTP $code). Try again later."
                        else -> "Unexpected HTTP response ($code) from add-on."
                    }
                    return Result.failure(StremioNetworkException(message, httpCode = code))
                }
                val text = response.body?.string()
                if (text.isNullOrBlank()) {
                    return Result.failure(StremioNetworkException("The add-on returned an empty response body."))
                }
                Result.success(text)
            }
        } catch (_: SocketTimeoutException) {
            Result.failure(StremioNetworkException("Connection timed out while contacting the add-on."))
        } catch (_: UnknownHostException) {
            Result.failure(StremioNetworkException("Could not resolve host. Check your internet connection and URL."))
        } catch (_: SSLException) {
            Result.failure(StremioNetworkException("Secure TLS/SSL connection failed. The add-on certificate may be invalid or untrusted."))
        } catch (e: IOException) {
            Result.failure(StremioNetworkException("Network error: ${e.message ?: "unable to reach add-on"}"))
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}

class StremioNetworkException(
    message: String,
    val httpCode: Int? = null
) : IOException(message)
