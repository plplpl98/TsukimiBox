package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.databinding.LayoutNetworkBinding
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.onIoDispatcher
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnLifecycleDispatcher
import io.nekohasekai.sagernet.utils.IpRegion
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class NetworkFragment : NamedFragment(R.layout.layout_network) {

    private lateinit var binding: LayoutNetworkBinding

    override fun name0() = app.getString(R.string.tools_network)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding = LayoutNetworkBinding.bind(view)
        binding.stunTest.setOnClickListener {
            startActivity(Intent(requireContext(), StunActivity::class.java))
        }
        binding.ipRegionCheck.setOnClickListener { checkIpRegion() }

        if (SagerNet.isTv) {
            // Selectable text takes focus on some TV builds and would trap the D-pad on the
            // result instead of leaving it on the one actionable control.
            binding.ipRegionResult.setTextIsSelectable(false)
        }
    }

    override fun focusContent(): Boolean =
        view?.findViewById<View>(R.id.stunTest)?.requestFocus() == true

    /**
     * Looks up the public IP and its country through the current connection.
     *
     * The request goes through the VPN when it is running, so the result is the exit node's
     * country, which is exactly what the user wants to verify after connecting.
     */
    private fun checkIpRegion() {
        binding.ipRegionCheck.isEnabled = false
        binding.ipRegionResult.visibility = View.VISIBLE
        binding.ipRegionResult.text = getString(R.string.ip_region_checking)

        runOnLifecycleDispatcher {
            val result = try {
                onIoDispatcher { detectIpRegion() }
            } catch (e: Exception) {
                getString(R.string.ip_region_failed, e.readableMessage)
            }
            onMainDispatcher {
                if (view == null) return@onMainDispatcher
                binding.ipRegionCheck.isEnabled = true
                binding.ipRegionResult.text = result
            }
        }
    }

    private fun detectIpRegion(): String {
        val id = DataStore.ipRegionApi
        val url = IpRegion.urlFor(id, DataStore.ipRegionCustomUrl)
            ?: throw IOException(getString(R.string.ip_region_custom_url_empty))

        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT
            readTimeout = TIMEOUT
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

            val info = IpRegion.parse(id, body)
            return getString(
                R.string.ip_region_result,
                info.ip,
                info.country.ifBlank { getString(R.string.ip_region_unknown) },
            )
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val TIMEOUT = 8000
    }
}