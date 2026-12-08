package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.preference.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.EditTextPreferenceModifiers
import io.nekohasekai.sagernet.fmt.DnsOverride
import io.nekohasekai.sagernet.fmt.DnsPolicy
import io.nekohasekai.sagernet.fmt.DnsPreset
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.utils.Theme
import io.nekohasekai.sagernet.widget.ListListener
import moe.matsuri.nb4a.ui.*

class SettingsPreferenceFragment : TvPreferenceFragmentCompat() {

    private lateinit var isProxyApps: SwitchPreference

    private lateinit var globalCustomConfig: EditConfigPreference


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        listView.layoutManager = FixedLinearLayoutManager(listView)
        listView.clipToPadding = false
        ViewCompat.setOnApplyWindowInsetsListener(listView, ListListener)
    }

    private fun updateOverrideHostsSummary(preference: Preference) {
        val count = DnsOverride.parse(DataStore.dnsOverride).entries.size
        preference.summary = if (count == 0) {
            getString(R.string.override_hosts_empty)
        } else {
            getString(R.string.override_hosts_summary, count)
        }
    }

    private fun updateOverrideDnsPolicySummary(preference: Preference) {
        val count = DnsPolicy.parse(DataStore.dnsPolicy).entries.size
        preference.summary = if (count == 0) {
            getString(R.string.override_dns_policy_empty)
        } else {
            getString(R.string.override_dns_policy_summary, count)
        }
    }

    private fun updateOverrideListenSummary(preference: Preference) {
        preference.summary = if (DataStore.allowAccess) {
            getString(R.string.override_listen_summary_lan, DataStore.mixedPort)
        } else {
            getString(R.string.override_listen_summary, DataStore.mixedPort)
        }
    }

    private fun dnsPresetLabel(id: String): String = getString(
        when (id) {
            DnsPreset.ANTI_POLLUTION -> R.string.dns_preset_anti_pollution
            DnsPreset.FAKE_IP -> R.string.dns_preset_fake_ip
            DnsPreset.DIRECT_ONLY -> R.string.dns_preset_direct_only
            DnsPreset.CUSTOM -> R.string.dns_preset_custom
            else -> R.string.dns_preset_default
        }
    )

    private fun updateOverrideDnsSummary(preference: Preference) {
        preference.summary = getString(
            R.string.override_dns_summary,
            dnsPresetLabel(DataStore.dnsPreset)
        )
    }

    private val reloadListener = Preference.OnPreferenceChangeListener { _, _ ->
        needReload()
        true
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.preferenceDataStore = DataStore.configurationStore
        DataStore.initGlobal()
        addPreferencesFromResource(R.xml.global_preferences)

        val root = preferenceScreen
        for (i in 0 until root.preferenceCount) {
            (root.getPreference(i) as? CollapsiblePreferenceCategory)?.applyInitialState()
        }

        val appLanguage = findPreference<SimpleMenuPreference>(Key.APP_LANGUAGE)
        if (appLanguage != null) {
            appLanguage.value = DataStore.appLanguage
            appLanguage.setOnPreferenceChangeListener { _, newValue ->
                val lang = newValue as String
                DataStore.appLanguage = lang
                val localeList = if (lang.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(lang)
                }
                AppCompatDelegate.setApplicationLocales(localeList)
                true
            }
        }

        val appTheme = findPreference<ColorPickerPreference>(Key.APP_THEME)!!
        appTheme.setOnPreferenceChangeListener { _, newTheme ->
            if (DataStore.serviceState.started) {
                SagerNet.reloadService()
            }
            val theme = Theme.getTheme(newTheme as Int)
            app.setTheme(theme)
            requireActivity().apply {
                setTheme(theme)
                ActivityCompat.recreate(this)
            }
            true
        }

        val nightTheme = findPreference<SimpleMenuPreference>(Key.NIGHT_THEME)!!
        nightTheme.setOnPreferenceChangeListener { _, newTheme ->
            Theme.currentNightMode = (newTheme as String).toInt()
            Theme.applyNightTheme()
            true
        }
        val dynamicColor = findPreference<SwitchPreference>(Key.DYNAMIC_COLOR)
        dynamicColor?.setOnPreferenceChangeListener { _, newValue ->
            DataStore.dynamicColor = newValue as Boolean
            requireActivity().recreate()
            true
        }
        val liquidGlass = findPreference<SwitchPreference>(Key.LIQUID_GLASS)
        liquidGlass?.setOnPreferenceChangeListener { _, newValue ->
            DataStore.liquidGlass = newValue as Boolean
            requireActivity().recreate()
            true
        }
        val mixedPort = findPreference<EditTextPreference>(Key.MIXED_PORT)!!
        val serviceMode = findPreference<Preference>(Key.SERVICE_MODE)!!
        val allowAccess = findPreference<Preference>(Key.ALLOW_ACCESS)!!
        val appendHttpProxy = findPreference<SwitchPreference>(Key.APPEND_HTTP_PROXY)!!

        val showDirectSpeed = findPreference<SwitchPreference>(Key.SHOW_DIRECT_SPEED)!!
        val ipv6Mode = findPreference<Preference>(Key.IPV6_MODE)!!
        val trafficSniffing = findPreference<Preference>(Key.TRAFFIC_SNIFFING)!!

        val bypassLan = findPreference<SwitchPreference>(Key.BYPASS_LAN)!!
        val bypassLanInCore = findPreference<SwitchPreference>(Key.BYPASS_LAN_IN_CORE)!!
        val rootTrafficTakeover = findPreference<SwitchPreference>(Key.ROOT_TRAFFIC_TAKEOVER)
        val shareVpnHotspot = findPreference<SwitchPreference>(Key.SHARE_VPN_HOTSPOT)

        val overrideHosts = findPreference<Preference>(Key.OVERRIDE_HOSTS)
        overrideHosts?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), DnsOverrideActivity::class.java))
            true
        }
        overrideHosts?.let { updateOverrideHostsSummary(it) }
        val overrideDns = findPreference<Preference>(Key.OVERRIDE_DNS)
        overrideDns?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), DnsSettingsActivity::class.java))
            true
        }
        overrideDns?.let { updateOverrideDnsSummary(it) }
        val overrideDnsPolicy = findPreference<Preference>(Key.OVERRIDE_DNS_POLICY)
        overrideDnsPolicy?.setOnPreferenceClickListener {
            startActivity(Intent(requireContext(), DnsPolicyActivity::class.java))
            true
        }
        overrideDnsPolicy?.let { updateOverrideDnsPolicySummary(it) }
        val overrideRules = findPreference<Preference>(Key.OVERRIDE_RULES)
        overrideRules?.setOnPreferenceClickListener {
            (requireActivity() as? MainActivity)?.displayFragmentWithId(R.id.nav_route)
            true
        }
        findPreference<Preference>(Key.OVERRIDE_LISTEN)?.let { updateOverrideListenSummary(it) }
        findPreference<Preference>(Key.OVERRIDE_SYSTEM_DNS)?.let {
            it.summary = getString(R.string.override_system_dns_summary)
        }

        val logLevel = findPreference<LongClickListPreference>(Key.LOG_LEVEL)!!
        val mtu = findPreference<MTUPreference>(Key.MTU)!!
        globalCustomConfig = findPreference(Key.GLOBAL_CUSTOM_CONFIG)!!
        globalCustomConfig.useConfigStore(Key.GLOBAL_CUSTOM_CONFIG)

        logLevel.dialogLayoutResource = R.layout.layout_loglevel_help
        logLevel.setOnPreferenceChangeListener { _, _ ->
            needRestart()
            true
        }
        logLevel.setOnLongClickListener {
            if (context == null) return@setOnLongClickListener true

            val view = EditText(context).apply {
                inputType = EditorInfo.TYPE_CLASS_NUMBER
                var size = DataStore.logBufSize
                if (size == 0) size = 50
                setText(size.toString())
            }

            MaterialAlertDialogBuilder(requireContext()).setTitle("Log buffer size (kb)")
                .setView(view)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    DataStore.logBufSize = view.text.toString().toInt()
                    if (DataStore.logBufSize <= 0) DataStore.logBufSize = 50
                    needRestart()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }

        mixedPort.setOnBindEditTextListener(EditTextPreferenceModifiers.Port)

        val metedNetwork = findPreference<Preference>(Key.METERED_NETWORK)!!
        if (Build.VERSION.SDK_INT < 28) {
            metedNetwork.remove()
        }
        isProxyApps = findPreference(Key.PROXY_APPS)!!
        isProxyApps.setOnPreferenceChangeListener { _, newValue ->
            startActivity(Intent(activity, AppManagerActivity::class.java))
            if (newValue as Boolean) DataStore.dirty = true
            newValue
        }

        val profileTrafficStatistics =
            findPreference<SwitchPreference>(Key.PROFILE_TRAFFIC_STATISTICS)!!
        val speedInterval = findPreference<SimpleMenuPreference>(Key.SPEED_INTERVAL)!!
        profileTrafficStatistics.isEnabled = speedInterval.value.toString() != "0"
        speedInterval.setOnPreferenceChangeListener { _, newValue ->
            profileTrafficStatistics.isEnabled = newValue.toString() != "0"
            needReload()
            true
        }

        val tunImplementation = findPreference<SimpleMenuPreference>(Key.TUN_IMPLEMENTATION)!!
        val resolveDestination = findPreference<SwitchPreference>(Key.RESOLVE_DESTINATION)!!
        val acquireWakeLock = findPreference<SwitchPreference>(Key.ACQUIRE_WAKE_LOCK)!!
        val enableClashAPI = findPreference<SwitchPreference>(Key.ENABLE_CLASH_API)!!

        fun updateModeDependentPreferences(mode: String) {
            rootTrafficTakeover?.isEnabled = mode == Key.MODE_VPN || mode == Key.MODE_ROOT
            rootTrafficTakeover?.summary = requireContext().getString(
                if (mode == Key.MODE_ROOT) {
                    R.string.root_traffic_takeover_summary_root
                } else {
                    R.string.root_traffic_takeover_summary
                }
            )
            shareVpnHotspot?.isEnabled = mode == Key.MODE_VPN || mode == Key.MODE_ROOT
            appendHttpProxy.isEnabled = mode == Key.MODE_VPN
            // TUN implementation is selectable again (upstream behaviour); changing it reloads the service.
            tunImplementation.isEnabled = true
        }
        updateModeDependentPreferences(DataStore.serviceMode)

        serviceMode.setOnPreferenceChangeListener { _, newValue ->
            if (DataStore.serviceState.started) SagerNet.stopService()
            updateModeDependentPreferences(newValue as String)
            true
        }

        enableClashAPI.setOnPreferenceChangeListener { _, newValue ->
            (activity as MainActivity?)?.refreshNavMenu(newValue as Boolean)
            needReload()
            true
        }

        mixedPort.onPreferenceChangeListener = reloadListener
        appendHttpProxy.onPreferenceChangeListener = reloadListener
        showDirectSpeed.onPreferenceChangeListener = reloadListener
        trafficSniffing.onPreferenceChangeListener = reloadListener
        bypassLan.onPreferenceChangeListener = reloadListener
        bypassLanInCore.onPreferenceChangeListener = reloadListener
        rootTrafficTakeover?.onPreferenceChangeListener = reloadListener
        shareVpnHotspot?.onPreferenceChangeListener = reloadListener
        mtu.onPreferenceChangeListener = reloadListener

        ipv6Mode.onPreferenceChangeListener = reloadListener
        allowAccess.onPreferenceChangeListener = reloadListener

        resolveDestination.onPreferenceChangeListener = reloadListener
        tunImplementation.onPreferenceChangeListener = reloadListener
        acquireWakeLock.onPreferenceChangeListener = reloadListener
        globalCustomConfig.onPreferenceChangeListener = reloadListener
    }

    override fun onResume() {
        super.onResume()

        if (::isProxyApps.isInitialized) {
            isProxyApps.isChecked = DataStore.proxyApps
        }
        if (::globalCustomConfig.isInitialized) {
            globalCustomConfig.notifyChanged()
        }
        findPreference<Preference>(Key.OVERRIDE_HOSTS)?.let { updateOverrideHostsSummary(it) }
        findPreference<Preference>(Key.OVERRIDE_DNS)?.let { updateOverrideDnsSummary(it) }
        findPreference<Preference>(Key.OVERRIDE_DNS_POLICY)?.let { updateOverrideDnsPolicySummary(it) }
        findPreference<Preference>(Key.OVERRIDE_LISTEN)?.let { updateOverrideListenSummary(it) }
    }

}