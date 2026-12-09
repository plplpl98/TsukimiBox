package io.nekohasekai.sagernet.ui.settings

import android.content.Context
import android.content.Intent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.ActivityCompat
import androidx.core.os.LocaleListCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.bg.RootRouteController
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.ktx.needRestart
import io.nekohasekai.sagernet.ktx.snackbar
import io.nekohasekai.sagernet.ui.AppManagerActivity
import io.nekohasekai.sagernet.ui.DnsOverrideActivity
import io.nekohasekai.sagernet.ui.DnsPolicyActivity
import io.nekohasekai.sagernet.ui.DnsSettingsActivity
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.utils.Theme
import io.nekohasekai.sagernet.utils.TvScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Applies changes requested by the settings list.
 *
 * All persistence and all cross-setting behaviour lives here, and nowhere else. This is the
 * single replacement for the 300-line `onCreatePreferences` that used to interleave
 * `findPreference` lookups, listener lambdas and mode-dependent enabling, and it is
 * deliberately a plain class rather than a fragment method so the rules can be tested without
 * inflating a preference hierarchy.
 *
 * Two rules of the old screen are preserved exactly, because other parts of the app depend on
 * them:
 *
 * - Changing the theme reapplies it to the app and the activity and recreates the activity,
 *   and reloads the running service so the notification picks up the new colours.
 * - Changing the language applies it through [AppCompatDelegate] rather than restarting.
 */
class SettingsController(private val fragment: Fragment) {

    private val context: Context get() = fragment.requireContext()

    /** Actions the list cannot perform by itself. */
    interface Host {
        /** Rebuild the catalog and redraw the list, e.g. after a value changed. */
        fun refreshSettings()
    }

    private val host: Host get() = fragment as Host

    fun toggle(item: SettingsItem.Toggle, checked: Boolean) {
        when (item.key) {
            // `persistAcrossReboot` is a read-only delegate over the config store; the setter
            // is the mutable `var` underneath it.
            Key.PERSIST_ACROSS_REBOOT -> DataStore.persistAcrossRebootValue = checked
            Key.PROXY_APPS -> {
                DataStore.proxyApps = checked
                // The app list is where the user actually picks the apps; the switch only
                // arms the feature.
                context.startActivity(Intent(context, AppManagerActivity::class.java))
            }

            Key.ROOT_TRAFFIC_TAKEOVER -> DataStore.rootTrafficTakeover = checked
            Key.SHARE_VPN_HOTSPOT -> if (!checked) {
                DataStore.shareVpnHotspot = false
            } else {
                // Hotspot sharing is implemented with `su`; verify before persisting the
                // switch so a non-rooted VPN-mode device gets an explanation instead of a
                // setting that silently does nothing.
                fragment.viewLifecycleOwner.lifecycleScope.launch {
                    val granted = withContext(Dispatchers.IO) {
                        RootRouteController.hasRootAccess()
                    }
                    if (granted) {
                        DataStore.shareVpnHotspot = true
                        fragment.needReload()
                    } else {
                        fragment.snackbar(R.string.share_vpn_hotspot_no_root).show()
                    }
                    host.refreshSettings()
                }
                return
            }
            Key.BYPASS_LAN -> DataStore.bypassLan = checked
            Key.BYPASS_LAN_IN_CORE -> DataStore.bypassLanInCore = checked
            Key.RESOLVE_DESTINATION -> DataStore.resolveDestination = checked
            Key.APPEND_HTTP_PROXY -> DataStore.appendHttpProxy = checked
            Key.ALLOW_ACCESS -> DataStore.allowAccess = checked
            Key.ACQUIRE_WAKE_LOCK -> DataStore.acquireWakeLock = checked
            Key.METERED_NETWORK -> DataStore.meteredNetwork = checked
            Key.SHOW_DIRECT_SPEED -> DataStore.showDirectSpeed = checked
            Key.PROFILE_TRAFFIC_STATISTICS -> DataStore.profileTrafficStatistics = checked
            SettingsCatalog.KEY_SHOW_GROUP_IN_NOTIFICATION ->
                DataStore.showGroupInNotification = checked

            Key.ALWAYS_SHOW_ADDRESS -> DataStore.alwaysShowAddress = checked
            Key.NETWORK_CHANGE_RESET_CONNECTIONS -> DataStore.networkChangeResetConnections = checked
            Key.WAKE_RESET_CONNECTIONS -> DataStore.wakeResetConnections = checked
            Key.GLOBAL_ALLOW_INSECURE -> DataStore.globalAllowInsecure = checked
            Key.ALLOW_INSECURE_ON_REQUEST -> DataStore.allowInsecureOnRequest = checked
            Key.SHOW_BOTTOM_BAR -> DataStore.showBottomBar = checked

            Key.DYNAMIC_COLOR -> {
                DataStore.dynamicColor = checked
                // Dynamic colour is applied while the activity is created, so it must be
                // recreated to take effect.
                fragment.requireActivity().recreate()
                return
            }

            
            Key.ENABLE_CLASH_API -> {
                DataStore.enableClashAPI = checked
                (fragment.activity as? MainActivity)?.refreshNavMenu(checked)
            }

            else -> return
        }

        if (item.requiresReload) fragment.needReload()
        host.refreshSettings()
    }

