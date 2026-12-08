# 内核更新指南（sing-box）

> 适用内核：**1.14.0-neko-1**（`0bd0381c`）。最后核对：2026-12-08。
>
> 本文记录从 1.12.19-neko-1 升到 1.14.0-neko-1 的实际流程与踩坑，下次升级照此执行并更新文末版本基线。

## 0. 约束

- 内核代码**不**进本仓库，构建时由 `buildScript/lib/core/get_source.sh` 拉取固定 commit。
- 本仓库只存：pin 的 commit、`libcore/go.mod`、必要的上游补丁（`buildScript/lib/core/patches/`）、以及客户端配置生成的适配代码。
- 任何对上游源码的修改都必须落成 patch，否则 CI 拉新源码后会丢失。

## 1. 选定上游版本

内核基于 **MatsuriDayo/sing-box**（NekoBox 的定制分支），不是直接用 SagerNet 主干：

| 分支 | 用途 |
|---|---|
| `1.12.x` | 旧版，已弃用 |
| `1.14.x` | 当前使用（`0bd0381c`，1.14.0-neko-1） |

用 GitHub API 确认分支 HEAD 与提交信息：

```bash
curl -s https://api.github.com/repos/MatsuriDayo/sing-box/branches/1.14.x | grep sha
```

## 2. 更新 pin

`buildScript/lib/core/get_source_env.sh`：

```bash
export COMMIT_SING_BOX="0bd0381c146042237abacc831249a90ab753ef8e"
export COMMIT_LIBNEKO="1c47a3af71990a7b2192e03292b4d246c308ef0b"
```

`libneko` 一般不需要跟着升，除非它引用了被删除的 sing-box API。

## 3. 处理上游自身编不过的情况

分支 HEAD 可能不是自洽的。本次 1.14 分支就缺少 `boxapi` 的 `RoutedFlow` 实现，导致内核无法编译。

做法：

1. 在本地 clone 的上游源码里直接改好；
2. `git diff` 导出 patch 放到 `buildScript/lib/core/patches/`；
3. `get_source.sh` 在 checkout 后会自动 `git apply` 所有 patch：

```bash
git apply --whitespace=nowarn "$patch"
```

提交前用干净工作树验证：

```bash
git -C sing-box stash && git -C sing-box apply --check <patch> && git -C sing-box stash pop
```

## 4. 同步 libcore 依赖

1. `libcore/go.mod` 的 `go` 指令要与 sing-box 的 `go.mod` 一致（本次 `1.25.5`），不要保留旧的 `toolchain` 行。
2. 主要依赖跟上游对齐：

| 依赖 | 1.12 | 1.14 |
|---|---|---|
| `sagernet/sing` | 0.7.18 | 0.9.0-beta.4 |
| `sagernet/sing-tun` | 0.7.10 | 0.9.0-beta.4 |
| `sagernet/quic-go` | 0.52.0-sing-box-mod.3 | 0.61.0-sing-box-mod.7 |
| `sagernet/gvisor` | 20250325 | 20260727.0-sing-box-mod.1 |

3. **gvisor 伪版本陷阱**：`v0.0.0-20260727.0-sing-box-mod.1` 的预发布标识按 semver 反而小于 `v0.0.0-20250325023245-...`，MVS 会选旧版，编译报 `WritePacketDirect undefined`。必须在 `go.mod` 里显式写新版本。
4. `libcore/go.mod` 中新增/删除依赖后执行：

```bash
cd libcore && go mod tidy
```

## 5. libcore API 适配（本次改动）

| 文件 | 改动 |
|---|---|
| `box.go` | 注册 `adapter.PlatformInterface`；`box.Context` 增加 certificate registry 参数；`ResetAllConnections` 改用 `adapter.ConnectionManager.CloseAll()` |
| `platform_box.go` | 实现 1.14 的 `adapter.PlatformInterface`（`OpenInterface`、`FindConnectionOwner`、`MyInterfaceAddress` 等） |
| `dns_box.go` | `platformLocalDNSTransport` 补 `Reset()` / `ExchangeAsync()` |
| `interface_monitor.go` | `MyInterface()` → `MyInterfaces() []string` |
| `box_include.go` / `cmd/*/main.go` | 删除已移除的 `wireguard.RegisterOutbound`；`box.Context` 补参数 |

