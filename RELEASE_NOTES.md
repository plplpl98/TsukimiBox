## TsukimiBox 1.1

本版是 1.0.5 之后的维护更新，没有破坏性变更：**沿用 1.0.4 的签名证书，可以直接覆盖安装**。

### 体验改进

- 中文界面补齐：繁体（台湾/香港/澳门）、简体各变体缺失的 1.0.5 新增文案与「添加/移除」复数提示均已同步，中文用户不再看到英文混合界面。
- 清理了不再使用的简体中文（zh-rSC）资源目录，减少维护负担。

### 修复与清理

- 删除两个未被引用的布局文件，安装包体积略有减小。
- 日志中的调试输出改用统一的日志接口，release 版不再向标准输出打印。

### 工程与 CI

- 构建与发布合并为单条流水线：一次推送完成内核编译、CodeQL 扫描（复用同一次构建）与 Release 发布，发布失败不再与构建分离。
- 移除独立的 CodeQL 流水线，扫描作为构建流程内步骤运行。

### 文档与仓库

- 新增 `docs/DEVELOPMENT.md`（开发与构建指南）、`docs/SIGNING.md`（签名密钥与轮换说明），并重写 `docs/CORE_UPDATE.md` 中过时的密钥名称。
- 仓库根目录的 `LICENSE`、`libcore/LICENSE`、应用内「关于」页展示的许可证统一为 GPL-3.0 全文。
- 移除三个已失效的旧流水线（`release.yml`、`preview.yml`、`release-signed-apk.yml`），只保留发版所需的 `build-signed-apk.yml`。
- 删除误提交的 AI 助手草稿目录，并把 `/.aistudio/` 加入忽略列表。

请下载与设备架构对应的 APK：`TsukimiBox-1.1-arm64-v8a.apk` 或 `TsukimiBox-1.1-armeabi-v7a.apk`。
