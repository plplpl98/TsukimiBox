package io.nekohasekai.sagernet.bg

import io.nekohasekai.sagernet.IPv6Mode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RootRouteControllerScriptTest {

    @Test
    fun enableScript_usesIifLoFwmark30000AndSymbolicTables() {
        val script = RootRouteController.buildEnableScript(
            ipv6Mode = IPv6Mode.PREFER,
            privateVlan4Client = "172.19.0.1",
            privateVlan6Client = "fdfe:dcba:9876::1"
        )
        assertTrue(script.contains("ip -4 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref 12500"))
        assertTrue(script.contains("ip -6 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref 12500"))
        assertTrue(script.contains("while ip -4 rule del pref 12500"))
        assertTrue(script.contains("while ip -6 rule del pref 9990"))
        assertTrue(script.contains("ip -6 route flush cache"))
        assertFalse("Must accept symbolic table names like tun0", script.contains("grep -Eq '^[0-9]+$'"))
        assertFalse("Must not force exit 0", script.endsWith("exit 0") || script.endsWith("exit 0\n"))
        assertTrue("Must exclude dummy tables", script.contains("dummy.*"))
        assertTrue("Must exclude *_local tables", script.contains(".*_local"))
    }

    @Test
    fun enableScript_ipv6DisableAddsUnreachableRule() {
        val script = RootRouteController.buildEnableScript(
            ipv6Mode = IPv6Mode.DISABLE,
            privateVlan4Client = "172.19.0.1",
            privateVlan6Client = "fdfe:dcba:9876::1"
        )
        assertTrue(script.contains("ip -4 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref 12500"))
        assertTrue(script.contains("ip -6 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 unreachable pref 12500"))
    }

    @Test
    fun enableScript_ipv6OnlyProbesV6AndSkipsV4Rule() {
        val script = RootRouteController.buildEnableScript(
            ipv6Mode = IPv6Mode.ONLY,
            privateVlan4Client = "172.19.0.1",
            privateVlan6Client = "fdfe:dcba:9876::1"
        )
        assertTrue(script.contains("ip -6 -o addr show"))
        assertTrue(script.contains("ip -6 route show table all dev"))
        assertFalse(script.contains("ip -4 rule add"))
        assertTrue(script.contains("ip -6 rule add from all iif lo fwmark 0x0/0x30000 uidrange 0-0 lookup \"\$TUN_TABLE\" pref 12500"))
    }

    @Test
    fun hotspotEnableScript_routesClientsIntoLiveTunWithNat() {
        val script = RootRouteController.buildHotspotEnableScript(
            ipv6Mode = IPv6Mode.ENABLE,
            privateVlan4Client = "172.19.0.1",
            privateVlan6Client = "fdfe:dcba:9876::1",
            interfaces = listOf("wlan1", "rndis0")
        )
        // Candidate tuns are validated by the route add, so a stale down tun cannot win.
        assertTrue(script.contains("for n in \$(ip -4 -o addr show"))
        assertTrue(script.contains("if ip -4 route replace default dev \"\$n\" table 2088"))
        assertTrue(script.contains("TUN4=\"\$n\""))
        // Client traffic is policy-routed into table 2088.
        assertTrue(script.contains("ip -4 rule add iif \"\$i\" lookup 2088 pref 12600"))
        // Private destinations stay on main for LAN access.
        assertTrue(script.contains("ip -4 rule add iif \"\$i\" to 192.168.0.0/16 lookup main pref 12550"))
        // Forwarding and reverse-path checks.
        assertTrue(script.contains("echo 1 > /proc/sys/net/ipv4/ip_forward"))
        assertTrue(script.contains("echo 0 > /proc/sys/net/ipv4/conf/\"\$TUN4\"/rp_filter"))
        // Source NAT, restored by conntrack on the reply path.
        assertTrue(script.contains("ipt -t nat -N TSUKIMI_HOTSPOT_NAT"))
        assertTrue(script.contains("-o \"\$TUN4\" -j MASQUERADE"))
        assertTrue(script.contains("ipt -I FORWARD 1 -j TSUKIMI_HOTSPOT"))
        // xtables calls wait for the lock and a missing filter table is reported, not hidden.
        assertTrue(script.contains("ipt() { iptables -w 5 \"\$@\"; }"))
        assertTrue(script.contains("ERR:NO_FIREWALL"))
        // Hardware/eBPF tethering offload bypasses policy routing; it must be off, and the
        // previous value must be saved so teardown can restore it.
        assertTrue(script.contains("settings put global tether_offload_disabled 1"))
        assertTrue(script.contains("settings get global tether_offload_disabled 2>/dev/null > /data/local/tmp/.tsukimibox_tether_offload"))
        assertTrue(script.contains("RULE_IFACES="))
        assertTrue(script.contains("ip rule show"))
    }

    @Test
    fun hotspotEnableScript_ipv6OnlyBlocksV4AndUsesV6Tun() {
        val script = RootRouteController.buildHotspotEnableScript(
            ipv6Mode = IPv6Mode.ONLY,
            privateVlan4Client = "172.19.0.1",
            privateVlan6Client = "fdfe:dcba:9876::1",
            interfaces = listOf("wlan1")
        )
        assertFalse(script.contains("for n in \$(ip -4 -o addr show"))
        assertTrue(script.contains("ip -4 rule add iif \"\$i\" unreachable pref 12600"))
        assertTrue(script.contains("for n in \$(ip -6 -o addr show"))
        assertTrue(script.contains("echo 1 > /proc/sys/net/ipv6/conf/all/forwarding"))
    }

    @Test
    fun hotspotCleanupScript_removesNatChainAndRoutes() {
        val cleanup = RootRouteController.buildHotspotCleanupScript()
        assertTrue(cleanup.contains("ipt -t nat -D POSTROUTING -j TSUKIMI_HOTSPOT_NAT"))
        assertTrue(cleanup.contains("ipt -t nat -X TSUKIMI_HOTSPOT_NAT"))
        assertTrue(cleanup.contains("ip -4 route flush table 2088"))
        assertTrue(cleanup.contains("ip -6 route flush table 2088"))
        // Teardown restores the exact pre-sharing value, including "unset".
        assertTrue(cleanup.contains("settings delete global tether_offload_disabled"))
        assertTrue(cleanup.contains("settings put global tether_offload_disabled \"\$prev\""))
        assertTrue(cleanup.contains("rm -f /data/local/tmp/.tsukimibox_tether_offload"))
    }

    @Test
    fun disableAndCleanupScripts_loopDeletesAndFlushBothFamilies() {
        val disable = RootRouteController.buildDisableScript()
        assertTrue(disable.contains("while ip -4 rule del pref 12500"))
        assertTrue(disable.contains("while ip -6 rule del pref 12500"))
        assertTrue(disable.contains("ip -4 route flush cache"))
        assertTrue(disable.contains("ip -6 route flush cache"))

        val cleanup = RootRouteController.buildCleanupCommands(includeTunAndCore = true, pidFilePath = "/tmp/root.pid")
        assertTrue(cleanup.contains("1 2 3 4 5 6 7 8 9 10 11 12 13 14 15"))
        assertTrue(cleanup.contains("ip6tables -t nat -F sing-box-output"))
        assertTrue(cleanup.contains("ip link delete dev tun0"))
    }
}
