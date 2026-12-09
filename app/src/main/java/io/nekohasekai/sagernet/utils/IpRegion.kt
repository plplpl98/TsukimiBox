package io.nekohasekai.sagernet.utils

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.nekohasekai.sagernet.database.DataStore
import libcore.Libcore
import moe.matsuri.nb4a.utils.Util
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Built-in providers for IP region detection.
 *
 * Every provider is free and key-less, and served over HTTPS so the request can go out
 * unchanged in a release build. Only the country is kept: the tools screen deliberately
 * reports the exit country rather than a full address, which is enough to verify what a
 * node looks like to the outside world.
 */
object IpRegion {

    data class Provider(val id: String, val url: String)

    data class Info(val ip: String, val country: String)

    /** Shown in the same order as `R.array.ip_region_api_values`. */
    val providers = listOf(
        Provider("ipwho_is", "https://ipwho.is/?fields=success,message,ip,country,country_code"),
        Provider("ipapi_co", "https://ipapi.co/json/"),
        Provider("myip_com", "https://api.myip.com"),
    )

    const val CUSTOM_ID = "custom"

    /** Endpoint for [id], or null when the custom slot has no address yet. */
    fun urlFor(id: String, customUrl: String): String? = when (id) {
        CUSTOM_ID -> customUrl.trim().takeIf { it.isNotEmpty() }
        else -> (providers.firstOrNull { it.id == id } ?: providers.first()).url
    }

    /**
     * Blocking lookup; call it off the main thread. Shares one implementation between the
     * tools screen and the stats bar so both report the same endpoint and fields.
     */
    fun fetch(
        url: String,
        id: String,
        timeoutMs: Int = 8000,
        useProxy: Boolean = false,
    ): Info {
        // The app excludes itself from the VPN, so a direct socket reports the phone's own
        // address. Once the service is running, ask through the local mixed inbound instead,
        // which exits through the selected node.
        if (useProxy) {
            val response = Libcore.newHttpClient().apply {
                trySocks5(DataStore.mixedPort)
            }.newRequest().apply {
                setURL(url)
                setUserAgent("TsukimiBox")
            }.execute()
            return parse(id, Util.getStringBox(response.contentString))
        }

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "TsukimiBox")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("HTTP $code")
            return parse(id, body)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Parse a provider response into an IP and a country name.
     *
     * The key aliases cover both the built-in shapes and the common custom ones
     * (`ip`/`query`, `country`/`country_name`), so a user-supplied JSON endpoint works
     * without a provider-specific parser.
     */
    fun parse(id: String, body: String): Info {
        val root = JsonParser.parseString(body).asJsonObject

        when (id) {
            "ipwho_is" -> if (root.bool("success") == false) {
                throw IOException(root.string("message") ?: "ipwho.is: request failed")
            }

            "ipapi_co" -> if (root.bool("error") == true) {
                throw IOException(root.string("reason") ?: "ipapi.co: request failed")
            }
        }

        val ip = root.string("ip", "query", "IP", "ip_address", "ipAddress", "ip_addr")
            ?: throw IOException("response has no ip field")
        val country = root.string(
            "country", "country_name", "countryName", "country_code", "countryCode"
        ) ?: throw IOException("response has no country field")
        return Info(ip, countryName(country))
    }

    /** ipinfo.io reports an ISO code; everything else in the list returns a name already. */
    private fun countryName(value: String): String {
        if (value.length != 2 || !value.all { it.isLetter() }) return value
        val name = Locale("", value.uppercase()).displayCountry
        return name.ifBlank { value }
    }

    private fun JsonObject.string(vararg names: String): String? = names.firstNotNullOfOrNull { name ->
        get(name)?.takeUnless { it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun JsonObject.bool(name: String): Boolean? =
        get(name)?.takeUnless { it.isJsonNull }?.asBoolean
}