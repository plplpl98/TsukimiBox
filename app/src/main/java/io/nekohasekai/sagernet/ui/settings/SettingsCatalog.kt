package io.nekohasekai.sagernet.ui.settings

import android.content.Context
import io.nekohasekai.sagernet.IPv6Mode
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.fmt.DnsOverride
import io.nekohasekai.sagernet.fmt.DnsPolicy
import io.nekohasekai.sagernet.fmt.DnsPreset
import io.nekohasekai.sagernet.utils.IpRegion

/**
 * Declares the whole settings screen, grouped by feature domain.
 *
 * The previous screen was one 315-line preference XML that mixed nine unrelated domains and
 * relied on a custom collapsible category to hide them, plus a 300-line fragment that held
 * every listener. This class answers only one question: given the current data, which rows
 * exist, in what order, and what should each one say.
 *
 * It is recomputed on every `onResume`, so a value that another screen changed (the mixed
 * port, the DNS rule counts, the theme) is reflected without any observer plumbing.
 */
class SettingsCatalog(private val context: Context) {

    fun sections(): List<SettingsSection> = listOf(
        appearance(),
        general(),
        route(),
        dns(),
        inbound(),
        latency(),
        misc(),
        language(),
    )

    // ---------------------------------------------------------------- appearance

    private fun appearance(): SettingsSection = SettingsSection(
        key = SECTION_APPEARANCE,
        title = context.getString(R.string.cag_appearance),
        items = listOfNotNull(
            SettingsItem.Swatch(
                key = Key.APP_THEME,
                icon = R.drawable.ic_baseline_color_lens_24,
                title = context.getString(R.string.theme),
                selected = ThemeSwatches.indexOf(DataStore.appTheme),
            ),
            SettingsItem.Choice(
                key = Key.NIGHT_THEME,
                icon = R.drawable.ic_baseline_wb_sunny_24,
                title = context.getString(R.string.night_mode),
                options = stringArray(R.array.night_mode),
                values = stringArray(R.array.int_array_4),
                selected = DataStore.nightTheme.coerceIn(0, 3),
            ),
            SettingsItem.Toggle(
                key = Key.DYNAMIC_COLOR,
                icon = R.drawable.ic_baseline_color_lens_24,
                title = context.getString(R.string.dynamic_color),
                summary = context.getString(R.string.dynamic_color_summary),
                checked = DataStore.dynamicColor,
            ),
            SettingsItem.Toggle(
                key = Key.SHOW_BOTTOM_BAR,
                icon = R.drawable.ic_baseline_texture_24,
                title = context.getString(R.string.show_bottom_bar),
                checked = DataStore.showBottomBar,
            ),
            // Only surfaced on TV, where the physical panel usually sits metres away.
            if (SagerNet.isTv) {
                SettingsItem.Choice(
                    key = Key.TV_INTERFACE_SCALE,
                    icon = R.drawable.ic_baseline_speed_24,
                    title = context.getString(R.string.tv_interface_scale),
                    summary = context.getString(R.string.tv_interface_scale_summary),
                    options = stringArray(R.array.tv_interface_scale),
                    values = stringArray(R.array.tv_interface_scale_values),
                    selected = DataStore.tvInterfaceScale.coerceIn(0, 4),
                )
            } else {
                null
            },
        ),
    )

    // ---------------------------------------------------------------- general

