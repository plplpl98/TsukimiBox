package io.nekohasekai.sagernet.fmt

import moe.matsuri.nb4a.SingBoxOptions.DNSRule_DefaultOptions

/**
 * Clash Meta `dns.nameserver-policy`: resolve chosen domains through a specific DNS server.
 *
 * Stored as plain text, one rule per line:
 * ```
 * cn.example.com direct
 * *.example.com https://1.1.1.1/dns-query
 * +.corp.example local
 * ```
 * The target is `remote`, `direct`, `local`, or a DNS address (IP, udp://, tcp://, tls://, https://, h3://).
 */
object DnsPolicy {

    const val REMOTE = "remote"
    const val DIRECT = "direct"
    const val LOCAL = "local"

    data class Entry(val pattern: String, val target: String)

    data class ParseResult(val entries: List<Entry>, val ignoredLines: Int)

    fun parse(text: String): ParseResult {
        val entries = ArrayList<Entry>()
        var ignored = 0
        for (rawLine in text.lineSequence()) {
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val splitIndex = line.indexOfFirst { it.isWhitespace() }
            if (splitIndex < 0) {
                ignored++
                continue
            }
            val entry = parseEntry(line.substring(0, splitIndex), line.substring(splitIndex + 1))
            if (entry == null) ignored++ else entries.add(entry)
        }
        return ParseResult(entries, ignored)
    }

    fun parseEntry(pattern: String, target: String): Entry? {
        val normalized = DnsOverride.normalizePattern(pattern) ?: return null
        val normalizedTarget = normalizeTarget(target) ?: return null
        return Entry(normalized, normalizedTarget)
    }

    fun serialize(entries: List<Entry>): String =
        entries.joinToString("\n") { "${it.pattern} ${it.target}" }

    fun isBuiltinTarget(target: String): Boolean =
        target == REMOTE || target == DIRECT || target == LOCAL

    fun normalizeTarget(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty() || value.any { it.isWhitespace() }) return null
        when (value.lowercase()) {
            REMOTE, DIRECT, LOCAL -> return value.lowercase()
        }
        val scheme = if (value.contains("://")) value.substringBefore("://").lowercase() else ""
        if (scheme.isNotEmpty() && scheme !in setOf("udp", "tcp", "tls", "https", "h3", "quic")) return null
        val address = if (scheme.isEmpty()) value else value.substringAfter("://")
        if (address.isEmpty() || address.any { it.isWhitespace() }) return null
        if (scheme.isEmpty() && !DnsOverride.isIpLiteral(address)) return null
        return value
    }

    /**
     * Same precedence as hosts: exact domains first, then narrower wildcards,
     * because sing-box evaluates DNS rules top down.
     */
    fun buildRules(entries: List<Entry>, tagOf: (String) -> String): List<DNSRule_DefaultOptions> {
        val exact = ArrayList<DNSRule_DefaultOptions>()
        val wildcards = ArrayList<Pair<String, DNSRule_DefaultOptions>>()
        for (entry in entries) {
            val server = tagOf(entry.target)
            when {
                entry.pattern.startsWith("*.") -> {
                    val suffix = entry.pattern.substring(1)
                    wildcards.add(suffix to rule(domainSuffix = suffix, server = server))
                }
                entry.pattern.startsWith("+.") -> {
                    val base = entry.pattern.substring(2)
                    exact.add(rule(domain = base, server = server))
                    wildcards.add(".$base" to rule(domainSuffix = ".$base", server = server))
                }
                else -> exact.add(rule(domain = entry.pattern, server = server))
            }
        }
        exact.addAll(wildcards.sortedByDescending { it.first.length }.map { it.second })
        return exact
    }

    private fun rule(
        domain: String? = null,
        domainSuffix: String? = null,
        server: String,
    ): DNSRule_DefaultOptions = DNSRule_DefaultOptions().apply {
        if (domain != null) this.domain = listOf(domain)
        if (domainSuffix != null) this.domain_suffix = listOf(domainSuffix)
        this.server = server
    }

}
