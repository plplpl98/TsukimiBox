package io.nekohasekai.sagernet.bg

import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import io.nekohasekai.sagernet.IPv6Mode
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

object RootRouteController {

    // Place UID=0 takeover rule at 12500 (after AOSP VPN_OUTPUT_TO_LOCAL=12000 and before
    // SECURE_VPN=13000) with iif lo and fwmark 0x0/0x30000 so forwarding/hotspot/AVF packets
    // and netd explicitlySelected/protectedFromVpn sockets are never hijacked.
    internal const val RULE_PREF = 12500
    internal const val LEGACY_RULE_PREF = 9990
    // Hotspot sharing rules: private destinations keep using the main table (LAN access),
    // everything else from a tethered downstream interface is routed into the VPN tun table.
    internal const val HOTSPOT_BYPASS_RULE_PREF = 12550
    internal const val HOTSPOT_RULE_PREF = 12600
    // Dedicated table with a default route to the tun, so hotspot sharing does not depend on
    // whatever routes netd / sing-tun happened to put in the VPN table.
    internal const val HOTSPOT_ROUTE_TABLE = 2088
    const val ROOT_PID_FILE_NAME = "root_singbox.pid"

    private const val HOTSPOT_POLL_INTERVAL_MS = 5_000L
    private const val HOTSPOT_RETRY_INTERVAL_MS = 15_000L
    private const val HOTSPOT_MAX_WAIT_ATTEMPTS = 30
    // Tethering / netd can flush shared rules when the uplink or hotspot restarts. The
    // interface key does not change in that case, so re-apply periodically to recover.
    private const val HOTSPOT_REFRESH_INTERVAL_MS = 60_000L
    // While no downstream is visible to the Java probe, re-run sooner so the script can
    // discover a freshly created tether from netd's rules.
    private const val HOTSPOT_IDLE_REFRESH_INTERVAL_MS = 30_000L
    // Holds the offload setting from before sharing; its presence means this app changed
    // tether_offload_disabled and must restore that value when sharing stops.
    private const val TETHER_OFFLOAD_MARKER = "/data/local/tmp/.tsukimibox_tether_offload"

    private const val SU_PATH_EXPORT =
        "export PATH=\"/system/bin:/system/xbin:/product/bin:/vendor/bin:/data/adb/ksu/bin:/data/adb/ap/bin:/data/adb/magisk:\$PATH\""

    private const val EXIT_ERR_NO_TUN_DEV = 2
    private const val EXIT_ERR_NO_TUN_TABLE = 3
    private const val EXIT_ERR_NO_FIREWALL = 4

    private val RETRY_DELAYS_MS = longArrayOf(50L, 100L, 200L, 400L, 800L)

    data class SuScriptResult(
        val exitCode: Int,
        val output: String,
        val timedOut: Boolean = false
    ) {
        val success: Boolean get() = !timedOut && exitCode == 0
    }

    private data class EnableConfig(
        val ipv6Mode: Int,
        val privateVlan4Client: String,
        val privateVlan6Client: String
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val generation = AtomicLong(0L)
    private val active = AtomicBoolean(false)
    private val rootModeActive = AtomicBoolean(false)
    private val hotspotActive = AtomicBoolean(false)
    private val hotspotGeneration = AtomicLong(0L)
    private var hotspotJob: Job? = null

    @Volatile
    private var lastEnableConfig: EnableConfig? = null

    fun isAnyRootStateActive(): Boolean =
        active.get() || rootModeActive.get() || hotspotActive.get()

    fun getSuBinary(): String {
        // KernelSU Next intercepts /system/bin/su via su_compat and does not create /data/adb/ksu/bin/su.
        val candidates = arrayOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/product/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/su"
        )
        for (candidate in candidates) {
            try {
                val file = File(candidate)
                if (file.exists() && file.canExecute()) {
                    return candidate
                }
            } catch (_: Throwable) {
            }
        }
        return "su"
    }

