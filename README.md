# TsukimiBox

基于 [NekoBox for Android](https://github.com/MatsuriDayo/NekoBoxForAndroid) 的 sing-box 客户端，内核为 **sing-box 1.14.0-neko-1**，界面使用 Material 3。

> A sing-box Android client based on NekoBox, running sing-box 1.14 with a Material 3 UI.

## 特性

- **sing-box 1.14 内核**：完整迁移到新的 DNS server / inbound rule action / WireGuard endpoint 格式
- **Clash Meta 风格 DNS 覆写**：内置 DNS 方案预设（默认 / 防污染 / Fake-IP / 仅直连）、Fake-IP 范围与过滤、Hosts、nameserver-policy
- **液态玻璃外观**：半透明磨砂表面、主题渐变与高光描边，Android 12+ 对话框支持背景模糊
- **Root (UID=0) 流量接管**：分应用代理、路由分流（TCP / UDP / DNS）与流量统计（见下节）
- **热点共享 VPN**：热点 / USB / 蓝牙网络共享的客户端流量经 VPN 转发（需 Root，VPN 或 Root 模式）
- **流量监控**：按应用、按周期统计并本地持久化，无需 Clash 面板
- **Android TV**：遥控器 D-pad 焦点导航、TV banner、leanback 入口
- **Material 3**：完整 M3 设计令牌（色彩 / 字阶 / 形状 / 层阶 / 动效）、21 套 HCT 色调主题、日间/夜间、圆角卡片与 M3 抽屉，Android 12+ 支持壁纸动态取色

## 设计系统

UI 按 Material 3 规范实现（View/XML 体系），色彩值由官方 `@material/material-color-utilities`
的 HCT 色调生成，生成产物直接提交在 `app/src/main/res/values/colors_m3.xml`（深色在 `values-night/`），
构建时无需 Node。主题、组件样式与动效见 `app/src/main/res/values/themes.xml`、
`res/anim/`、`res/interpolator/`。合规性自检结果见 **[docs/MD3_AUDIT.md](docs/MD3_AUDIT.md)**。

## Root (UID=0) 流量接管

- **分应用代理**：列表顶部提供 `Root (UID=0)` 选项；代理模式下自动反转为黑名单（`addDisallowedApplication`）以突破 Android 无法对 UID=0 调用 `addAllowedApplication` 的限制，绕过模式下反之。
- **策略路由（可选）**：开启「强制接管 Root 流量」后，VPN 建立时通过 `su` 注入 `uidrange 0-0` 的高优先级 `ip rule`，停止时自动清理。
- **路由与统计**：自定义路由规则支持 `user_id: [0]`，流量监控页可单独查看 Root 的实时与历史流量。

## 热点共享 VPN

- 设置 → 路由 → 开启「热点共享 VPN」，仅支持 VPN 与 Root (Auto Redirect) 模式，需要 Root。
- 自动识别热点 / USB / 蓝牙共享的下游接口，用 `ip rule` 把客户端流量导向专用的 `2088` 路由表，默认路由指向 VPN tun；局域网、链路本地与组播仍走主表，不影响客户端访问内网设备。
- IPv4 / IPv6 单栈时会阻断另一协议族，避免热点客户端从物理链路泄漏。
- 自动维护 `TSUKIMI_HOTSPOT` 防火墙链放行 tethering 转发；关闭服务或开关时清理规则、路由表与链。

## 支持协议

SOCKS (4/4a/5)、HTTP(S)、SSH、Shadowsocks、VMess、Trojan、VLESS、AnyTLS、ShadowTLS、TUIC、Hysteria 1/2、WireGuard。
另可通过[插件](https://github.com/MatsuriDayo/plugins/releases)支持 Trojan-Go、NaïveProxy、Mieru。

## 支持订阅

Shadowsocks / ClashMeta / v2rayN 等常见格式，以及 sing-box outbound 格式（仅解析节点，忽略分流规则）。

## 构建

云端（推荐，仓库已配置 GitHub Actions，`ubuntu-latest`）：

1. 仓库 Secrets 已配置 `ARM_RELEASE_KEYSTORE_BASE64`、`ARM_RELEASE_KEYSTORE_PASS`、`ARM_RELEASE_ALIAS_NAME`、`ARM_RELEASE_ALIAS_PASS`，变量 `APK_SIGNING_CERT_SHA256` 为签名指纹基准
2. Actions → **Build Signed APK** → Run workflow（`flavor=oss`，`publish_release=true` 会自动更新 Release）

本地：

```bash
# 内核（首次约 5-10 分钟）
bash ./run lib core
# APK（产物位于 app/build/outputs/apk/oss/release/）
./gradlew :app:assembleOssRelease
```

只出 ARM 双架构（与正式发布一致）：

```bash
TSUKIMIBOX_ARM_ONLY=1 ./gradlew :app:assembleOssRelease
```

签名密钥、环境变量与排障细节见 **[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)**，密钥本身见 **[docs/SIGNING.md](docs/SIGNING.md)**。

> v1.0.4 更换了签名证书，与 v1.0.3 及更早版本**无法覆盖安装**，升级需先卸载旧版。指纹与历史密钥见 [docs/SIGNING.md](docs/SIGNING.md)。

## 内核更新

内核版本固定在 `buildScript/lib/core/get_source_env.sh`，完整升级流程（依赖、补丁、API 适配、验证）见 **[docs/CORE_UPDATE.md](docs/CORE_UPDATE.md)**。

## 已知问题

- **OriginOS 6 中国大陆版**设备上可能出现网络连接失败，原因未定位；原版 NekoBox 1.4.2 无此问题。遇到请保存日志提 Issue，或改用原项目。
- TUN 实现可在设置中切换（gVisor / system / mixed）。VpnService 模式下应用自身被排除在 VPN 外，system/mixed 若出现 TCP 异常请切回 gVisor。

## 目录结构

```
app/                 Android UI 与配置生成（ConfigBuilder）
libcore/             Go 内核桥接（gomobile bind）
buildScript/         内核拉取与构建脚本，patches/ 存放上游补丁
buildSrc/            Gradle 约定插件（ABI 选择、版本号、签名配置）
docs/                内核升级、签名、开发与设计文档
.github/workflows/   云端构建
```

文档索引：

| 文档 | 内容 |
|---|---|
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) | 本地/云端构建、版本与发布流程、CI 说明、分支策略、排障 |
| [docs/CORE_UPDATE.md](docs/CORE_UPDATE.md) | 上游 sing-box 内核升级全流程（依赖、补丁、API 适配、配置 schema 迁移） |
| [docs/SIGNING.md](docs/SIGNING.md) | 签名密钥、指纹、备份与轮换 |
| [docs/MD3_AUDIT.md](docs/MD3_AUDIT.md) | Material 3 合规性自检 |

## Credits

- Core: [SagerNet/sing-box](https://github.com/SagerNet/sing-box) / [MatsuriDayo/sing-box](https://github.com/MatsuriDayo/sing-box)
- GUI: [shadowsocks/shadowsocks-android](https://github.com/shadowsocks/shadowsocks-android)、[SagerNet/SagerNet](https://github.com/SagerNet/SagerNet)
- Web Dashboard: [Yacd-meta](https://github.com/MetaCubeX/Yacd-meta)

## License

本项目以 [GPL-3.0-or-later](LICENSE) 授权，与上游 NekoBox / SagerNet 保持一致。
再分发或修改后发布时请保留版权声明、附上完整许可证文本并提供对应源码（本仓库的 `source-sanitized.zip` 发布产物即为此用途）。