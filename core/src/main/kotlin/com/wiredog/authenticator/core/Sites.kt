package com.wiredog.authenticator.core

/** A site the app knows: what it is called and where it signs in. */
class Site(
    val name: String,
    /** Other names it goes by. */
    val names: List<String>,
    /** Sign-in addresses, the main one first. */
    val websites: List<String>,
    val icon: Logo?,
) {
    /** `color` is six hex digits. `ink` draws the logo in dark ink rather than white. */
    class Logo(val slug: String, val color: String, val ink: Boolean)
}

/** The bundled site list, the same file the other platforms use. It is never downloaded by the app. */
class SiteDirectory internal constructor(data: ByteArray?) {
    val sites: List<Site>
    /** Addresses whose subdomains are other people's pages, so only the address itself counts. */
    val exactOnly: Set<String>
    private val byName = HashMap<String, MutableList<Int>>()
    private val byAddress = HashMap<String, MutableList<Int>>()

    init {
        val json = data?.let { parseJson(it).obj }
        sites = json?.get("sites").arr?.map { element ->
            val site = element.obj!!
            Site(
                site["name"].str!!,
                site["names"].arr?.map { it.str!! } ?: emptyList(),
                site["websites"].arr!!.map { it.str!! },
                site["icon"].obj?.let { Site.Logo(it["slug"].str!!, it["color"].str!!, it["ink"].bool ?: false) },
            )
        } ?: emptyList()
        exactOnly = json?.get("exactOnly").arr?.mapNotNull { it.str }?.toSet() ?: emptySet()
        sites.forEachIndexed { i, site ->
            (listOf(site.name) + site.names).map(::key).toSet().filter { it.isNotEmpty() }
                .forEach { byName.getOrPut(it) { mutableListOf() }.add(i) }
            site.websites.firstOrNull()?.let { byAddress.getOrPut(it) { mutableListOf() }.add(i) }
        }
    }

    /**
     * The site an issuer names, by its main address or by a whole name, ignoring case, spaces and punctuation.
     * Null if unknown, or if it could mean two sites.
     */
    fun find(issuer: String): Site? {
        val typed = issuer.trim().lowercase()
        var found: List<Int> = byAddress[typed] ?: byName[key(typed)] ?: emptyList()
        // An issuer that is itself an address only matches a name written the same way: "a.bc" isn't "AB C".
        if (byAddress[typed] == null && Website.normalize(typed) != null) {
            found = found.filter { i -> (listOf(sites[i].name) + sites[i].names).any { it.lowercase() == typed } }
        }
        return if (found.size == 1) sites[found[0]] else null
    }

    /** The logo for a code: by its website first, so renaming a code keeps it, then by name. */
    fun logo(websites: List<String>, name: String): Site.Logo? {
        for (website in websites) {
            var host = website.lowercase()
            while ('.' in host) {
                val found = byAddress[host]
                if (found != null && found.size == 1) sites[found[0]].icon?.let { return it }
                host = host.substringAfter('.')
                // Above this is someone's own page, not the site.
                if (host in exactOnly) break
            }
        }
        return find(name)?.icon
    }

    companion object {
        val shared: SiteDirectory by lazy {
            SiteDirectory(SiteDirectory::class.java.getResourceAsStream("/sites.json")?.use { it.readBytes() })
        }

        /** Letters and numbers only. Letters from other alphabets stay themselves, so a look-alike doesn't match. */
        internal fun key(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }
    }
}

/** What the app can tell without being told: a site in the built-in list, or a name that is itself an address. */
val Entry.automaticWebsites: List<String>
    get() = SiteDirectory.shared.find(issuer)?.websites ?: listOfNotNull(Website.normalize(issuer))

/** The sites AutoFill suggests this code for. */
val Entry.autoFillSites: List<String> get() = Website.offered(websites, automaticWebsites)
