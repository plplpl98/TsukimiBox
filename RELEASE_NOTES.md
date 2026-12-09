## TsukimiBox 2.0.2

> 沿用 1.0.4 的签名证书，可直接覆盖安装。完整历史见 [更新日志](https://github.com/plplpl98/TsukimiBox/blob/master/docs/CHANGELOG.md)。

### 新增

- **节点地区标签**：节点列表在延迟旁显示节点国家/地区（如 `65ms · 香港`），读取订阅名中的中文地名、国家代码或旗帜，不额外发起请求。
- **测速条显示出口 IP**：点击底部测速条后，延迟下方显示当前真实出口 IP 与所属国家/地区。IP 查询通过本地代理出口发起，开启 VPN 时反映节点位置，而不是手机本地地址。
- **IP 地区检测**：工具 → 网络新增检测卡片；内置 3 个免费 API（ipwho.is / ipapi.co / myip.com），设置 → 杂项可切换或填写自定义 HTTPS JSON 接口。

### 改进

- IP 地区只保留到国家层级；自定义接口兼容 `ip` / `query` 与 `country` / `country_name` 等字段，缺少 `https://` 时自动补全。
- 电视端界面缩放与 D-pad 焦点框继续适配；测速结果不抢占遥控器焦点。

### 修复

- **热点共享 VPN**：
  - 补上 IPv4 转发、tun 接口 `rp_filter` 关闭与客户端源地址 NAT，修复热点客户端无法经 VPN 上网。
  - 只选择处于 UP 状态的 tun，避免重启后残留的 down 接口让路由下发失败。
  - 排除带默认路由的上行接口，并排除带全局 IPv6 的 Wi-Fi 客户端接口，避免把手机自身连接的热点/网络流量错误导入 VPN。
  - 清理 NAT 链，避免规则残留。
  - iptables 调用加 `-w` 等待锁，避免与系统共享框架争抢时丢规则；缺少 filter 表时明确报错而不是静默半成功。
  - 开启开关前校验 Root，未授权时直接提示，不再出现「开关打开但无效果」。

### 下载

- `TsukimiBox-2.0.2-arm64-v8a.apk`
- `TsukimiBox-2.0.2-armeabi-v7a.apk`
- `TsukimiBox-2.0.2-source-sanitized.zip`
- `SHA256SUMS.txt`