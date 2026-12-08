package io.nekohasekai.sagernet.fmt

import moe.matsuri.nb4a.SingBoxOptions.DNSRule_DefaultOptions

/**
 * Clash Meta style built-in DNS schemes. A preset only fills the DNS fields the
 * UI exposes; the generated sing-box config still comes from the same builder.
 */
object DnsPreset {

    const val DEFAULT = "default"
    const val ANTI_POLLUTION = "anti_pollution"
    const val FAKE_IP = "fake_ip"
    const val DIRECT_ONLY = "direct_only"
    const val CUSTOM = "custom"

    const val DEFAULT_FAKE_IP_RANGE = "198.18.0.0/15"

    data class Profile(
        val id: String,
        val remoteDns: String,
        val directDns: String,
        val fakeDns: Boolean,
        val fakeIpRange: String,
    )

    private val profiles = listOf(
        Profile(
            DEFAULT,
            "https://8.8.8.8/dns-query",
            "https://223.5.5.5/dns-query",
            fakeDns = true,
            DEFAULT_FAKE_IP_RANGE
        ),
        Profile(
            ANTI_POLLUTION,
            "https://1.1.1.1/dns-query",
            "https://223.5.5.5/dns-query",
            fakeDns = false,
            DEFAULT_FAKE_IP_RANGE
        ),
        Profile(
            FAKE_IP,
            "https://8.8.8.8/dns-query",
            "https://223.5.5.5/dns-query",
            fakeDns = true,
            DEFAULT_FAKE_IP_RANGE
        ),
        Profile(
            DIRECT_ONLY,
            "https://223.5.5.5/dns-query",
            "https://223.5.5.5/dns-query",
            fakeDns = false,
            DEFAULT_FAKE_IP_RANGE
        ),
    )

    fun profile(id: String): Profile? = profiles.firstOrNull { it.id == id }

    fun isBuiltin(id: String): Boolean = profiles.any { it.id == id }

    /** Returns the canonical IPv4 CIDR, or null when the input is not usable. */
    fun normalizeFakeIpRange(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        val parts = value.split('/')
        if (parts.size != 2) return null
        val address = parts[0].trim()
        val prefix = parts[1].trim().toIntOrNull() ?: return null
        if (prefix !in 8..32) return null
        if (!DnsOverride.isIpv4(address)) return null
        val octets = address.split('.').map { it.toInt() }
        val ip = (octets[0] shl 24) or (octets[1] shl 16) or (octets[2] shl 8) or octets[3]
        val mask = if (prefix == 32) -1 else -1 shl (32 - prefix)
        if ((ip and mask) != ip) return null
        return "$address/$prefix"
    }

    fun parseFakeIpFilter(text: String): List<String> =
        text.lineSequence()
            .map { it.substringBefore('#').substringBefore("//").trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { DnsOverride.normalizePattern(it) }
            .distinct()
            .toList()

    /**
     * Domains listed in fake-ip-filter are resolved through the remote DNS
     * instead of receiving a fake address, matching Clash Meta's behavior.
     */
    fun buildFakeIpFilterRules(text: String): List<DNSRule_DefaultOptions> {
        val entries = parseFakeIpFilter(text)
        if (entries.isEmpty()) return emptyList()
        val exact = ArrayList<DNSRule_DefaultOptions>()
        val wildcards = ArrayList<Pair<String, DNSRule_DefaultOptions>>()
        for (pattern in entries) {
            when {
                pattern.startsWith("*.") -> {
                    val suffix = pattern.substring(1)
                    wildcards.add(suffix to rule(domainSuffix = suffix))
                }
                pattern.startsWith("+.") -> {
                    val base = pattern.substring(2)
                    exact.add(rule(domain = base))
                    wildcards.add(".$base" to rule(domainSuffix = ".$base"))
                }
                else -> exact.add(rule(domain = pattern))
            }
        }
        exact.addAll(wildcards.sortedByDescending { it.first.length }.map { it.second })
        return exact
    }

    private fun rule(
        domain: String? = null,
        domainSuffix: String? = null,
    ): DNSRule_DefaultOptions = DNSRule_DefaultOptions().apply {
        if (domain != null) this.domain = listOf(domain)
        if (domainSuffix != null) this.domain_suffix = listOf(domainSuffix)
        query_type = listOf("A", "AAAA")
        server = "dns-remote"
    }

}