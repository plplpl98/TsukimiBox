## TsukimiBox 1.0.5

本版是 1.0.4 之后的维护更新，没有破坏性变更：**沿用 1.0.4 的签名证书，可以直接覆盖安装**。

### 体验改进

- 扫描二维码页的闪光灯按钮补上无障碍描述，读屏与 TalkBack 能正确朗读。
- 「分享链接」菜单里的 "SN Link" 改为可翻译的字符串条目，跟随系统语言显示。
- 创建配置出错、路由规则引用了不存在的出站、前台服务启动失败这三类提示改为正式的中文文案，不再弹出英文原文或裸异常信息。
- 插件下载链接指向仍在维护的插件发布页，不再跳转到已归档的旧站点。

### 修复与清理

- 删除两个未被引用的布局文件，安装包体积略有减小。
- 日志中的调试输出改用统一的日志接口，release 版不再向标准输出打印。
- 清理未被引用的更新提示字符串。
- 修正一处内核构建脚本在非 Linux 主机上的工具链路径推断，macOS 与 Windows 上也能找到 NDK 里的 clang。
- CI 的 CodeQL 流水线补上 Android SDK/NDK 准备步骤与执行权限，之前它在构建 `java-kotlin` 分析目标时会失败。

### 文档与仓库

- 新增 `docs/DEVELOPMENT.md`（开发与构建指南）、`docs/SIGNING.md`（签名密钥与轮换说明），并重写 `docs/CORE_UPDATE.md` 中过时的密钥名称。
- 仓库根目录的 `LICENSE`、`libcore/LICENSE`、应用内「关于」页展示的许可证统一为 GPL-3.0 全文。
- 移除三个已失效的旧流水线（`release.yml`、`preview.yml`、`release-signed-apk.yml`），只保留发版所需的 `build-signed-apk.yml` 与安全扫描的 `codeql.yml`。
- 删除误提交的 AI 助手草稿目录，并把 `/.aistudio/` 加入忽略列表。

请下载与设备架构对应的 APK：`TsukimiBox-1.0.5-arm64-v8a.apk` 或 `TsukimiBox-1.0.5-armeabi-v7a.apk`。
