package com.thumbpad.android.shortcuts

import java.net.URI

/**
 * Finds a site's icon from its page, without any outside service: the icons the page links to
 * (largest first; touch icons are big PNGs), then the conventional `/favicon.ico`. Pure, so it is
 * unit-tested; [FaviconLoader] does the downloading.
 */
object Favicons {
    private val LINK = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private fun attr(tag: String, name: String): String? =
        Regex("\\b$name\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE).find(tag)
            ?.groupValues?.let { g -> g[2].ifEmpty { g[3] }.ifEmpty { g[4] } }

    /** Icon addresses to try for the page at [pageUrl] with [html], best first. */
    fun candidates(pageUrl: String, html: String): List<String> {
        val base = runCatching { URI(pageUrl) }.getOrNull() ?: return emptyList()
        data class Icon(val url: String, val score: Int)
        val icons = LINK.findAll(html).mapNotNull { m ->
            val tag = m.value
            val rel = attr(tag, "rel")?.lowercase()?.split(Regex("\\s+")) ?: return@mapNotNull null
            val touch = "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel
            if (!touch && "icon" !in rel) return@mapNotNull null
            val href = attr(tag, "href")?.let(::unescape)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val type = attr(tag, "type")?.lowercase().orEmpty()
            if ("svg" in type || href.substringBefore('?').lowercase().endsWith(".svg") || href.startsWith("data:")) return@mapNotNull null
            val url = runCatching { base.resolve(href.trim()).toString() }.getOrNull() ?: return@mapNotNull null
            if (!url.startsWith("https://") && !url.startsWith("http://")) return@mapNotNull null
            // Bigger is better (shown at 32 dp, ~96 px); touch icons are 180 px when no size is given
            val size = attr(tag, "sizes")?.lowercase()?.split(Regex("\\s+"))
                ?.mapNotNull { it.substringBefore('x').toIntOrNull() }?.maxOrNull()
                ?: if (touch) 180 else 16
            Icon(url, size)
        }.toList()
        val fallback = base.resolve("/favicon.ico").toString()
        return (icons.sortedByDescending { it.score }.map { it.url } + fallback).distinct()
    }

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&#38;", "&")
}