    private fun general(): SettingsSection = SettingsSection(
        key = SECTION_GENERAL,
        title = context.getString(R.string.general_settings),
        items = listOfNotNull(
            SettingsItem.Toggle(
                key = Key.PERSIST_ACROSS_REBOOT,
                icon = R.drawable.ic_communication_phonelink_ring,
                title = context.getString(R.string.auto_connect),
                summary = context.getString(R.string.auto_connect_summary),
                checked = DataStore.persistAcrossReboot,
            ),
            SettingsItem.Choice(
                key = Key.SERVICE_MODE,
                icon = R.drawable.ic_device_developer_mode,
                title = context.getString(R.string.service_mode),
                options = stringArray(R.array.service_modes),
                values = stringArray(R.array.service_mode_values),
                selected = stringArray(R.array.service_mode_values)
                    .indexOf(DataStore.serviceMode).coerceAtLeast(0),
            ),
            SettingsItem.Choice(
                key = Key.TUN_IMPLEMENTATION,
                icon = R.drawable.ic_baseline_flip_camera_android_24,
                title = context.getString(R.string.tun_implementation),
                options = stringArray(R.array.tun_implementation),
                values = stringArray(R.array.int_array_3),
                selected = DataStore.tunImplementation.coerceIn(0, 2),
                requiresReload = true,
            ),
            SettingsItem.Navigation(
                key = Key.MTU,
                icon = R.drawable.baseline_public_24,
                title = context.getString(R.string.mtu),
                value = DataStore.mtu.toString(),
                requiresReload = true,
            ),
            SettingsItem.Toggle(
                key = Key.ACQUIRE_WAKE_LOCK,
                icon = R.drawable.baseline_developer_board_24,
                title = context.getString(R.string.acquire_wake_lock),
                summary = context.getString(R.string.acquire_wake_lock_summary),
                checked = DataStore.acquireWakeLock,
                requiresReload = true,
            ),
            // Metered network handling arrived in API 28.
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                SettingsItem.Toggle(
                    key = Key.METERED_NETWORK,
                    icon = R.drawable.ic_device_data_usage,
                    title = context.getString(R.string.metered),
                    summary = context.getString(R.string.metered_summary),
                    checked = DataStore.meteredNetwork,
                )
            } else {
                null
            },
            SettingsItem.Choice(
                key = Key.SPEED_INTERVAL,
                icon = R.drawable.ic_baseline_shutter_speed_24,
                title = context.getString(R.string.speed_interval),
                options = stringArray(R.array.notification_entry),
                values = stringArray(R.array.notification_value),
                selected = stringArray(R.array.notification_value)
                    .indexOf(DataStore.speedInterval.toString()).coerceAtLeast(0),
                requiresReload = true,
            ),
            SettingsItem.Toggle(
                key = Key.PROFILE_TRAFFIC_STATISTICS,
                icon = R.drawable.ic_baseline_shutter_speed_24,
                title = context.getString(R.string.profile_traffic_statistics),
                summary = context.getString(R.string.profile_traffic_statistics_summary),
                checked = DataStore.profileTrafficStatistics,
                enabled = DataStore.speedInterval != 0,
            ),
            SettingsItem.Toggle(
                key = Key.SHOW_DIRECT_SPEED,
                icon = R.drawable.ic_baseline_speed_24,
                title = context.getString(R.string.show_direct_speed),
                summary = context.getString(R.string.show_direct_speed_sum),
                checked = DataStore.showDirectSpeed,
                requiresReload = true,
            ),
            SettingsItem.Toggle(
                key = KEY_SHOW_GROUP_IN_NOTIFICATION,
                icon = R.drawable.ic_baseline_speed_24,
                title = context.getString(R.string.show_group_in_notification),
                checked = DataStore.showGroupInNotification,
                requiresReload = true,
            ),
            SettingsItem.Toggle(
                key = Key.ALWAYS_SHOW_ADDRESS,
                icon = R.drawable.ic_baseline_center_focus_weak_24,
                title = context.getString(R.string.always_show_address),
                summary = context.getString(R.string.always_show_address_sum),
                checked = DataStore.alwaysShowAddress,
            ),
        ),
    )

    // ---------------------------------------------------------------- route

    private fun route(): SettingsSection {
        val isVpnOrRoot =
            DataStore.serviceMode == Key.MODE_VPN || DataStore.serviceMode == Key.MODE_ROOT
        val isVpn = DataStore.serviceMode == Key.MODE_VPN

        return SettingsSection(
            key = SECTION_ROUTE,
            title = context.getString(R.string.cag_route),
            collapsible = true,
            collapsedByDefault = true,
            items = listOf(
                SettingsItem.Toggle(
                    key = Key.PROXY_APPS,
                    icon = R.drawable.ic_navigation_apps,
                    title = context.getString(R.string.proxied_apps),
                    summary = context.getString(R.string.proxied_apps_summary),
                    checked = DataStore.proxyApps,
                ),
                SettingsItem.Toggle(
                    key = Key.ROOT_TRAFFIC_TAKEOVER,
                    icon = R.drawable.ic_baseline_security_24,
                    title = context.getString(R.string.root_traffic_takeover),
                    // The meaning of the switch depends on the mode, exactly as the old
                    // screen's updateModeDependentPreferences expressed it.
                    summary = context.getString(
                        if (DataStore.serviceMode == Key.MODE_ROOT) {
                            R.string.root_traffic_takeover_summary_root
                        } else {
                            R.string.root_traffic_takeover_summary
                        }
                    ),
                    checked = DataStore.rootTrafficTakeover,
                    enabled = isVpnOrRoot,
                    requiresReload = true,
                ),
                SettingsItem.Toggle(
                    key = Key.SHARE_VPN_HOTSPOT,
                    icon = R.drawable.ic_hardware_router,
                    title = context.getString(R.string.share_vpn_hotspot),
                    summary = context.getString(R.string.share_vpn_hotspot_summary),
                    checked = DataStore.shareVpnHotspot,
                    enabled = isVpnOrRoot,
                    requiresReload = true,
                ),
                SettingsItem.Toggle(
                    key = Key.BYPASS_LAN,
                    icon = R.drawable.ic_baseline_legend_toggle_24,
                    title = context.getString(R.string.route_opt_bypass_lan),
                    checked = DataStore.bypassLan,
                    requiresReload = true,
                ),
                SettingsItem.Toggle(
                    key = Key.BYPASS_LAN_IN_CORE,
                    icon = R.drawable.ic_baseline_legend_toggle_24,
                    title = context.getString(R.string.bypass_lan_in_core),
                    checked = DataStore.bypassLanInCore,
                    requiresReload = true,
                ),
                SettingsItem.Choice(
                    key = Key.TRAFFIC_SNIFFING,
                    icon = R.drawable.ic_baseline_manage_search_24,
                    title = context.getString(R.string.traffic_sniffing),
                    options = stringArray(R.array.traffic_sniffing_values),
                    values = stringArray(R.array.int_array_3),
                    selected = DataStore.trafficSniffing.coerceIn(0, 2),
                    requiresReload = true,
                ),
                SettingsItem.Toggle(
                    key = Key.RESOLVE_DESTINATION,
                    icon = R.drawable.baseline_wrap_text_24,
                    title = context.getString(R.string.resolve_destination),
                    summary = context.getString(R.string.resolve_destination_summary),
                    checked = DataStore.resolveDestination,
                    requiresReload = true,
                ),
                SettingsItem.Choice(
                    key = Key.IPV6_MODE,
                    icon = R.drawable.ic_image_looks_6,
                    title = context.getString(R.string.ipv6),
                    options = stringArray(R.array.ipv6_mode),
                    values = stringArray(R.array.int_array_4),
                    selected = DataStore.ipv6Mode.coerceIn(IPv6Mode.DISABLE, IPv6Mode.ONLY),
                    requiresReload = true,
                ),
                SettingsItem.Choice(
                    key = Key.RULES_PROVIDER,
                    icon = R.drawable.ic_baseline_rule_folder_24,
                    title = context.getString(R.string.route_rules_provider),
                    options = stringArray(R.array.rules_dat_provider),
                    values = stringArray(R.array.int_array_4),
                    selected = DataStore.rulesProvider.coerceIn(0, 3),
                ),
                SettingsItem.Toggle(
                    key = Key.APPEND_HTTP_PROXY,
                    icon = R.drawable.ic_baseline_nat_24,
                    title = context.getString(R.string.append_http_proxy),
                    summary = context.getString(R.string.append_http_proxy_sum),
                    checked = DataStore.appendHttpProxy,
                    enabled = isVpn,
                    requiresReload = true,
                ),
            ),
        )
    }

    // ---------------------------------------------------------------- dns

    private fun dns(): SettingsSection {
        val hosts = DnsOverride.parse(DataStore.dnsOverride).entries.size
        val policies = DnsPolicy.parse(DataStore.dnsPolicy).entries.size

        return SettingsSection(
            key = SECTION_DNS,
            title = context.getString(R.string.cag_dns),
            collapsible = true,
            collapsedByDefault = true,
            items = listOf(
                SettingsItem.Navigation(
                    key = Key.OVERRIDE_HOSTS,
                    icon = R.drawable.ic_action_dns,
                    title = context.getString(R.string.dns_hosts),
                    value = if (hosts == 0) {
                        context.getString(R.string.override_hosts_empty)
                    } else {
                        context.getString(R.string.override_hosts_summary, hosts)
                    },
                ),
                SettingsItem.Navigation(
                    key = Key.OVERRIDE_DNS,
                    icon = R.drawable.ic_action_dns,
                    title = context.getString(R.string.dns_scheme),
                    value = context.getString(
                        R.string.override_dns_summary, dnsPresetLabel(DataStore.dnsPreset)
                    ),
                ),
                SettingsItem.Navigation(
                    key = Key.OVERRIDE_DNS_POLICY,
                    icon = R.drawable.ic_action_dns,
                    title = context.getString(R.string.dns_policy),
                    value = if (policies == 0) {
                        context.getString(R.string.override_dns_policy_empty)
                    } else {
                        context.getString(R.string.override_dns_policy_summary, policies)
                    },
                ),
                SettingsItem.Navigation(
                    key = Key.OVERRIDE_SYSTEM_DNS,
                    icon = R.drawable.ic_action_dns,
                    title = context.getString(R.string.override_system_dns),
                    summary = context.getString(R.string.override_system_dns_summary),
                ),
            ),
        )
    }

    private fun dnsPresetLabel(id: String): String = context.getString(
        when (id) {
            DnsPreset.ANTI_POLLUTION -> R.string.dns_preset_anti_pollution
            DnsPreset.FAKE_IP -> R.string.dns_preset_fake_ip
            DnsPreset.DIRECT_ONLY -> R.string.dns_preset_direct_only
            DnsPreset.CUSTOM -> R.string.dns_preset_custom
            else -> R.string.dns_preset_default
        }
    )

    // ---------------------------------------------------------------- inbound

    private fun inbound(): SettingsSection = SettingsSection(
        key = SECTION_INBOUND,
        title = context.getString(R.string.inbound_settings),
        collapsible = true,
        collapsedByDefault = true,
        items = listOf(
            SettingsItem.Navigation(
                key = Key.MIXED_PORT,
                icon = R.drawable.ic_maps_directions_boat,
                title = context.getString(R.string.port_proxy),
                value = DataStore.mixedPort.toString(),
                requiresReload = true,
            ),
            SettingsItem.Toggle(
                key = Key.ALLOW_ACCESS,
                icon = R.drawable.ic_baseline_nat_24,
                title = context.getString(R.string.allow_access),
                summary = context.getString(R.string.allow_access_sum),
                checked = DataStore.allowAccess,
                requiresReload = true,
            ),
        ),
    )

    // ---------------------------------------------------------------- latency

    private fun latency(): SettingsSection = SettingsSection(
        key = SECTION_LATENCY,
        title = context.getString(R.string.cag_latency_test),
        collapsible = true,
        collapsedByDefault = true,
        items = listOf(
            SettingsItem.Navigation(
                key = Key.CONNECTION_TEST_URL,
                icon = R.drawable.ic_baseline_cast_connected_24,
                title = context.getString(R.string.connection_test_url),
                value = DataStore.connectionTestURL,
            ),
            SettingsItem.Choice(
                key = KEY_CONNECTION_TEST_CONCURRENT,
                icon = R.drawable.ic_baseline_speed_24,
                title = context.getString(R.string.connection_test_concurrent),
                summary = context.getString(R.string.connection_test_concurrent_summary),
                options = stringArray(R.array.latency_test_concurrent),
                values = stringArray(R.array.latency_test_concurrent_values),
                selected = stringArray(R.array.latency_test_concurrent_values)
                    .indexOf(DataStore.connectionTestConcurrent.toString()).coerceAtLeast(0),
            ),
            SettingsItem.Choice(
                key = Key.CONNECTION_TEST_TIMEOUT,
                icon = R.drawable.ic_baseline_timelapse_24,
                title = context.getString(R.string.connection_test_timeout),
                summary = context.getString(R.string.connection_test_timeout_setting_summary),
                options = stringArray(R.array.latency_test_timeout),
                values = stringArray(R.array.latency_test_timeout_values),
                selected = stringArray(R.array.latency_test_timeout_values)
                    .indexOf(DataStore.connectionTestTimeout.toString()).coerceAtLeast(0),
            ),
        ),
    )

    // ---------------------------------------------------------------- misc

    private fun misc(): SettingsSection = SettingsSection(
        key = SECTION_MISC,
        title = context.getString(R.string.cag_misc),
        collapsible = true,
        collapsedByDefault = true,
        items = listOfNotNull(
            SettingsItem.Toggle(
                key = Key.ENABLE_CLASH_API,
                icon = R.drawable.baseline_construction_24,
                title = context.getString(R.string.enable_clash_api),
                summary = context.getString(R.string.enable_clash_api_summary),
                checked = DataStore.enableClashAPI,
                requiresReload = true,
            ),
            SettingsItem.Toggle(
                key = Key.NETWORK_CHANGE_RESET_CONNECTIONS,
                icon = R.drawable.ic_baseline_flip_camera_android_24,
                title = context.getString(R.string.network_change_reset_connections),
                checked = DataStore.networkChangeResetConnections,
            ),
            SettingsItem.Toggle(
                key = Key.WAKE_RESET_CONNECTIONS,
                icon = R.drawable.ic_baseline_flip_camera_android_24,
                title = context.getString(R.string.wake_reset_connections),
                checked = DataStore.wakeResetConnections,
            ),
            SettingsItem.Toggle(
                key = Key.GLOBAL_ALLOW_INSECURE,
                icon = R.drawable.ic_action_lock_open,
                title = context.getString(R.string.global_allow_insecure),
                checked = DataStore.globalAllowInsecure,
            ),
            SettingsItem.Toggle(
                key = Key.ALLOW_INSECURE_ON_REQUEST,
                icon = R.drawable.ic_action_lock_open,
                title = context.getString(R.string.allow_insecure_on_request_sum),
                checked = DataStore.allowInsecureOnRequest,
            ),
            SettingsItem.Choice(
                key = Key.APP_TLS_VERSION,
                icon = R.drawable.ic_baseline_security_24,
                title = context.getString(R.string.app_tls_version),
                options = stringArray(R.array.app_tls_version),
                values = stringArray(R.array.app_tls_version),
                selected = stringArray(R.array.app_tls_version)
                    .indexOf(DataStore.appTLSVersion).coerceAtLeast(0),
            ),
            SettingsItem.Choice(
                key = Key.LOG_LEVEL,
                icon = R.drawable.ic_baseline_bug_report_24,
                title = context.getString(R.string.log_level),
                options = stringArray(R.array.log_level),
                values = stringArray(R.array.int_array_5),
                selected = DataStore.logLevel.coerceIn(0, 4),
                requiresReload = true,
            ),
            SettingsItem.Choice(
                key = Key.IP_REGION_API,
                icon = R.drawable.baseline_public_24,
                title = context.getString(R.string.ip_region_api),
                summary = context.getString(R.string.ip_region_api_summary),
                options = stringArray(R.array.ip_region_api),
                values = stringArray(R.array.ip_region_api_values),
                selected = stringArray(R.array.ip_region_api_values)
                    .indexOf(DataStore.ipRegionApi).coerceAtLeast(0),
            ),
            if (DataStore.ipRegionApi == IpRegion.CUSTOM_ID) {
                SettingsItem.Navigation(
                    key = Key.IP_REGION_CUSTOM_URL,
                    icon = R.drawable.baseline_public_24,
                    title = context.getString(R.string.ip_region_custom_url),
                    summary = context.getString(R.string.ip_region_custom_url_summary),
                    value = DataStore.ipRegionCustomUrl.ifBlank {
                        context.getString(R.string.ip_region_custom_url_empty)
                    },
                )
            } else {
                null
            },
            SettingsItem.Navigation(
                key = Key.GLOBAL_CUSTOM_CONFIG,
                icon = R.drawable.ic_baseline_layers_24,
                title = context.getString(R.string.custom_config),
                value = if (DataStore.globalCustomConfig.isBlank()) {
                    context.getString(R.string.plugin_disabled)
                } else {
                    context.getString(R.string.enable)
                },
                requiresReload = true,
            ),
        ),
    )

    // ---------------------------------------------------------------- language

    private fun language(): SettingsSection = SettingsSection(
        key = SECTION_LANGUAGE,
        title = context.getString(R.string.cag_language),
        collapsible = true,
        collapsedByDefault = true,
        items = listOf(
            SettingsItem.Choice(
                key = Key.APP_LANGUAGE,
                icon = R.drawable.baseline_translate_24,
                title = context.getString(R.string.app_language),
                options = stringArray(R.array.app_languages),
                values = stringArray(R.array.app_language_values),
                selected = stringArray(R.array.app_language_values)
                    .indexOf(DataStore.appLanguage).coerceAtLeast(0),
            ),
        ),
    )

    // ---------------------------------------------------------------- helpers

    private fun stringArray(resId: Int): List<String> =
        context.resources.getStringArray(resId).toList()

    companion object {
        const val SECTION_APPEARANCE = "appearance"
        const val SECTION_GENERAL = "general"
        const val SECTION_ROUTE = "route"
        const val SECTION_DNS = "dns"
        const val SECTION_INBOUND = "inbound"
        const val SECTION_LATENCY = "latency"
        const val SECTION_MISC = "misc"
        const val SECTION_LANGUAGE = "language"

        /**
         * Keys that only exist on the settings screen; declared here so the catalog and the
         * controller cannot drift apart.
         */
        const val KEY_SHOW_GROUP_IN_NOTIFICATION = "showGroupInNotification"
        const val KEY_CONNECTION_TEST_CONCURRENT = "connectionTestConcurrent"
    }
}