编译验证（四 ABI）：

```bash
GOOS=android GOARCH=arm64 CGO_ENABLED=1 CC=... \
  go build -tags 'with_conntrack,with_gvisor,with_quic,with_wireguard,with_utls,with_clash_api' ./...
```

## 6. 客户端配置生成迁移（最容易漏）

内核升级后，**App 生成的 JSON** 也要跟新 schema。务必先跑下面的命令，把所有解码期硬报错列出来：

```bash
grep -rn 'removed in sing-box\|is deprecated in sing-box' sing-box/option sing-box/protocol sing-box/route
```

本次 1.14 命中并已修复的有：

1. **DNS**：旧 server 格式与顶层 `dns.fakeip` 全部删除。
   - `{"address":"local"}` → `{"type":"local"}`
   - `{"address":"8.8.8.8"}` → `{"type":"udp","server":"8.8.8.8"}`
   - `{"address":"https://host/dns-query"}` → `{"type":"https","server":"host","path":"/dns-query"}`
   - `{"address":"fakeip"}` → `{"type":"fakeip","inet4_range":...}`
   - `"rcode://success"` → 规则动作 `{"action":"predefined","rcode":0}`
   - `detour: "direct"` 指向空 direct outbound 会被拒绝，直接删掉
   - `address_resolver` → `domain_resolver`

2. **inbound 旧字段**：`sniff` / `sniff_override_destination` / `domain_strategy` 删除，改为规则动作：

```jsonc
{ "inbound": ["tun-in"], "action": "sniff", "sniffer": ["http","tls","quic"] },
{ "inbound": ["tun-in"], "action": "resolve", "strategy": "prefer_ipv4" }
```

3. **TUN 地址**：`inet4_address` / `inet6_address` → `address`；`inet4/inet6_route_exclude_address` → `route_exclude_address`。

4. **WireGuard**：outbound 在 1.13 删除，改为 endpoint：

```jsonc
"endpoints": [{
  "type": "wireguard", "tag": "wg0", "address": ["10.0.0.2/32"],
  "private_key": "...",
  "peers": [{ "address": "1.2.3.4", "port": 51820, "public_key": "...",
              "allowed_ips": ["0.0.0.0/0","::/0"] }]
}]
```

endpoint 的 tag 仍可被 selector / `route.final` 引用（`OutboundManager.Outbound()` 会回退到 endpoint）。

## 7. 验证清单

按顺序跑，能覆盖绝大多数问题：

1. `go build ./...`（含生产 tags）四 ABI 通过
2. `gomobile bind` 产出 `libcore.aar`（校验 Go→Java 导出 API）
3. **合成配置 smoke test**：用 Host 版内核跑一份包含 TUN 新字段、endpoint、selector、新 DNS、sniff/resolve/predefined 的配置，确认 `sing-box started`
4. `./gradlew :app:assembleOssDebug`（真实 AAR 编译，验证客户端代码）
5. 云端 `Build Signed APK` 全流程通过

## 8. 云端构建

CI 使用 `ubuntu-latest`，前置安装：

- `platforms;android-35`、`build-tools;35.0.1`、`ndk;27.2.12479018`
- Go 1.25.x、JDK 17
- 签名 secrets：`ARM_RELEASE_KEYSTORE_BASE64` / `ARM_RELEASE_KEYSTORE_PASS` / `ARM_RELEASE_ALIAS_NAME` / `ARM_RELEASE_ALIAS_PASS`，变量 `APK_SIGNING_CERT_SHA256`（见 [SIGNING.md](SIGNING.md)）

libcore 有缓存（key 基于 workflow + libcore 源码哈希），只改 app 时构建约 6 分钟。

## 9. 当前版本基线

| 项 | 值 |
|---|---|
| sing-box | `0bd0381c`（1.14.0-neko-1） |
| libneko | `1c47a3af` |
| 补丁 | `patches/sing-box-1.14.0-neko-1-boxapi-routed-flow.patch` |
| go | 1.25.5 |
| CI | `.github/workflows/build-signed-apk.yml`（ubuntu-latest） |