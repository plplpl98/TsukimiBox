package io.nekohasekai.sagernet.fmt

import moe.matsuri.nb4a.SingBoxOptions.DNSRule_DefaultOptions

/**
 * Clash Meta style DNS override: answer fixed IP addresses for chosen domains.
 *
 * Stored as plain text, one rule per line:
 * ```
 * example.com 1.2.3.4                 # exact domain
 * *.example.com 1.2.3.4               # subdomains only
 * +.example.com 1.2.3.4, 2001:db8::1  # the domain and its subdomains
 * ```
 * Rules are emitted as sing-box DNS `predefined` actions, so they are answered
 * before fake-ip and before every user DNS rule, just like Clash hosts.
 */
object DnsOverride {

    data class Entry(val pattern: String, val addresses: List<String>, val alias: String? = null)

    data class ParseResult(val entries: List<Entry>, val ignoredLines: Int)

    fun parse(text: String): ParseResult {
        val entries = ArrayList<Entry>()
        var ignored = 0
        for (rawLine in text.lineSequence()) {
            val line = rawLine.substringBefore('#').substringBefore("//").trim()
            if (line.isEmpty()) continue
            val splitIndex = line.indexOfFirst { it.isWhitespace() }
            val rawPattern = if (splitIndex < 0) line else line.substring(0, splitIndex)
            val rawAddresses = if (splitIndex < 0) "" else line.substring(splitIndex + 1)
            val pattern = normalizePattern(rawPattern)
            if (pattern == null) {
                ignored++
                continue
            }
            val addresses = parseAddresses(rawAddresses)
            if (addresses.isNotEmpty()) {
                entries.add(Entry(pattern, addresses))
                continue
            }
            val alias = normalizeAlias(rawAddresses)
            if (alias == null) {
                ignored++
                continue
            }
            entries.add(Entry(pattern, emptyList(), alias))
        }
        return ParseResult(entries, ignored)
    }

    fun parseEntry(pattern: String, addresses: String): Entry? {
        val normalized = normalizePattern(pattern) ?: return null
        val parsed = parseAddresses(addresses)
        if (parsed.isNotEmpty()) return Entry(normalized, parsed)
        val alias = normalizeAlias(addresses) ?: return null
        return Entry(normalized, emptyList(), alias)
    }

    fun serialize(entries: List<Entry>): String = entries.joinToString("\n") { entry ->
        val value = entry.alias ?: entry.addresses.joinToString(", ")
        "${entry.pattern} $value"
    }

    /**
     * Accepts "example.com", "*.example.com" and "+.example.com".
     * Returns the canonical lowercase pattern, or null when it is not a domain.
     */
    fun normalizePattern(raw: String): String? {
        var pattern = raw.trim().lowercase()
        if (pattern.isEmpty()) return null
        while (pattern.endsWith(".")) pattern = pattern.dropLast(1)
        val wildcard = pattern.startsWith("*.")
        val plus = pattern.startsWith("+.")
        // Clash Meta also accepts a bare leading dot: ".example.com" means the domain and its subdomains.
        val leadingDot = !wildcard && !plus && pattern.startsWith(".")
        val base = when {
            wildcard -> pattern.substring(2)
            plus -> pattern.substring(2)
            leadingDot -> pattern.substring(1)
            else -> pattern
        }
        if (base.isEmpty() || base.startsWith('.') || base.endsWith('.')) return null
        if (base.any {
                it.isWhitespace() || it == '/' || it == '*' || it == '+' || it == ',' ||
                    it == '#' || it == ';' || it == ':' || it == '\\'
            }
        ) return null
        return when {
            wildcard -> "*.$base"
            plus || leadingDot -> "+.$base"
            else -> base
        }
    }

    /**
     * Clash Meta domain redirection (`baidu.com google.com`): a hosts value that is not
     * an IP literal is answered as CNAME. Arrays are not supported for aliases.
     */
    fun normalizeAlias(raw: String): String? {
        val value = raw.trim().lowercase()
        if (value.isEmpty()) return null
        if (value.any { it.isWhitespace() || it == ',' || it == ';' || it == '#' }) return null
        var domain = value
        while (domain.endsWith(".")) domain = domain.dropLast(1)
        if (domain.isEmpty() || domain.startsWith(".")) return null
        return normalizePattern(domain)
    }

