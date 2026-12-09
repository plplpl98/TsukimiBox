## TsukimiBox 2.0

> 沿用 1.0.4 的签名证书，可直接覆盖安装。完整历史见 [更新日志](https://github.com/plplpl98/TsukimiBox/blob/main/docs/CHANGELOG.md)。

### 新增

- **IP 地区检测**：工具 → 网络 新增检测卡片，显示当前出口 IP 与所属国家/地区；开启代理后显示节点的出口地区，只保留到国家层级，结果简洁。
- **内置 3 个免费 API**：ipwho.is（默认）、ipapi.co、myip.com，均无需 Key、支持 HTTPS。
- **自定义 API**：设置 → 杂项可切换检测服务；选择「自定义」后可填写自己的 HTTPS JSON 接口，兼容 `ip` / `query` 与 `country` / `country_name` 等常见字段，缺少 `https://` 时自动补全。
- **电视端界面缩放**：设置 → 外观与主题 新增 85% / 100% / 115% / 130% / 150% 五档，按电视观看距离放大整套界面并记住选择。

### 改进

- 设置页改为分组 Material 列表：可折叠分类、行内选项、首尾行圆角，减少一次页面跳转。
- 电视端 D-pad 焦点框与列表行圆角对齐；IP 检测结果不再抢占遥控器焦点。
- IP 检测请求复用系统网络并走 VPN，停止服务后恢复直接查询本地出口。

### 移除

- 移除液态玻璃外观、开关、主题覆盖与相关依赖，界面统一为普通 Material 表面；设置页滚动更轻，也不再限制 ABI。

### 下载

- `TsukimiBox-2.0-arm64-v8a.apk`
- `TsukimiBox-2.0-armeabi-v7a.apk`
- `TsukimiBox-2.0-source-sanitized.zip`
- `SHA256SUMS.txt`