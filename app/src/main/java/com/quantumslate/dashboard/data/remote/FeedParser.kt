package com.quantumslate.dashboard.data.remote

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Parses RSS 2.0 and Atom feeds into a common shape.
 *
 * The original parser only understood RSS 2.0 `<item>` elements and a single date format, so
 * an Atom feed produced zero articles and surfaced as "No articles found in feed" — which
 * reads like an empty feed rather than an unsupported format.
 */
object FeedParser {

    /** One parsed entry, independent of which feed dialect produced it. */
    data class ParsedItem(
        val guid: String,
        val title: String,
        val link: String,
        /** Plain text with paragraph breaks kept, for the reader; the longest text the feed offers. */
        val description: String?,
        val publishedAt: Long,
        val imageUrl: String? = null
    )

    /** Enough for a scrollable reading list, few enough that one feed cannot crowd out the rest. */
    const val DEFAULT_LIMIT = 20

    fun parse(document: Document, limit: Int = DEFAULT_LIMIT): List<ParsedItem> {
        // RSS 2.0 / RDF use <item>; Atom uses <entry>.
        val nodes = document.getElementsByTagName("item")
            .takeIf { it.length > 0 }
            ?: document.getElementsByTagName("entry")

        val items = mutableListOf<ParsedItem>()
        for (i in 0 until minOf(nodes.length, limit)) {
            val el = nodes.item(i) as? Element ?: continue

            val title = el.firstText("title")?.trim().orEmpty().ifEmpty { "Untitled" }
            val link = el.extractLink()
            // Feeds put a teaser in <description>/<summary> and, often, the whole article in
            // <content:encoded>/<content>. The reader wants the fuller one.
            val rawBodies = listOfNotNull(
                el.firstText("content:encoded"),
                el.firstText("content"),
                el.firstText("description"),
                el.firstText("summary")
            )
            val description = rawBodies
                .map { htmlToText(it) }
                .filter { it.isNotBlank() }
                .maxByOrNull { it.length }

            val published = parseDate(
                el.firstText("pubDate")
                    ?: el.firstText("published")
                    ?: el.firstText("updated")
                    ?: el.firstText("date")
            )

            // Prefer the feed's own identifier so re-fetching updates rather than duplicates;
            // fall back to the link, then the title.
            val guid = el.firstText("guid")?.trim()
                ?: el.firstText("id")?.trim()
                ?: link.takeIf { it != "#" }
                ?: title

            items += ParsedItem(guid, title, link, description, published, el.extractImage(rawBodies, link))
        }
        return items
    }

    /**
     * Atom puts the URL in `<link href="...">`; RSS puts it in the element's text.
     * Atom feeds usually carry several links, so prefer `rel="alternate"` (the article
     * itself) over `rel="self"` (the feed).
     */
    private fun Element.extractLink(): String {
        val links = getElementsByTagName("link")
        var fallbackHref: String? = null
        for (i in 0 until links.length) {
            val el = links.item(i) as? Element ?: continue
            val text = el.textContent?.trim()
            if (!text.isNullOrEmpty()) return text

            val href = el.getAttribute("href")?.trim()
            if (href.isNullOrEmpty()) continue
            val rel = el.getAttribute("rel")?.trim().orEmpty()
            if (rel.isEmpty() || rel == "alternate") return href
            if (fallbackHref == null) fallbackHref = href
        }
        return fallbackHref ?: "#"
    }

    private fun Element.firstText(tag: String): String? =
        getElementsByTagName(tag).item(0)?.textContent?.takeIf { it.isNotBlank() }

    /**
     * The article's picture, from whichever convention the feed uses: Media RSS
     * (`media:content`, `media:thumbnail`), an image `enclosure`, `itunes:image`, or failing
     * those the first `<img>` inside the HTML body. Relative addresses resolve against the link.
     */
    private fun Element.extractImage(rawBodies: List<String>, link: String): String? {
        fun attr(tag: String, name: String, accept: (Element) -> Boolean = { true }): String? {
            val nodes = getElementsByTagName(tag)
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                val value = el.getAttribute(name)?.trim()
                if (!value.isNullOrEmpty() && accept(el)) return value
            }
            return null
        }

        val isImage: (Element) -> Boolean = { el ->
            val type = el.getAttribute("type").orEmpty() + el.getAttribute("medium").orEmpty()
            type.isEmpty() || type.contains("image")
        }

        val candidate = attr("media:content", "url", isImage)
            ?: attr("media:thumbnail", "url")
            ?: attr("enclosure", "url") { it.getAttribute("type").orEmpty().startsWith("image") }
            ?: attr("itunes:image", "href")
            ?: rawBodies.firstNotNullOfOrNull { IMG_SRC.find(it)?.groupValues?.get(1) }
            ?: return null

        val decoded = decodeEntities(candidate)
        return runCatching { java.net.URI(link).resolve(decoded).toString() }
            .getOrNull()
            ?.takeIf { it.startsWith("http") }
            ?: decoded.takeIf { it.startsWith("http") }
    }

    private val IMG_SRC = Regex("""<img[^>]+src\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    /**
     * Feed bodies are frequently HTML. Block-level tags become paragraph breaks so the reader
     * shows paragraphs, not one wall of text; everything else is dropped.
     */
    internal fun htmlToText(raw: String): String {
        val withBreaks = raw
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|h[1-6]|li|blockquote|figure)>"), "\n\n")
            .replace(Regex("<[^>]*>"), " ")
        return decodeEntities(withBreaks)
            .lines()
            .joinToString("\n") { it.replace(Regex("[ \\t\u00A0]+"), " ").trim() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun decodeEntities(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&#8217;", "\u2019")
        .replace("&#8220;", "\u201C")
        .replace("&#8221;", "\u201D")
        .replace("&#8230;", "\u2026")
        .replace("&amp;", "&") // last, so "&amp;lt;" stays as the literal text "&lt;"

    /**
     * Feeds in the wild use RFC-822 (RSS), ISO-8601 (Atom), and several near-misses.
     * Unparseable dates fall back to now, so one odd entry never drops an otherwise good feed.
     */
    private fun parseDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return System.currentTimeMillis()
        val value = raw.trim()

        // SimpleDateFormat's Z wants +0000, not the +00:00 that ISO-8601 emits.
        val normalised = Regex("([+-]\\d{2}):(\\d{2})$")
            .replace(value) { it.groupValues[1] + it.groupValues[2] }

        for (pattern in PATTERNS) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.ENGLISH)
                if (pattern.endsWith("'Z'")) fmt.timeZone = TimeZone.getTimeZone("UTC")
                fmt.parse(normalised)?.let { return it.time }
            } catch (e: Exception) {
                // Try the next pattern.
            }
        }
        return System.currentTimeMillis()
    }

    private val PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",      // RFC 822 with numeric offset
        "EEE, dd MMM yyyy HH:mm:ss zzz",    // RFC 822 with a zone name (GMT, EST)
        "EEE, dd MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ssZ",           // ISO 8601, offset normalised above
        "yyyy-MM-dd'T'HH:mm:ss'Z'",         // ISO 8601 UTC
        "yyyy-MM-dd'T'HH:mm:ss.SSSZ",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )
}
