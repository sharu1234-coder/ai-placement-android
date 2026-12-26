package com.aiplacementos.app.ui.jobhuntos

/**
 * The only links Job Hunt OS opens or saves: absolute web addresses with a host.
 *
 * The server applies the same rule before it stores a link or returns one as `meeting_url`, and
 * it also refuses private and local hosts. This is the client's own check on top of that: a value
 * that is not a web link is shown as text and never handed to the system, whatever the server
 * sent.
 *
 * Parsed by hand rather than with java.net.URI, which rejects real links that browsers open
 * without complaint (an unencoded `|` or `{` in a meeting link's query string, for one).
 */
internal object WebLinks {
    private val WEB_SCHEMES = setOf("https", "http")

    fun isWebLink(value: String?): Boolean {
        val link = value?.trim().orEmpty()
        if (link.isEmpty() || link.any { it.isWhitespace() || it.isISOControl() }) return false
        val separator = link.indexOf("://")
        if (separator <= 0) return false
        if (link.substring(0, separator).lowercase() !in WEB_SCHEMES) return false
        val authority = link.substring(separator + 3).takeWhile { it != '/' && it != '?' && it != '#' }
        val host = authority.substringAfterLast('@').substringBefore(':')
        return host.isNotEmpty()
    }
}
