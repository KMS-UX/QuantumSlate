package com.quantumslate.dashboard.data.remote

import com.quantumslate.dashboard.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Document
import java.util.concurrent.TimeUnit
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Downloads and parses one RSS or Atom feed.
 *
 * Feeds used to go through Retrofit, building a client per feed with the feed's own URL as
 * the base address. Retrofit requires a base address to end in `/`, and a feed URL almost
 * never does (`https://www.aljazeera.com/xml/rss/all.xml`), so building the client threw
 * before any request was made. The caller only handled success, so the failure vanished and
 * the widget simply showed nothing — for essentially every real feed, the default included.
 * Reproduced 2026-09-13: with a feed configured, a refresh produced no HTTP request at all.
 *
 * A feed is an arbitrary document at an arbitrary URL, not an API with a base address, so it
 * is fetched with OkHttp directly.
 */
object FeedFetcher {

    class FeedException(message: String, cause: Throwable? = null) : Exception(message, cause)

    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) QuantumSlate/1.0 (+dashboard feed reader)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(LocalCleartextGuard())
            .addInterceptor(RedactingLogInterceptor(enabled = BuildConfig.DEBUG))
            // Feeds routinely redirect (http to https, to a CDN, to a canonical host).
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    fun fetchDocument(url: String): Document {
        val request = try {
            Request.Builder()
                .url(url)
                // rss.app, Cloudflare-fronted sites and several outlets refuse OkHttp's
                // default User-Agent with a 403.
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
                .build()
        } catch (e: IllegalArgumentException) {
            throw FeedException("Not a valid web address", e)
        }

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw FeedException("The site returned HTTP ${response.code}")
            }
            val body = response.body ?: throw FeedException("The site returned an empty response")
            return try {
                body.byteStream().use { stream -> newBuilder().parse(stream) }
            } catch (e: Exception) {
                throw FeedException("That address is not an RSS or Atom feed", e)
            }
        }
    }

    /**
     * A parser that will not resolve external entities.
     *
     * Feed URLs are typed in by the user and served by anyone, so a document could declare an
     * external entity pointing at a local file or internal address (XXE). Android's parser
     * does not support every feature flag, so each is applied independently.
     */
    private fun newBuilder() = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        isValidating = false
        isExpandEntityReferences = false
        trySet { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        trySet { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        trySet { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        trySet { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
    }.newDocumentBuilder()

    private inline fun trySet(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // Unsupported on this platform's parser.
        }
    }
}
