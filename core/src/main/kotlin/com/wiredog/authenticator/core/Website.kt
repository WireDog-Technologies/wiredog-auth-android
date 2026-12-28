package com.wiredog.authenticator.core

/** The web addresses AutoFill suggests a code for. */
object Website {
    private const val ALLOWED = "abcdefghijklmnopqrstuvwxyz0123456789-"

    /** The bare host, such as `example.com`, from what a person typed or a file holds. Null if it isn't one. */
    fun normalize(text: String): String? {
        val typed = text.trim().lowercase()
        // An email address names the mail provider, not the site.
        if (typed.isEmpty() || typed.length > 2048 || '@' in typed) return null
        val rest = if ("://" in typed) typed.substringAfter("://") else typed
        var host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val colon = host.indexOf(':')
        if (colon >= 0) {
            if (!host.substring(colon + 1).all { it in '0'..'9' }) return null
            host = host.substring(0, colon)
        }
        if (host.startsWith("www.") && '.' in host.drop(4)) host = host.drop(4)
        val labels = host.split('.')
        // Plain letters only, so a look-alike letter from another alphabet can't pass for a real site.
        val good = host.length <= 253 && labels.size >= 2 && labels.last().any { it.isLetter() } &&
            labels.all { label ->
                label.isNotEmpty() && label.length <= 63 && label.all { it in ALLOWED } &&
                    label.first() != '-' && label.last() != '-'
            }
        return if (good) host else null
    }

    /** Each one as a bare host, in order, without repeats or anything that isn't an address. */
    fun clean(texts: List<String>): List<String> = texts.mapNotNull(::normalize).distinct()

    /** The addresses to offer a code on: the ones stored, or else the ones worked out from the site's name. */
    fun offered(stored: List<String>, automatic: List<String>): List<String> = clean(stored).ifEmpty { automatic }

    /** What to store for the addresses a person typed. Null if one of them isn't an address. Blank ones are ignored. */
    fun choice(typed: List<String>, automatic: List<String>): List<String>? {
        val filled = typed.filter { it.isNotBlank() }
        if (filled.any { normalize(it) == null }) return null
        val hosts = clean(filled)
        // What the app would work out anyway isn't stored, so it keeps following the site's name.
        return if (hosts.toSet() == automatic.toSet()) emptyList() else hosts
    }

    /** The first of `sites` that one of the addresses covers. */
    fun match(sites: List<String>, addresses: List<String>): String? = sites.firstOrNull { covers(it, addresses) }

    /**
     * True for one of the addresses or a subdomain of one. A look-alike such as "github.com.example" isn't, and
     * neither is a subdomain where people publish their own pages.
     */
    fun covers(site: String, addresses: List<String>): Boolean {
        val lower = site.lowercase()
        val exactOnly = SiteDirectory.shared.exactOnly
        return addresses.any { lower == it || lower == "www.$it" || (it !in exactOnly && lower.endsWith(".$it")) }
    }
}
