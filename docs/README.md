# 文档索引

面向用户的项目说明与下载见 [README](../README.md)。本目录只放维护、构建、签名与设计相关文档。

| 文档 | 内容 | 维护时机 |
|---|---|---|
| [CHANGELOG.md](CHANGELOG.md) | 历史版本更新日志，最新在前 | 每次发版时把旧版本归档到这里 |
| [DEVELOPMENT.md](DEVELOPMENT.md) | 本地 / 云端构建、版本与发布流程、CI、分支与仓库规则 | 构建或发布流程变化时 |
| [CORE_UPDATE.md](CORE_UPDATE.md) | 上游 sing-box 内核升级全流程与版本基线 | 每次升级内核时 |
| [SIGNING.md](SIGNING.md) | 签名密钥、指纹、备份、轮换与 Play App Signing | 密钥或签名流程变化时 |
| [MD3_AUDIT.md](MD3_AUDIT.md) | Material 3 合规性自检基线（2026-12-04） | 大范围改 UI 时重新评分 |
| [v1.0.4-device-check.md](v1.0.4-device-check.md) | v1.0.4 实机验收清单（历史记录） | 不再更新 |

## 发布文档约定

- `RELEASE_NOTES.md`（仓库根目录）只写**当前版本**，CI 直接把它作为 GitHub Release 正文。
- 历史版本统一归档到 [CHANGELOG.md](CHANGELOG.md)，标题格式为 `## <版本号>`，不要重复下载说明与签名说明。
- README 只放用户向内容；维护细节、命令与排障放进本目录。
- 版本号唯一来源是根目录 [`nb4a.properties`](../nb4a.properties)；Release tag 为 `v<版本号>`。