    fun activate(item: SettingsItem) {
        when (item.key) {
            Key.SERVICE_MODE -> {
                // The row is a Choice; handled in onChoiceSelected.
            }

            Key.MTU -> showMtuDialog()

            Key.MIXED_PORT -> showPortDialog(item)

            Key.CONNECTION_TEST_URL -> showTextDialog(
                item, DataStore.connectionTestURL
            ) { value ->
                DataStore.connectionTestURL = value
            }

            Key.IP_REGION_CUSTOM_URL -> showTextDialog(
                item, DataStore.ipRegionCustomUrl
            ) { value ->
                DataStore.ipRegionCustomUrl = normalizeUrl(value)
            }

            Key.GLOBAL_CUSTOM_CONFIG -> showCustomConfigDialog()

            Key.OVERRIDE_HOSTS -> context.startActivity(
                Intent(context, DnsOverrideActivity::class.java)
            )

            Key.OVERRIDE_DNS -> context.startActivity(
                Intent(context, DnsSettingsActivity::class.java)
            )

            Key.OVERRIDE_DNS_POLICY -> context.startActivity(
                Intent(context, DnsPolicyActivity::class.java)
            )

            Key.OVERRIDE_SYSTEM_DNS -> fragment.snackbar(R.string.override_system_dns_summary)
                .show()

            Key.LOG_LEVEL -> showLogBufferDialog()

            else -> Unit
        }
    }

    fun selectChoice(item: SettingsItem.Choice, index: Int) {
        val value = item.values.getOrNull(index) ?: return
        when (item.key) {
            Key.NIGHT_THEME -> {
                DataStore.nightTheme = value.toIntOrNull() ?: 0
                Theme.currentNightMode = DataStore.nightTheme
                Theme.applyNightTheme()
            }

            Key.SERVICE_MODE -> {
                if (DataStore.serviceState.started) SagerNet.stopService()
                DataStore.serviceMode = value
            }

            Key.TUN_IMPLEMENTATION -> DataStore.tunImplementation = value.toIntOrNull() ?: 0
            Key.TRAFFIC_SNIFFING -> DataStore.trafficSniffing = value.toIntOrNull() ?: 1
            Key.IPV6_MODE -> DataStore.ipv6Mode = value.toIntOrNull() ?: 0
            Key.RULES_PROVIDER -> DataStore.rulesProvider = value.toIntOrNull() ?: 0
            Key.SPEED_INTERVAL -> DataStore.speedInterval = value.toIntOrNull() ?: 0
            Key.LOG_LEVEL -> DataStore.logLevel = value.toIntOrNull() ?: 0
            Key.APP_TLS_VERSION -> DataStore.appTLSVersion = value
            Key.IP_REGION_API -> DataStore.ipRegionApi = value
            Key.CONNECTION_TEST_TIMEOUT ->
                DataStore.connectionTestTimeout = value.toIntOrNull() ?: 3000

            SettingsCatalog.KEY_CONNECTION_TEST_CONCURRENT ->
                DataStore.connectionTestConcurrent = value.toIntOrNull() ?: 5

            Key.APP_LANGUAGE -> {
                DataStore.appLanguage = value
                val localeList = if (value.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(value)
                }
                AppCompatDelegate.setApplicationLocales(localeList)
            }

            Key.TV_INTERFACE_SCALE -> {
                DataStore.tvInterfaceScale = value.toIntOrNull() ?: TvScale.DEFAULT_INDEX
                // The scale is a density override baked into the activity's resources, so it
                // only takes effect after a recreate.
                fragment.requireActivity().recreate()
                return
            }

            else -> return
        }

        if (item.requiresReload) fragment.needReload()
        host.refreshSettings()
    }