    fun runSuScriptWithResult(script: String, timeoutSec: Long = 8L): SuScriptResult {
        val suBin = getSuBinary()
        return try {
            val process = ProcessBuilder(suBin)
                .redirectErrorStream(true)
                .start()

            // Always drain stdout/stderr concurrently to prevent pipe buffer deadlock
            val outputBuf = StringBuilder()
            val readerThread = thread(start = true, isDaemon = true, name = "su-stdout") {
                try {
                    process.inputStream.bufferedReader().use { reader ->
                        val buf = CharArray(1024)
                        var n: Int
                        while (reader.read(buf).also { n = it } != -1) {
                            if (outputBuf.length < 4096) {
                                outputBuf.append(buf, 0, n)
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }

            process.outputStream.bufferedWriter().use { writer ->
                writer.write(SU_PATH_EXPORT)
                writer.newLine()
                writer.write(script)
                writer.newLine()
                writer.flush()
            }

            val finished = process.waitFor(timeoutSec, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                val out = outputBuf.toString().trim()
                Logs.w("RootRouteController: su ($suBin) timed out after ${timeoutSec}s; output=$out")
                return SuScriptResult(-1, out, timedOut = true)
            }
            try {
                readerThread.join(500)
            } catch (_: InterruptedException) {
            }
            val exitCode = process.exitValue()
            val out = outputBuf.toString().trim()
            if (exitCode != 0) {
                Logs.w("RootRouteController: su ($suBin) exited with code $exitCode; output=$out")
            }
            SuScriptResult(exitCode, out)
        } catch (e: Exception) {
            val msg = e.message ?: e.javaClass.simpleName
            Logs.w("RootRouteController: su ($suBin) execution failed: $msg")
            SuScriptResult(-1, msg)
        }
    }

    fun runSuScript(script: String, timeoutSec: Long = 8L): Boolean {
        return runSuScriptWithResult(script, timeoutSec).success
    }

    @Volatile
    private var confirmedRoot = false

    /**
     * Whether `su` can actually run a command as uid 0. Hotspot sharing runs after the tun
     * is up, so checking at toggle time turns a silent "switch stays on but nothing happens"
     * into an immediate explanation. A granted root survives the process, so success is
     * cached; failure is re-checked so granting access later works without a restart.
     */
    fun hasRootAccess(timeoutSec: Long = 10L): Boolean {
        if (confirmedRoot) return true
        val result = runSuScriptWithResult("id -u", timeoutSec)
        val granted = result.success && result.output.lines().any { it.trim() == "0" }
        if (granted) confirmedRoot = true
        return granted
    }

    private fun defaultPidFilePath(): String? = try {
        File(File(SagerNet.application.cacheDir, "tmpcfg"), ROOT_PID_FILE_NAME).absolutePath
    } catch (_: Throwable) {
        null
    }

    internal fun buildKillRootCoreCommands(pidFilePath: String? = null): String = buildString {
        if (!pidFilePath.isNullOrBlank()) {
            append("if [ -f '$pidFilePath' ]; then\n")
            append("  pf_pid=\$(cat '$pidFilePath' 2>/dev/null)\n")
            append("  if [ -n \"\$pf_pid\" ] && kill -0 \"\$pf_pid\" 2>/dev/null; then\n")
            append("    kill -TERM \"\$pf_pid\" 2>/dev/null || true\n")
            append("    for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do kill -0 \"\$pf_pid\" 2>/dev/null || break; sleep 0.1; done\n")
            append("    kill -KILL \"\$pf_pid\" 2>/dev/null || true\n")
            append("  fi\n")
            append("  rm -f '$pidFilePath' 2>/dev/null || true\n")
            append("fi\n")
        }
        append("stray_pids=\$(pidof libsingbox.so 2>/dev/null || true)\n")
        append("if [ -n \"\$stray_pids\" ]; then\n")
        append("  kill -TERM \$stray_pids 2>/dev/null || true\n")
        append("  for i in 1 2 3 4 5; do stray_pids=\$(pidof libsingbox.so 2>/dev/null || true); [ -z \"\$stray_pids\" ] && break; sleep 0.1; done\n")
        append("  [ -n \"\$stray_pids\" ] && kill -KILL \$stray_pids 2>/dev/null || true\n")
        append("fi\n")
    }

    internal fun buildDisableScript(): String = buildString {
        append("while ip -4 rule del pref $RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -6 rule del pref $RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -4 rule del pref $LEGACY_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -6 rule del pref $LEGACY_RULE_PREF 2>/dev/null; do :; done\n")
        append("ip -4 route flush cache 2>/dev/null || true\n")
        append("ip -6 route flush cache 2>/dev/null || true\n")
    }

    internal fun buildCleanupCommands(includeTunAndCore: Boolean, pidFilePath: String? = null): String = buildString {
        if (includeTunAndCore) {
            append(buildKillRootCoreCommands(pidFilePath))
        }

        append(buildDisableScript())

        if (includeTunAndCore) {
            append(buildHotspotCleanupScript())
            // Remove sing-tun auto_route ip rules (pref 9000..9015 and fallback 32768)
            append("for p in \$(ip -4 rule show 2>/dev/null | awk -F: '\$1>=9000 && \$1<=9015 || \$1==32768 {print \$1}'); do ip -4 rule del pref \"\$p\" 2>/dev/null || true; done\n")
            append("for p in \$(ip -6 rule show 2>/dev/null | awk -F: '\$1>=9000 && \$1<=9015 || \$1==32768 {print \$1}'); do ip -6 rule del pref \"\$p\" 2>/dev/null || true; done\n")
            append("ip -4 route flush table 2022 2>/dev/null || true\n")
            append("ip -6 route flush table 2022 2>/dev/null || true\n")

            // nat table cleanup (sing-tun auto_redirect on android)
            append("iptables -t nat -D OUTPUT -j sing-box-output 2>/dev/null || true\n")
            append("iptables -t nat -F sing-box-output 2>/dev/null || true\n")
            append("iptables -t nat -X sing-box-output 2>/dev/null || true\n")
            append("ip6tables -t nat -D OUTPUT -j sing-box-output 2>/dev/null || true\n")
            append("ip6tables -t nat -F sing-box-output 2>/dev/null || true\n")
            append("ip6tables -t nat -X sing-box-output 2>/dev/null || true\n")

            append("ip link set dev tun0 down 2>/dev/null || true\n")
            append("ip link delete dev tun0 2>/dev/null || true\n")
        }

        append("ip -4 route flush cache 2>/dev/null || true\n")
        append("ip -6 route flush cache 2>/dev/null || true\n")
    }

    internal fun buildEnableScript(
        ipv6Mode: Int,
        privateVlan4Client: String,
        privateVlan6Client: String = VpnService.PRIVATE_VLAN6_CLIENT
    ): String = buildString {
        val findTunCmd = if (ipv6Mode == IPv6Mode.ONLY) {
            "ip -6 -o addr show 2>/dev/null | awk -v target='$privateVlan6Client' '{iface=\$2; split(iface,a,\"@\"); if(a[1] ~ /^tun/) {split(\$4,ip,\"/\"); if(ip[1]==target) {print a[1]; exit}}}'"
        } else {
            "ip -4 -o addr show 2>/dev/null | awk -v target='$privateVlan4Client' '{iface=\$2; split(iface,a,\"@\"); if(a[1] ~ /^tun/) {split(\$4,ip,\"/\"); if(ip[1]==target) {print a[1]; exit}}}'"
        }
        val routeAwk =
            "awk '{tbl=\"\"; for(i=1;i<=NF;i++) if(\$i==\"table\") {tbl=\$(i+1); break} if(tbl!=\"\" && tbl!=\"local\" && tbl!=\"main\" && tbl!=\"default\" && tbl!=\"unspec\" && tbl!=\"local_network\" && tbl!~\"^dummy\" && tbl!~\"_local\$\"){if(\$1==\"default\"){print tbl; found=1; exit} if(fb==\"\") fb=tbl}} END{if(!found && fb!=\"\") print fb}'"

        append("TUN_DEV=\$($findTunCmd)\n")
        append("if [ -z \"\$TUN_DEV\" ]; then echo 'ERR:NO_TUN_DEV'; exit $EXIT_ERR_NO_TUN_DEV; fi\n")

        if (ipv6Mode == IPv6Mode.ONLY) {
            append("TUN_TABLE=\$(ip -6 route show table all dev \"\$TUN_DEV\" 2>/dev/null | $routeAwk)\n")
        } else {
            append("TUN_TABLE=\$(ip -4 route show table all dev \"\$TUN_DEV\" 2>/dev/null | $routeAwk)\n")
            if (ipv6Mode != IPv6Mode.DISABLE) {
                append("[ -z \"\$TUN_TABLE\" ] && TUN_TABLE=\$(ip -6 route show table all dev \"\$TUN_DEV\" 2>/dev/null | $routeAwk)\n")
            }
        }

        append("if [ -z \"\$TUN_TABLE\" ] || echo \"\$TUN_TABLE\" | grep -Eq '^(local|main|default|unspec|local_network|dummy.*|.*_local)\$'; then\n")
        append("  echo \"ERR:NO_TUN_TABLE dev=\$TUN_DEV table=\$TUN_TABLE\"\n")
        append("  exit $EXIT_ERR_NO_TUN_TABLE\n")
        append("fi\n")

        append("while ip -4 rule del pref $LEGACY_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -6 rule del pref $LEGACY_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -4 rule del pref $RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -6 rule del pref $RULE_PREF 2>/dev/null; do :; done\n")

        if (ipv6Mode != IPv6Mode.ONLY) {
            append("if ! ip -4 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref $RULE_PREF; then\n")
            append("  echo \"ERR:IP4_RULE_ADD table=\$TUN_TABLE\"\n")
            append("  exit 4\n")
            append("fi\n")
        }

        when (ipv6Mode) {
            IPv6Mode.DISABLE -> {
                // Prevent UID=0 from escaping via physical IPv6 GUA (RFC 6724) when VPN disables IPv6
                append("ip -6 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 unreachable pref $RULE_PREF 2>/dev/null || true\n")
            }

            IPv6Mode.ONLY -> {
                append("if ! ip -6 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref $RULE_PREF; then\n")
                append("  echo \"ERR:IP6_RULE_ADD table=\$TUN_TABLE\"\n")
                append("  exit 5\n")
                append("fi\n")
            }

            else -> {
                append("ip -6 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref $RULE_PREF 2>/dev/null || echo \"WARN:IP6_RULE_ADD table=\$TUN_TABLE\"\n")
            }
        }

        append("ip -4 route flush cache 2>/dev/null || true\n")
        append("ip -6 route flush cache 2>/dev/null || true\n")
        append("echo \"OK:dev=\$TUN_DEV table=\$TUN_TABLE ipv6=$ipv6Mode\"\n")
    }

    private fun hotspotFirewallHelpers(): String = buildString {
        // `-w` waits for the xtables lock instead of failing with "another app is holding
        // the lock", which netd/tethering take regularly; a dropped rule here used to look
        // like an intermittent "hotspot sharing stopped working".
        append("ipt() { iptables -w 5 \"\$@\"; }\n")
        append("ip6t() { ip6tables -w 5 \"\$@\"; }\n")
    }

    /**
     * Rule-only cleanup. Used at the start of every apply, so it must not touch the
     * tethering offload setting; otherwise each 60s refresh would re-enable offload and
     * briefly break the exact path it is maintaining.
     */
    private fun buildHotspotRuleCleanupScript(): String = buildString {
        append(hotspotFirewallHelpers())
        append("while ip -4 rule del pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -4 rule del pref $HOTSPOT_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -6 rule del pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ip -6 rule del pref $HOTSPOT_RULE_PREF 2>/dev/null; do :; done\n")
        append("while ipt -D FORWARD -j TSUKIMI_HOTSPOT 2>/dev/null; do :; done\n")
        append("while ip6t -D FORWARD -j TSUKIMI_HOTSPOT 2>/dev/null; do :; done\n")
        append("ipt -F TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        append("ip6t -F TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        append("ipt -X TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        append("ip6t -X TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        // Source NAT for tethered clients, removed with the chain that owns it.
        append("while ipt -t nat -D POSTROUTING -j TSUKIMI_HOTSPOT_NAT 2>/dev/null; do :; done\n")
        append("ipt -t nat -F TSUKIMI_HOTSPOT_NAT 2>/dev/null || true\n")
        append("ipt -t nat -X TSUKIMI_HOTSPOT_NAT 2>/dev/null || true\n")
        append("ip -4 route flush table $HOTSPOT_ROUTE_TABLE 2>/dev/null || true\n")
        append("ip -6 route flush table $HOTSPOT_ROUTE_TABLE 2>/dev/null || true\n")
        append("ip -4 route flush cache 2>/dev/null || true\n")
        append("ip -6 route flush cache 2>/dev/null || true\n")
    }

    /** Full teardown: rules plus the tethering offload setting this app changed. */
    internal fun buildHotspotCleanupScript(): String = buildString {
        append(buildHotspotRuleCleanupScript())
        // Restore exactly what was there before, including "unset". A plain `put 0` would
        // overwrite a pre-existing 1/2 from another tethering tool.
        append("if [ -f $TETHER_OFFLOAD_MARKER ]; then\n")
        append("  prev=\$(cat $TETHER_OFFLOAD_MARKER 2>/dev/null)\n")
        append("  if [ -z \"\$prev\" ] || [ \"\$prev\" = \"null\" ]; then\n")
        append("    settings delete global tether_offload_disabled 2>/dev/null || settings put global tether_offload_disabled 0 2>/dev/null || true\n")
        append("  else\n")
        append("    settings put global tether_offload_disabled \"\$prev\" 2>/dev/null || true\n")
        append("  fi\n")
        append("  rm -f $TETHER_OFFLOAD_MARKER 2>/dev/null || true\n")
        append("fi\n")
    }

    /**
     * Route packets coming from tethered downstream interfaces (hotspot / USB / Bluetooth)
     * into the VPN tun through a dedicated table. Private destinations stay on the main
     * table so LAN access keeps working. Requires the tun to be up already.
     */
    internal fun buildHotspotEnableScript(
        ipv6Mode: Int,
        privateVlan4Client: String,
        privateVlan6Client: String = VpnService.PRIVATE_VLAN6_CLIENT,
        interfaces: Collection<String>,
    ): String = buildString {
        val safeInterfaces = interfaces.filter { name ->
            name.isNotBlank() && name.all {
                it.isLetterOrDigit() || it == '.' || it == '_' || it == '-'
            }
        }
        val ifaceList = safeInterfaces.joinToString(" ")

        append(buildHotspotRuleCleanupScript())

        // eBPF tethering offload forwards/NATs client packets in the kernel before policy
        // routing and netfilter, so the rules below never see them. Disable it while
        // sharing (remembering whether we did) and restore it on teardown.
        append("if [ \"\$(settings get global tether_offload_disabled 2>/dev/null)\" != \"1\" ]; then\n")
        append("  if [ ! -f $TETHER_OFFLOAD_MARKER ]; then\n")
        append("    settings get global tether_offload_disabled 2>/dev/null > $TETHER_OFFLOAD_MARKER || rm -f $TETHER_OFFLOAD_MARKER 2>/dev/null || true\n")
        append("  fi\n")
        // Only change the setting when the original value is safely recorded; otherwise
        // teardown could not restore it.
        append("  if [ -f $TETHER_OFFLOAD_MARKER ]; then\n")
        append("    settings put global tether_offload_disabled 1 2>/dev/null || true\n")
        append("  fi\n")
        append("fi\n")

        // List every tun carrying the VPN address; a service reload can leave an old
        // down tun behind, and `ip route` only succeeds on the live one. Picking by
        // trying the route is also independent of whether the local `ip` supports
        // the `up` filter (toybox and iproute2 differ).
        val findTun4 =
            "ip -4 -o addr show 2>/dev/null | awk -v target='$privateVlan4Client' '{iface=\$2; split(iface,a,\"@\"); if(a[1] ~ /^tun/) {split(\$4,ip,\"/\"); if(ip[1]==target) print a[1]}}'"
        val findTun6 =
            "ip -6 -o addr show 2>/dev/null | awk -v target='$privateVlan6Client' '{iface=\$2; split(iface,a,\"@\"); if(a[1] ~ /^tun/) {split(\$4,ip,\"/\"); if(ip[1]==target) print a[1]}}'"

        append("TUN4=''\n")
        if (ipv6Mode != IPv6Mode.ONLY) {
            append("for n in \$($findTun4); do\n")
            append("  if ip -4 route replace default dev \"\$n\" table $HOTSPOT_ROUTE_TABLE 2>/dev/null; then TUN4=\"\$n\"; break; fi\n")
            append("done\n")
        }
        append("TUN6=''\n")
        if (ipv6Mode != IPv6Mode.DISABLE) {
            append("for n in \$($findTun6); do\n")
            append("  if ip -6 route replace default dev \"\$n\" table $HOTSPOT_ROUTE_TABLE 2>/dev/null; then TUN6=\"\$n\"; break; fi\n")
            append("done\n")
        }
        append("IFACES='$ifaceList'\n")
        // Android itself installs a `iif <downstream>` rule per active tether. Reading it
        // back is the authoritative way to find the hotspot interface, including Wi-Fi APs
        // that also carry a delegated global IPv6 prefix and would defeat address heuristics.
        // Our own rules were removed above, so only netd's tether rules remain.
        append("RULE_IFACES=\$(ip rule show 2>/dev/null | awk '{for (i=1;i<=NF;i++) if (\$i==\"iif\" && \$(i+1)!=\"lo\") print \$(i+1)}' | sort -u | tr '\\n' ' ')\n")
        append("if [ -n \"\$RULE_IFACES\" ]; then IFACES=\"\$RULE_IFACES\"; fi\n")
        append("if [ -n \"\$IFACES\" ]; then\n")
        append("  if [ -n \"\$TUN4\" ]; then\n")
        append("    ip -4 route replace default dev \"\$TUN4\" table $HOTSPOT_ROUTE_TABLE 2>/dev/null || true\n")
        // Tethering normally enables forwarding, but VPN mode may start before the hotspot
        // framework does, so set both forwarding and the strict reverse-path checks that
        // would otherwise drop client packets entering the tun from wlan.
        append("    echo 1 > /proc/sys/net/ipv4/ip_forward 2>/dev/null || true\n")
        append("    echo 0 > /proc/sys/net/ipv4/conf/\"\$TUN4\"/rp_filter 2>/dev/null || true\n")
        // Clients keep their private source address on the way to the tun, which sing-box
        // may treat as local traffic. Masquerading to the tun address is the classic VPN
        // hotspot setup: conntrack restores the client address on the reply path.
        append("    ipt -t nat -N TSUKIMI_HOTSPOT_NAT 2>/dev/null || true\n")
        append("    ipt -t nat -C POSTROUTING -j TSUKIMI_HOTSPOT_NAT 2>/dev/null || ipt -t nat -I POSTROUTING 1 -j TSUKIMI_HOTSPOT_NAT 2>/dev/null || true\n")
        append("    for s in 10.0.0.0/8 172.16.0.0/12 192.168.0.0/16; do ipt -t nat -A TSUKIMI_HOTSPOT_NAT -s \"\$s\" -o \"\$TUN4\" -j MASQUERADE 2>/dev/null || true; done\n")
        append("  fi\n")
        append("  if [ -n \"\$TUN6\" ]; then\n")
        append("    ip -6 route replace default dev \"\$TUN6\" table $HOTSPOT_ROUTE_TABLE 2>/dev/null || true\n")
        append("    echo 1 > /proc/sys/net/ipv6/conf/all/forwarding 2>/dev/null || true\n")
        append("  fi\n")
        // Tethering firewall only whitelists the physical upstream; allow our tun forwarding path.
        append("  ipt -N TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        append("  ip6t -N TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        // Without a filter table nothing can forward clients into the tun; fail loudly so
        // the logs say why instead of silently leaving a half-applied setup.
        append("  if ! ipt -S TSUKIMI_HOTSPOT >/dev/null 2>&1; then echo 'ERR:NO_FIREWALL'; exit $EXIT_ERR_NO_FIREWALL; fi\n")
        append("  ipt -C FORWARD -j TSUKIMI_HOTSPOT 2>/dev/null || ipt -I FORWARD 1 -j TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        append("  ip6t -C FORWARD -j TSUKIMI_HOTSPOT 2>/dev/null || ip6t -I FORWARD 1 -j TSUKIMI_HOTSPOT 2>/dev/null || true\n")
        append("  for i in \$IFACES; do\n")
        append("  ipt -A TSUKIMI_HOTSPOT -i \"\$i\" -j ACCEPT 2>/dev/null || true\n")
        append("  ipt -A TSUKIMI_HOTSPOT -o \"\$i\" -j ACCEPT 2>/dev/null || true\n")
        append("  ip6t -A TSUKIMI_HOTSPOT -i \"\$i\" -j ACCEPT 2>/dev/null || true\n")
        append("  ip6t -A TSUKIMI_HOTSPOT -o \"\$i\" -j ACCEPT 2>/dev/null || true\n")
        // Private destinations always stay on the main table, so hotspot clients keep LAN access.
        append("  ip -4 rule add iif \"\$i\" to 10.0.0.0/8 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -4 rule add iif \"\$i\" to 172.16.0.0/12 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -4 rule add iif \"\$i\" to 192.168.0.0/16 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -4 rule add iif \"\$i\" to 169.254.0.0/16 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -4 rule add iif \"\$i\" to 224.0.0.0/4 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -4 rule add iif \"\$i\" to 255.255.255.255/32 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  if [ -n \"\$TUN4\" ]; then\n")
        append("    ip -4 rule add iif \"\$i\" lookup $HOTSPOT_ROUTE_TABLE pref $HOTSPOT_RULE_PREF 2>/dev/null || echo \"WARN:IP4_RULE i=\$i\"\n")
        append("  elif [ $ipv6Mode -eq ${IPv6Mode.ONLY} ]; then\n")
        // IPv6-only tunnel: block IPv4 from hotspot clients instead of letting it leak.
        append("    ip -4 rule add iif \"\$i\" unreachable pref $HOTSPOT_RULE_PREF 2>/dev/null || true\n")
        append("  fi\n")
        append("  ip -6 rule add iif \"\$i\" to fc00::/7 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -6 rule add iif \"\$i\" to fe80::/10 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  ip -6 rule add iif \"\$i\" to ff00::/8 lookup main pref $HOTSPOT_BYPASS_RULE_PREF 2>/dev/null || true\n")
        append("  if [ -n \"\$TUN6\" ]; then\n")
        append("    ip -6 rule add iif \"\$i\" lookup $HOTSPOT_ROUTE_TABLE pref $HOTSPOT_RULE_PREF 2>/dev/null || echo \"WARN:IP6_RULE i=\$i\"\n")
        append("  else\n")
        // No IPv6 tun: never let hotspot clients escape over the physical IPv6 link.
        append("    ip -6 rule add iif \"\$i\" unreachable pref $HOTSPOT_RULE_PREF 2>/dev/null || true\n")
        append("  fi\n")
        append("  done\n")
        append("fi\n")
        if (ipv6Mode != IPv6Mode.ONLY) {
            append("if [ -z \"\$TUN4\" ] && [ -n \"\$IFACES\" ]; then echo 'ERR:NO_TUN_DEV4'; exit $EXIT_ERR_NO_TUN_DEV; fi\n")
        } else {
            append("if [ -z \"\$TUN6\" ] && [ -n \"\$IFACES\" ]; then echo 'ERR:NO_TUN_DEV6'; exit $EXIT_ERR_NO_TUN_DEV; fi\n")
        }
        append("ip -4 route flush cache 2>/dev/null || true\n")
        append("ip -6 route flush cache 2>/dev/null || true\n")
        append("echo \"OK:ifaces=\$IFACES tun4=\$TUN4 tun6=\$TUN6\"\n")
    }

    private fun detectHotspotInterfaces(): List<String> {
        // Every interface that carries a default route is an uplink, not a tether. Looking
        // only at the active network misses a Wi-Fi client left connected while mobile data
        // is the default (e.g. wlan2 below), and routing that station through the VPN table
        // would hijack the phone's own Wi-Fi traffic.
        val uplinks = mutableSetOf<String>()
        try {
            for (network in SagerNet.connectivity.allNetworks) {
                val props = SagerNet.connectivity.getLinkProperties(network) ?: continue
                val name = props.interfaceName ?: continue
                if (props.routes?.any { it.isDefaultRoute } == true) uplinks.add(name)
            }
        } catch (_: Throwable) {
        }
        try {
            SagerNet.underlyingNetwork?.let {
                SagerNet.connectivity.getLinkProperties(it)?.interfaceName?.let(uplinks::add)
            }
        } catch (_: Throwable) {
        }
        val wifiStations = wifiStationInterfaces()
        val result = mutableListOf<String>()
        try {
            val netIfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            for (nif in Collections.list(netIfaces)) {
                try {
                    if (!nif.isUp || nif.isLoopback) continue
                    val name = nif.name ?: continue
                    if (name in uplinks || name == "lo" ||
                        name.startsWith("tun") || name.startsWith("dummy") ||
                        name.startsWith("ifb") || name.startsWith("rmnet") ||
                        name.startsWith("ccmni") || name.startsWith("ppp") ||
                        name.startsWith("v4-") || name.startsWith("v6-")
                    ) continue
                    var tetherAddress = false
                    for (ifAddr in nif.interfaceAddresses) {
                        val address = ifAddr.address
                        // A tether interface always has a site-local IPv4 or a ULA IPv6.
                        // Link-local-only interfaces are idle radios, not hotspots.
                        if (address is Inet4Address && address.isSiteLocalAddress) {
                            tetherAddress = true
                        }
                        if (address is Inet6Address) {
                            val bytes = address.address
                            if (bytes.size == 16) {
                                val first = bytes[0].toInt() and 0xff
                                // fc00::/7 unique-local
                                if ((first and 0xfe) == 0xfc) {
                                    tetherAddress = true
                                }
                            }
                        }
                    }
                    // Exclude the Wi-Fi station by interface, not every interface with a
                    // global IPv6: a Wi-Fi hotspot can be delegated a global prefix too.
                    if (tetherAddress && name !in wifiStations) result.add(name)
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
        return result.sorted()
    }

    /**
     * Interfaces of current Wi-Fi station connections, if any.
     *
     * The station is the one interface that must never be treated as a tether downstream.
     * Resolving it through `ConnectivityManager` gives the interface name directly, works
     * when mobile data is the default network, and avoids the deprecated host-order
     * `WifiInfo.ipAddress` guess. A hotspot AP is not an `android.net.Network`, so it can
     * never be excluded by mistake here.
     */
    private fun wifiStationInterfaces(): Set<String> {
        val result = mutableSetOf<String>()
        try {
            for (network in SagerNet.connectivity.allNetworks) {
                val caps = SagerNet.connectivity.getNetworkCapabilities(network) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                SagerNet.connectivity.getLinkProperties(network)?.interfaceName?.let(result::add)
            }
        } catch (_: Throwable) {
        }
        return result
    }

    private suspend fun applyHotspotRules(
        cfg: EnableConfig,
        interfaces: List<String>,
    ): SuScriptResult? = mutex.withLock {
        if (!hotspotActive.get()) return@withLock null
        runSuScriptWithResult(
            buildHotspotEnableScript(
                ipv6Mode = cfg.ipv6Mode,
                privateVlan4Client = cfg.privateVlan4Client,
                privateVlan6Client = cfg.privateVlan6Client,
                interfaces = interfaces
            )
        )
    }

    fun startHotspotSharing(
        ipv6Mode: Int,
        privateVlan4Client: String,
        privateVlan6Client: String = VpnService.PRIVATE_VLAN6_CLIENT,
    ) {
        val cfg = EnableConfig(ipv6Mode, privateVlan4Client, privateVlan6Client)
        val myGen = hotspotGeneration.incrementAndGet()
        hotspotActive.set(true)
        hotspotJob?.cancel()
        hotspotJob = scope.launch {
            var appliedKey: String? = null
            var lastAppliedAt = 0L
            var waitAttempts = 0
            var failures = 0
            while (isActive && hotspotActive.get() && hotspotGeneration.get() == myGen) {
                val ifaces = detectHotspotInterfaces()
                val key = ifaces.joinToString(" ")
                val sinceApplied = SystemClock.elapsedRealtime() - lastAppliedAt
                // While idle the Java-side probe may not see the AP at all, so re-run the
                // script periodically: it discovers tether interfaces from netd's rules.
                val refreshDue = if (ifaces.isEmpty()) {
                    sinceApplied >= HOTSPOT_IDLE_REFRESH_INTERVAL_MS
                } else {
                    sinceApplied >= HOTSPOT_REFRESH_INTERVAL_MS
                }
                if (appliedKey != key || refreshDue) {
                    val result = applyHotspotRules(cfg, ifaces)
                    if (result == null) return@launch
                    if (result.success) {
                        appliedKey = key
                        lastAppliedAt = SystemClock.elapsedRealtime()
                        waitAttempts = 0
                        failures = 0
                        if (ifaces.isEmpty()) {
                            Logs.i("RootRouteController: hotspot sharing idle (no tether interface)")
                        } else {
                            Logs.i("RootRouteController: hotspot sharing active ($key)")
                        }
                    } else if (result.exitCode == EXIT_ERR_NO_TUN_DEV ||
                        result.exitCode == EXIT_ERR_NO_TUN_TABLE
                    ) {
                        waitAttempts++
                        if (waitAttempts == 1) {
                            Logs.w("RootRouteController: waiting for VPN tun before sharing hotspot")
                        }
                        if (waitAttempts >= HOTSPOT_MAX_WAIT_ATTEMPTS) {
                            Logs.w("RootRouteController: giving up hotspot sharing (no tun device)")
                            break
                        }
                        delay(HOTSPOT_POLL_INTERVAL_MS)
                        continue
                    } else {
                        failures++
                        Logs.w("RootRouteController: hotspot sharing failed (exit=${result.exitCode}, out=${result.output})")
                        if (failures >= 3) {
                            Logs.w("RootRouteController: disabling hotspot sharing after repeated failures")
                            break
                        }
                        delay(HOTSPOT_RETRY_INTERVAL_MS)
                        continue
                    }
                }
                delay(HOTSPOT_POLL_INTERVAL_MS)
            }
            if (hotspotGeneration.get() == myGen && hotspotActive.getAndSet(false)) {
                // Giving up while partially applied must not leave rules pointing at a dead tun.
                mutex.withLock { runSuScriptWithResult(buildHotspotCleanupScript()) }
            }
        }
    }

    fun stopHotspotSharing(sync: Boolean = false, force: Boolean = false) {
        val hadActive = hotspotActive.getAndSet(false)
        val myGen = hotspotGeneration.incrementAndGet()
        hotspotJob?.cancel()
        hotspotJob = null
        if (!hadActive && !force) return
        val action: suspend () -> Unit = {
            mutex.withLock {
                if (hotspotGeneration.get() != myGen) return@withLock
                val res = runSuScriptWithResult(buildHotspotCleanupScript())
                if (res.success) {
                    Logs.i("RootRouteController: cleaned up hotspot sharing rules")
                } else {
                    Logs.w("RootRouteController: hotspot cleanup failed (exit=${res.exitCode}, out=${res.output})")
                }
            }
        }
        if (sync) {
            runBlocking { action() }
        } else {
            scope.launch { action() }
        }
    }

    suspend fun prepareRootEnvironment(ipv6Enabled: Boolean, mtu: Int = 1400): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                rootModeActive.set(true)
                val script = buildString {
                    append(buildCleanupCommands(includeTunAndCore = true, pidFilePath = defaultPidFilePath()))
                    append("if [ ! -c /dev/tun ] && [ ! -c /dev/net/tun ]; then\n")
                    append("  mkdir -p /dev/net 2>/dev/null || true\n")
                    append("  mknod /dev/net/tun c 10 200 2>/dev/null || true\n")
                    append("  chmod 666 /dev/net/tun 2>/dev/null || true\n")
                    append("fi\n")
                    append("echo 1 > /proc/sys/net/ipv4/ip_forward 2>/dev/null || true\n")
                    if (ipv6Enabled) {
                        append("echo 1 > /proc/sys/net/ipv6/conf/all/forwarding 2>/dev/null || true\n")
                    }
                    append("ip -4 route flush cache 2>/dev/null || true\n")
                    append("ip -6 route flush cache 2>/dev/null || true\n")
                }
                val res = runSuScriptWithResult(script)
                if (res.success) {
                    Logs.i("RootRouteController: prepared Root environment (mtu=$mtu)")
                } else {
                    rootModeActive.set(false)
                    Logs.w("RootRouteController: failed to prepare Root environment (exit=${res.exitCode}, out=${res.output})")
                }
                res.success
            }
        }

    fun enableRootRouting(
        ipv6Mode: Int,
        privateVlan4Client: String,
        privateVlan6Client: String = VpnService.PRIVATE_VLAN6_CLIENT
    ) {
        val myGen = generation.incrementAndGet()
        val cfg = EnableConfig(ipv6Mode, privateVlan4Client, privateVlan6Client)
        lastEnableConfig = cfg
        scope.launch {
            applyEnableWithRetry(myGen, cfg)
        }
    }

    fun enableRootRouting(ipv6Enabled: Boolean, privateVlan4Client: String) {
        enableRootRouting(
            ipv6Mode = if (ipv6Enabled) IPv6Mode.ENABLE else IPv6Mode.DISABLE,
            privateVlan4Client = privateVlan4Client,
            privateVlan6Client = VpnService.PRIVATE_VLAN6_CLIENT
        )
    }

    fun resyncIfEnabled() {
        val cfg = lastEnableConfig ?: return
        if (!active.get()) return
        val myGen = generation.incrementAndGet()
        scope.launch {
            applyEnableWithRetry(myGen, cfg)
        }
    }

    private suspend fun applyEnableWithRetry(myGen: Long, cfg: EnableConfig) {
        val script = buildEnableScript(cfg.ipv6Mode, cfg.privateVlan4Client, cfg.privateVlan6Client)
        val totalAttempts = RETRY_DELAYS_MS.size + 1
        for (attempt in 0 until totalAttempts) {
            if (generation.get() != myGen) return
            val result = mutex.withLock {
                if (generation.get() != myGen) return@withLock null
                val res = runSuScriptWithResult(script)
                if (res.success) {
                    active.set(true)
                    Logs.i("RootRouteController: enabled UID=0 policy routing (${res.output})")
                }
                res
            } ?: return

            if (result.success) return

            val retryable = !result.timedOut &&
                (result.exitCode == EXIT_ERR_NO_TUN_DEV || result.exitCode == EXIT_ERR_NO_TUN_TABLE)
            if (!retryable || attempt >= RETRY_DELAYS_MS.size) {
                Logs.w("RootRouteController: enableRootRouting failed after ${attempt + 1} attempt(s): exit=${result.exitCode}, out=${result.output}")
                return
            }
            delay(RETRY_DELAYS_MS[attempt])
        }
    }

    fun disableRootRouting(sync: Boolean = false) {
        generation.incrementAndGet()
        lastEnableConfig = null
        val hadActive = active.getAndSet(false)
        val action: suspend () -> Unit = {
            mutex.withLock {
                active.set(false)
                val res = runSuScriptWithResult(buildDisableScript())
                if (res.success) {
                    if (hadActive) {
                        Logs.i("RootRouteController: cleaned up UID=0 policy routing rule (pref $RULE_PREF)")
                    }
                } else {
                    Logs.w("RootRouteController: cleanup failed (exit=${res.exitCode}, out=${res.output})")
                }
            }
        }
        if (sync) {
            runBlocking { action() }
        } else {
            scope.launch { action() }
        }
    }

    fun stopRootCoreAndCleanup(sync: Boolean = false) {
        generation.incrementAndGet()
        lastEnableConfig = null
        active.set(false)
        rootModeActive.set(false)
        hotspotActive.set(false)
        hotspotGeneration.incrementAndGet()
        hotspotJob?.cancel()
        hotspotJob = null
        val pidFile = defaultPidFilePath()
        val action: suspend () -> Unit = {
            mutex.withLock {
                active.set(false)
                rootModeActive.set(false)
                val res = runSuScriptWithResult(buildCleanupCommands(includeTunAndCore = true, pidFilePath = pidFile))
                if (res.success) {
                    Logs.i("RootRouteController: stopped root core and cleaned up routes/iptables")
                } else {
                    Logs.w("RootRouteController: root core cleanup exited with ${res.exitCode}: ${res.output}")
                }
            }
        }
        if (sync) {
            runBlocking { action() }
        } else {
            scope.launch { action() }
        }
    }

    fun cleanupSyncBounded(timeoutMs: Long = 2000L) {
        if (!isAnyRootStateActive()) return
        val wasRootMode = rootModeActive.get()
        val hadRootTakeover = active.get()
        val hadHotspot = hotspotActive.get()
        runBlocking {
            withTimeoutOrNull(timeoutMs) {
                if (wasRootMode) {
                    stopRootCoreAndCleanup(sync = true)
                } else {
                    if (hadRootTakeover) disableRootRouting(sync = true)
                    if (hadHotspot) stopHotspotSharing(sync = true)
                }
            }
        }
    }

    fun cleanupAll() {
        stopRootCoreAndCleanup(sync = true)
    }
}