    fun parseAddresses(raw: String): List<String> {
        return raw.split(',', ' ', '\t', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .filter { isIpLiteral(it) }
    }

    fun isIpLiteral(value: String): Boolean = isIpv4(value) || isIpv6(value)

    internal fun isIpv4(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.length <= 3 &&
                part.all { it.isDigit() } && (part.toIntOrNull() ?: 256) <= 255
        }
    }

    private fun isIpv6(raw: String): Boolean {
        if (raw.isEmpty() || raw.any { it == '%' || it == '/' || it.isWhitespace() }) return false
        var text = raw
        if (text.contains('.')) {
            val lastColon = text.lastIndexOf(':')
            if (lastColon < 0) return false
            if (!isIpv4(text.substring(lastColon + 1))) return false
            // An embedded IPv4 tail occupies two groups in the hex form.
            text = text.substring(0, lastColon + 1) + "0:0"
        }
        if (!text.contains(':')) return false
        fun isGroupList(part: String): Boolean {
            if (part.isEmpty()) return true
            return part.split(':').all { group ->
                group.length in 1..4 && group.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }
            }
        }
        val halves = text.split("::")
        if (halves.size > 2) return false
        if (halves.size == 2) {
            val left = halves[0]
            val right = halves[1]
            if (!isGroupList(left) || !isGroupList(right)) return false
            val count = (if (left.isEmpty()) 0 else left.split(':').size) +
                (if (right.isEmpty()) 0 else right.split(':').size)
            return count <= 7
        }
        val groups = text.split(':')
        if (groups.size != 8) return false
        return groups.all { group ->
            group.length in 1..4 && group.all { c -> c.isDigit() || c.lowercaseChar() in 'a'..'f' }
        }
    }

    fun buildRules(entries: List<Entry>): List<DNSRule_DefaultOptions> {
        // Clash Meta precedence: exact domain > *.domain > +.domain.
        // Rules are matched top down, so the broadest wildcard must come last.
        val exact = ArrayList<DNSRule_DefaultOptions>()
        val wildcards = ArrayList<Pair<String, DNSRule_DefaultOptions>>()
        for (entry in entries) {
            if (entry.addresses.isEmpty() && entry.alias == null) continue
            val pattern = entry.pattern
            val addresses = entry.addresses
            val alias = entry.alias
            when {
                pattern.startsWith("*.") -> {
                    val suffix = pattern.substring(1)
                    wildcards.add(suffix to predefinedRule(domainSuffix = suffix, recordName = "*$suffix", addresses = addresses, alias = alias))
                }
                pattern.startsWith("+.") -> {
                    val base = pattern.substring(2)
                    exact.add(predefinedRule(domain = base, recordName = base, addresses = addresses, alias = alias))
                    wildcards.add(".$base" to predefinedRule(domainSuffix = ".$base", recordName = "*.$base", addresses = addresses, alias = alias))
                }
                else -> exact.add(predefinedRule(domain = pattern, recordName = pattern, addresses = addresses, alias = alias))
            }
        }
        exact.addAll(wildcards.sortedByDescending { it.first.length }.map { it.second })
        return exact
    }

    private fun predefinedRule(
        domain: String? = null,
        domainSuffix: String? = null,
        recordName: String,
        addresses: List<String>,
        alias: String? = null,
    ): DNSRule_DefaultOptions = DNSRule_DefaultOptions().apply {
        if (domain != null) this.domain = listOf(domain)
        if (domainSuffix != null) this.domain_suffix = listOf(domainSuffix)
        action = "predefined"
        query_type = listOf("A", "AAAA")
        answer = if (alias != null) {
            listOf("$recordName. IN CNAME $alias.")
        } else {
            addresses.map { address ->
                val type = if (address.contains(':')) "AAAA" else "A"
                "$recordName. IN $type $address"
            }
        }
    }

}
