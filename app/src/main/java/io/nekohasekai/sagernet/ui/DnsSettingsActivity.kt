package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.databinding.LayoutDnsSettingsBinding
import io.nekohasekai.sagernet.fmt.DnsOverride
import io.nekohasekai.sagernet.fmt.DnsPolicy
import io.nekohasekai.sagernet.fmt.DnsPreset

/**
 * Clash Meta style built-in DNS scheme: presets, upstream servers, Fake-IP and the
 * hosts / nameserver-policy editors in one place.
 */
class DnsSettingsActivity : ThemedActivity() {

    private lateinit var binding: LayoutDnsSettingsBinding
    private var currentPreset = DnsPreset.CUSTOM
    private var updating = false
    private var initialSnapshot = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = LayoutDnsSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            setHomeAsUpIndicator(R.drawable.baseline_arrow_back_24)
        }

        loadValues()
        setupPresetChips()
        setupInputs()

        binding.hostsButton.setOnClickListener {
            startActivity(Intent(this, DnsOverrideActivity::class.java))
        }
        binding.policyButton.setOnClickListener {
            startActivity(Intent(this, DnsPolicyActivity::class.java))
        }

        initialSnapshot = snapshot()
    }

    override fun onResume() {
        super.onResume()
        updateAdvancedLabels()
    }

    override fun requestInitialFocus(): Boolean {
        if (!SagerNet.isTv) return false
        val first = binding.presetGroup.getChildAt(0)
        return first?.requestFocus() ?: binding.remoteInput.requestFocus()
    }

    override fun onPause() {
        super.onPause()
        persist()
    }

    private fun loadValues() {
        updating = true
        binding.remoteInput.setText(DataStore.remoteDns)
        binding.directInput.setText(DataStore.directDns)
        binding.fakeIpSwitch.isChecked = DataStore.enableFakeDns
        binding.fakeIpRangeInput.setText(
            DnsPreset.normalizeFakeIpRange(DataStore.dnsFakeIpRange)
                ?: DnsPreset.DEFAULT_FAKE_IP_RANGE
        )
        binding.fakeIpFilterInput.setText(DataStore.dnsFakeIpFilter)
        binding.dnsRoutingSwitch.isChecked = DataStore.enableDnsRouting
        currentPreset = DataStore.dnsPreset.takeIf { DnsPreset.isBuiltin(it) } ?: DnsPreset.CUSTOM
        renderPreset()
        renderFakeIpFields()
        updating = false
    }

    private fun setupInputs() {
        binding.remoteInput.doAfterTextChanged { if (!updating) markCustom() }
        binding.directInput.doAfterTextChanged { if (!updating) markCustom() }
        binding.fakeIpRangeInput.doAfterTextChanged { if (!updating) markCustom() }
        binding.fakeIpFilterInput.doAfterTextChanged { if (!updating) markCustom() }
        binding.fakeIpSwitch.setOnCheckedChangeListener { _, _ ->
            if (updating) return@setOnCheckedChangeListener
            markCustom()
            renderFakeIpFields()
        }
    }

    private fun setupPresetChips() {
        binding.presetGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (updating) return@setOnCheckedStateChangeListener
            val checked = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            applyPreset(presetForChip(checked))
        }
    }

    private fun presetForChip(chipId: Int): String = when (chipId) {
        R.id.chipDefault -> DnsPreset.DEFAULT
        R.id.chipAntiPollution -> DnsPreset.ANTI_POLLUTION
        R.id.chipFakeIp -> DnsPreset.FAKE_IP
        R.id.chipDirectOnly -> DnsPreset.DIRECT_ONLY
        else -> DnsPreset.CUSTOM
    }

    private fun chipForPreset(preset: String): Int = when (preset) {
        DnsPreset.DEFAULT -> R.id.chipDefault
        DnsPreset.ANTI_POLLUTION -> R.id.chipAntiPollution
        DnsPreset.FAKE_IP -> R.id.chipFakeIp
        DnsPreset.DIRECT_ONLY -> R.id.chipDirectOnly
        else -> R.id.chipCustom
    }

    private fun renderPreset() {
        updating = true
        binding.presetGroup.check(chipForPreset(currentPreset))
        updating = false
    }

    private fun applyPreset(preset: String) {
        currentPreset = preset
        val profile = DnsPreset.profile(preset)
        if (profile != null) {
            updating = true
            binding.remoteInput.setText(profile.remoteDns)
            binding.directInput.setText(profile.directDns)
            binding.fakeIpSwitch.isChecked = profile.fakeDns
            binding.fakeIpRangeInput.setText(profile.fakeIpRange)
            binding.fakeIpRangeLayout.error = null
            updating = false
            renderFakeIpFields()
        }
    }

    private fun markCustom() {
        if (currentPreset == DnsPreset.CUSTOM) return
        currentPreset = DnsPreset.CUSTOM
        renderPreset()
    }

    private fun renderFakeIpFields() {
        val enabled = binding.fakeIpSwitch.isChecked
        binding.fakeIpRangeLayout.isEnabled = enabled
        binding.fakeIpFilterLayout.isEnabled = enabled
        val alpha = if (enabled) 1f else 0.45f
        binding.fakeIpRangeLayout.alpha = alpha
        binding.fakeIpFilterLayout.alpha = alpha
    }

    private fun snapshot(): String = buildString {
        append(binding.remoteInput.text?.toString()?.trim().orEmpty())
        append('\n')
        append(binding.directInput.text?.toString()?.trim().orEmpty())
        append('\n')
        append(binding.fakeIpSwitch.isChecked)
        append('\n')
        append(binding.fakeIpRangeInput.text?.toString()?.trim().orEmpty())
        append('\n')
        append(binding.fakeIpFilterInput.text?.toString()?.trim().orEmpty())
        append('\n')
        append(binding.dnsRoutingSwitch.isChecked)
        append('\n')
        append(currentPreset)
    }

    private fun persist() {
        var remote = binding.remoteInput.text?.toString()?.trim().orEmpty()
            .ifBlank { DataStore.remoteDns }
        var direct = binding.directInput.text?.toString()?.trim().orEmpty()
            .ifBlank { DataStore.directDns }
        if (!isValidDnsServer(remote)) {
            binding.remoteLayout.error = getString(R.string.dns_policy_invalid_address)
            Toast.makeText(this, R.string.dns_policy_invalid_address, Toast.LENGTH_SHORT).show()
            remote = DataStore.remoteDns
            binding.remoteInput.setText(remote)
        } else {
            binding.remoteLayout.error = null
        }
        if (!isValidDnsServer(direct)) {
            binding.directLayout.error = getString(R.string.dns_policy_invalid_address)
            Toast.makeText(this, R.string.dns_policy_invalid_address, Toast.LENGTH_SHORT).show()
            direct = DataStore.directDns
            binding.directInput.setText(direct)
        } else {
            binding.directLayout.error = null
        }

        val rawRange = binding.fakeIpRangeInput.text?.toString()?.trim().orEmpty()
        val parsedRange = DnsPreset.normalizeFakeIpRange(rawRange)
        val range = if (parsedRange == null) {
            binding.fakeIpRangeLayout.error = getString(R.string.dns_fake_ip_range_invalid)
            Toast.makeText(this, R.string.dns_fake_ip_range_invalid, Toast.LENGTH_SHORT).show()
            val fallback = DnsPreset.normalizeFakeIpRange(DataStore.dnsFakeIpRange)
                ?: DnsPreset.DEFAULT_FAKE_IP_RANGE
            binding.fakeIpRangeInput.setText(fallback)
            fallback
        } else {
            binding.fakeIpRangeLayout.error = null
            parsedRange
        }

        DataStore.remoteDns = remote
        DataStore.directDns = direct
        DataStore.enableFakeDns = binding.fakeIpSwitch.isChecked
        DataStore.dnsFakeIpRange = range
        DataStore.dnsFakeIpFilter = binding.fakeIpFilterInput.text?.toString()?.trim().orEmpty()
        DataStore.enableDnsRouting = binding.dnsRoutingSwitch.isChecked
        DataStore.dnsPreset = currentPreset

        val now = snapshot()
        if (now != initialSnapshot) {
            initialSnapshot = now
            if (DataStore.serviceState.started) SagerNet.reloadService()
        }
    }

    private fun isValidDnsServer(value: String): Boolean =
        value.isNotBlank() && value.none { it.isWhitespace() } && !DnsPolicy.isBuiltinTarget(value)

    private fun updateAdvancedLabels() {
        val hosts = DnsOverride.parse(DataStore.dnsOverride).entries.size
        binding.hostsButton.text = if (hosts == 0) {
            getString(R.string.dns_hosts)
        } else {
            getString(R.string.dns_hosts_with_count, hosts)
        }
        val policy = DnsPolicy.parse(DataStore.dnsPolicy).entries.size
        binding.policyButton.text = if (policy == 0) {
            getString(R.string.dns_policy)
        } else {
            getString(R.string.dns_policy_with_count, policy)
        }
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

}