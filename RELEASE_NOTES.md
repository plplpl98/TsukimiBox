## TsukimiBox 2.1

> 沿用 1.0.4 的签名证书，可直接覆盖安装。完整历史见 [更新日志](https://github.com/plplpl98/TsukimiBox/blob/master/docs/CHANGELOG.md)。

### 界面

- 设置页按分区着色：图标底板与标题指示条分别使用主色、次色、第三色调，列表不再是单一颜色。
- 设置分组共享圆角表面，行间加入细分割线，页面背景加入渐变层次；主题选中色板显示对比色描边与勾选标记，选中项在任何主色下都清晰可辨。
- 卡片统一为 16dp 圆角与表面容器色，当前节点标记改为圆角胶囊，工具栏底部增加 1dp 分隔线。

### 修复

- **热点共享 VPN 仍然无效**：
  - 开启共享时关闭 Android 的 eBPF / 硬件 tethering offload（`tether_offload_disabled=1`）。offload 会在策略路由与 netfilter 之前直接把客户端流量转发到上行，规则完全看不到这些包；关闭共享时恢复进入共享前的原始设置。
  - 热点接口改为优先从系统自己的 tether 规则（`ip rule` 中的 `iif <下游>`）识别，热点 AP 即使带有委派的全局 IPv6 前缀也不会被误排除。
  - Wi-Fi 客户端接口改用当前连接的网络接口精确排除，避免把手机自身 Wi-Fi 流量导入 VPN。
  - tun 通过实际下发 table 2088 路由来验证，忽略重启后残留的 down 接口。
  - 刷新规则时只清理规则本身、不改动 offload 开关，避免每次 60 秒自愈时短暂重新打开 offload。

### 改进

- 热点共享在暂无下游接口时也会定期运行规则脚本，由系统 tether 规则发现接口，热点晚于 VPN 开启时无需再手动重开开关。
- 校验 Root 时忽略 `su` 输出中的额外行，只匹配 uid `0`，减少个别 Root 管理器误判。

### 下载

- `TsukimiBox-2.1-arm64-v8a.apk`
- `TsukimiBox-2.1-armeabi-v7a.apk`
- `TsukimiBox-2.1-source-sanitized.zip`
- `SHA256SUMS.txt`