## TsukimiBox 2.0.1

> 沿用 1.0.4 的签名证书，可直接覆盖安装。完整历史见 [更新日志](https://github.com/plplpl98/TsukimiBox/blob/master/docs/CHANGELOG.md)。

### 新增

- **测速条显示出口 IP**：点击底部测速条后，延迟下方会同时显示当前出口 IP 与所属国家/地区；IP 查询与延迟测试并发执行，不增加显示出来的延迟。
- **IP 地区检测**：工具 → 网络 新增检测卡片，显示当前出口 IP 与所属国家/地区。
- **内置 3 个免费 API**：ipwho.is（默认）、ipapi.co、myip.com，均无需 Key、支持 HTTPS；设置 → 杂项可切换，或填写自定义 HTTPS JSON 接口。

### 改进

- IP 地区只保留到国家层级；自定义接口兼容 `ip` / `query` 与 `country` / `country_name` 等字段，缺少 `https://` 时自动补全。
- 电视端界面缩放（85% / 100% / 115% / 130% / 150%）与 D-pad 焦点框继续适配；测速结果不再抢占遥控器焦点。
- 设置页为分组 Material 列表，分类可折叠；液态玻璃外观及其依赖已完全移除，恢复全部 ABI。

### 修复

- **热点共享 VPN**：补上 IPv4 转发、tun 接口 `rp_filter` 关闭与客户端源地址 NAT（MASQUERADE），修复热点 / USB 共享客户端无法经 VPN 上网的问题；清理规则同时移除 NAT 链，避免残留。
- 热点共享在 VPN 与 Root 模式下都会等待 tun 就绪后再下发规则，失败时保留日志并重试。

### 下载

- `TsukimiBox-2.0.1-arm64-v8a.apk`
- `TsukimiBox-2.0.1-armeabi-v7a.apk`
- `TsukimiBox-2.0.1-source-sanitized.zip`
- `SHA256SUMS.txt`