    fun selectSwatch(item: SettingsItem.Swatch, index: Int) {
        val themeId = ThemeSwatches.valueAt(index)
        if (themeId == DataStore.appTheme) {
            host.refreshSettings()
            return
        }
        DataStore.appTheme = themeId
        if (DataStore.serviceState.started) {
            SagerNet.reloadService()
        }
        val theme = Theme.getTheme(themeId)
        context.applicationContext.setTheme(theme)
        fragment.requireActivity().apply {
            setTheme(theme)
            ActivityCompat.recreate(this)
        }
    }

    // ---------------------------------------------------------------- dialogs

    /** Accept a host/path without a scheme as HTTPS, instead of failing later at request time. */
    private fun normalizeUrl(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.isEmpty() -> ""
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            else -> "https://$trimmed"
        }
    }

    private fun showMtuDialog() {
        val entries = context.resources.getStringArray(R.array.mtu_select)
        val current = DataStore.mtu
        val checked = entries.indexOfFirst { it == current.toString() }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.mtu)
            .setSingleChoiceItems(entries, checked) { dialog, which ->
                DataStore.mtu = entries[which].toInt()
                dialog.dismiss()
                fragment.needReload()
                host.refreshSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showPortDialog(item: SettingsItem) {
        val input = EditText(context).apply {
            inputType = EditorInfo.TYPE_CLASS_NUMBER
            setText(DataStore.mixedPort.toString())
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(item.title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val port = input.text.toString().toIntOrNull()
                if (port != null && port in 1..65535) {
                    DataStore.mixedPort = port
                    fragment.needReload()
                }
                host.refreshSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showTextDialog(
        item: SettingsItem,
        current: String,
        apply: (String) -> Unit,
    ) {
        val input = EditText(context).apply {
            inputType = EditorInfo.TYPE_TEXT_VARIATION_URI
            setText(current)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(item.title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                apply(input.text.toString())
                host.refreshSettings()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showCustomConfigDialog() {
        showTextDialog(
            SettingsItem.Navigation(
                key = Key.GLOBAL_CUSTOM_CONFIG,
                icon = 0,
                title = context.getString(R.string.custom_config),
            ),
            DataStore.globalCustomConfig,
        ) { value ->
            DataStore.globalCustomConfig = value
            fragment.needReload()
        }
    }

    /**
     * Log buffer size. This is the long-press action of the old log level row; keeping it on
     * an explicit dialog rather than the row body means a mis-press cannot silently change a
     * value that only matters when debugging.
     */
    private fun showLogBufferDialog() {
        val input = EditText(context).apply {
            inputType = EditorInfo.TYPE_CLASS_NUMBER
            setText((if (DataStore.logBufSize == 0) 50 else DataStore.logBufSize).toString())
        }
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.log_buffer_size)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val size = input.text.toString().toIntOrNull() ?: 50
                DataStore.logBufSize = if (size <= 0) 50 else size
                fragment.needRestart()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}