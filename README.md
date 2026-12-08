# TsukimiBox

基于 [NekoBox for Android](https://github.com/MatsuriDayo/NekoBoxForAndroid) 的 sing-box 客户端。内核为 **sing-box 1.14.0-neko-1**，界面使用 Material 3，支持 Android TV。

> A sing-box Android client based on NekoBox, running sing-box 1.14 with a Material 3 UI.

## 特性

- **sing-box 1.14 内核**：完整迁移到新的 DNS server / inbound rule action / WireGuard endpoint 格式。
- **DNS 与分流**：内置 DNS 方案、Clash Meta 风格 Hosts、nameserver-policy、Fake-IP 范围与过滤。
- **Root (UID=0) 流量接管**：分应用代理、策略路由、TCP / UDP / DNS 分流与流量统计。
- **热点共享 VPN**：热点 / USB / 蓝牙网络共享的客户端流量经 VPN 转发（需 Root，VPN 或 Root 模式）。
- **延迟测试**：基于 sing-box RTT，只测首字节往返时间；可调并发数与单节点超时。
- **流量监控**：按应用、按周期统计并本地持久化，无需 Clash 面板。
- **Android TV**：遥控器 D-pad 焦点导航、TV banner 与 leanback 入口。
- **Material 3**：完整设计令牌、21 套 HCT 色调主题、日夜模式、动态取色与可选液态玻璃外观。

## 界面与主题

- UI 按 Material 3 规范实现（View / XML），色彩值由官方 `@material/material-color-utilities` 的 HCT 色调生成，产物提交在 `app/src/main/res/values/colors_m3.xml`（深色在 `values-night/`），构建时不需要 Node。
- 主题、组件样式与动效位于 `app/src/main/res/values/themes.xml`、`res/anim/`、`res/interpolator/`。
- 设置页分类可折叠；外观相关选项集中在「外观与主题」。
- 液态玻璃为可选开关：半透明磨砂表面、主题渐变与高光描边；Android 12+ 对话框支持系统背景模糊。
- Material 3 合规性基线见 [docs/MD3_AUDIT.md](docs/MD3_AUDIT.md)。

## 网络与代理

### Root (UID=0) 流量接管

- **分应用代理**：应用列表提供 `Root (UID=0)` 选项；代理模式下自动反转为黑名单（`addDisallowedApplication`），绕过模式下反之。
- **策略路由（可选）**：开启「强制接管 Root 流量」后，VPN 建立时通过 `su` 注入 `uidrange 0-0` 的高优先级 `ip rule`，停止时自动清理。
- **路由与统计**：自定义路由规则支持 `user_id: [0]`，流量监控页可单独查看 Root 的实时与历史流量。

### 热点共享 VPN

- 设置 → 路由 → 开启「热点共享 VPN」，仅支持 VPN 与 Root (Auto Redirect) 模式，需要 Root。
- 自动识别热点 / USB / 蓝牙共享的下游接口，用 `ip rule` 将客户端流量导向专用 `2088` 路由表，默认路由指向 VPN tun；局域网、链路本地与组播仍走主表。
- IPv4 / IPv6 单栈时阻断另一协议族，避免热点客户端从物理链路泄漏。
- 自动维护 `TSUKIMI_HOTSPOT` 防火墙链放行 tethering 转发；关闭服务或开关时清理规则、路由表与链。

### DNS 与分流

- **内置 DNS 方案**：默认 / 防污染 / Fake-IP / 仅直连 / 自定义预设，统一管理远程 DNS、直连 DNS、Fake-IP 范围与过滤域名。
- **Hosts 覆写**：语义与 Clash Meta hosts 一致，支持精确域、`*.example.com`、`+.example.com`，可配多个 A / AAAA 记录或 CNAME。
- **DNS 策略**：对应 `dns.nameserver-policy`，可把指定域名交给远程、直连、系统或自定义 DNS。
- **规则优先级**：Hosts > DNS 策略 > Fake-IP 过滤 > 强制直连 > 回环保护 > 用户路由规则。

### 延迟测试

- URL 测试使用 sing-box 的 RTT 标准：只测首字节往返时间，不读取响应体，不依赖带宽。
- 设置 → 测速可配置测试地址、并发数（2 / 4 / 5 / 8 / 10）与单节点超时（2 / 3 / 5 / 8 秒）。
- 节点列表 URL Test、底部状态栏测速与 Root 模式测速共用同一份配置。

## 支持协议

SOCKS (4 / 4a / 5)、HTTP(S)、SSH、Shadowsocks、VMess、Trojan、VLESS、AnyTLS、ShadowTLS、TUIC、Hysteria 1 / 2、WireGuard。

另可通过[插件](https://github.com/MatsuriDayo/plugins/releases)支持 Trojan-Go、NaïveProxy、Mieru。

## 支持订阅

Shadowsocks、ClashMeta、v2rayN 等常见格式，以及 sing-box outbound 格式（仅解析节点，忽略分流规则）。

## 构建

### 云端（推荐）

仓库已配置 GitHub Actions（`ubuntu-latest`）：

1. Secrets：`ARM_RELEASE_KEYSTORE_BASE64`、`ARM_RELEASE_KEYSTORE_PASS`、`ARM_RELEASE_ALIAS_NAME`、`ARM_RELEASE_ALIAS_PASS`。
2. Variables：`APK_SIGNING_CERT_SHA256` 作为签名指纹校验基准。
3. Actions → **Build Signed APK** → Run workflow（`flavor=oss`，`publish_release=true` 自动更新 Release）。

推送 `main` 也会自动构建并发布；仅修改 Markdown / `docs/` 的提交会被 `paths-ignore` 跳过。版本号唯一来源是 [`nb4a.properties`](nb4a.properties)，Release 正文来自 [`RELEASE_NOTES.md`](RELEASE_NOTES.md)。

### 本地

```bash
# 内核（首次约 5-10 分钟）
bash ./run lib core

# 正式包（产物在 app/build/outputs/apk/oss/release/）
./gradlew :app:assembleOssRelease
```

只出 ARM 双架构（与正式发布一致）：

```bash
TSUKIMIBOX_ARM_ONLY=1 ./gradlew :app:assembleOssRelease
```

签名密钥、环境变量与排障细节见 [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)，密钥本身见 [docs/SIGNING.md](docs/SIGNING.md)。

> v1.0.4 更换了签名证书，与 v1.0.3 及更早版本无法覆盖安装，升级需先卸载；1.0.4 及之后版本沿用同一证书。

## 内核更新

内核版本固定在 `buildScript/lib/core/get_source_env.sh`。完整升级流程（选版本、打补丁、依赖对齐、API 适配、配置 schema 迁移、验证清单）见 [docs/CORE_UPDATE.md](docs/CORE_UPDATE.md)。

## 已知问题

- **OriginOS 6 中国大陆版**设备上可能出现网络连接失败，原因未定位；原版 NekoBox 1.4.2 无此问题。遇到请保存日志提 Issue，或改用原项目。
- TUN 实现可在设置中切换（gVisor / system / mixed）。VpnService 模式下应用自身被排除在 VPN 外；system / mixed 若出现 TCP 异常请切回 gVisor。

## 目录结构

```text
app/                 Android UI、配置生成（ConfigBuilder）、路由与流量统计
libcore/             Go 内核桥接（gomobile bind 出 libcore.aar）
buildScript/         内核拉取与构建脚本；patches/ 存放上游补丁
buildSrc/            Gradle 约定插件（ABI、版本号、签名配置）
docs/                开发、内核、签名、设计审计与更新日志
.github/workflows/   云端构建与发布
```

## 文档

完整索引见 [docs/README.md](docs/README.md)。

| 文档 | 内容 |
|---|---|
| [docs/CHANGELOG.md](docs/CHANGELOG.md) | 历史版本更新日志（最新在前） |
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) | 本地 / 云端构建、版本与发布流程、CI、分支与仓库规则 |
| [docs/CORE_UPDATE.md](docs/CORE_UPDATE.md) | 上游 sing-box 内核升级全流程 |
| [docs/SIGNING.md](docs/SIGNING.md) | 签名密钥、指纹、备份与轮换 |
| [docs/MD3_AUDIT.md](docs/MD3_AUDIT.md) | Material 3 合规性自检基线 |
| [docs/v1.0.4-device-check.md](docs/v1.0.4-device-check.md) | v1.0.4 实机验收记录（历史） |

## Credits

- Core: [SagerNet/sing-box](https://github.com/SagerNet/sing-box) / [MatsuriDayo/sing-box](https://github.com/MatsuriDayo/sing-box)
- GUI: [shadowsocks/shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android)、[SagerNet/SagerNet](https://github.com/SagerNet/SagerNet)
- Web Dashboard: [Yacd-meta](https://github.com/MetaCubeX/Yacd-meta)

## License

本项目以 [GPL-3.0-or-later](LICENSE) 授权，与上游 NekoBox / SagerNet 保持一致。

再分发或修改后发布时，请保留版权声明、附上完整许可证文本并提供对应源码。Release 中的 `TsukimiBox-<版本>-source-sanitized.zip` 即为此用途。