# 发布签名密钥

本仓库的正式 APK **只由这一把密钥签名**。密钥泄露、丢失或更换都会直接影响用户能否覆盖安装，改动前请先读完全文。

## 1. 当前密钥（生效中）

| 项 | 值 |
|---|---|
| 别名 alias | `tsukimibox` |
| 密钥库格式 | PKCS12（`release.keystore`，不入库） |
| 密钥算法 | RSA 4096 / SHA256withRSA |
| 证书主题 | `CN=TsukimiBox Release, OU=Android, O=TsukimiBox, L=Local, ST=Local, C=CN` |
| 序列号 | 39c644c6a09fb5be |
| 有效期 | 2026-12-05 → 2056-11-27（约 30 年，满足 Google Play 的 25 年要求） |
| **证书 SHA-256** | `FD:C4:D8:87:D1:C0:E6:A7:ED:6C:05:54:5B:88:A2:BD:34:09:E7:5C:A4:81:1D:A1:D1:DB:B9:FF:C7:66:D4:AF` |
| SHA-256（无冒号小写） | `fdc4d887d1c0e6a7ed6c05545b88a2bd3409e75ca4811da1d1dbb9ffc766d4af` |
| SHA-1 | `D1:5C:70:B8:9F:09:92:9D:AD:F8:30:36:10:B3:2A:4D:21:F3:91:F8` |
| 公开证书 | [`docs/signing/tsukimibox-release-cert.pem`](signing/tsukimibox-release-cert.pem) |

密钥库口令与别名口令**不入库**：本地写在未跟踪的 `local.properties`（`KEYSTORE_PASS` / `ALIAS_NAME` / `ALIAS_PASS`），CI 读 GitHub Secrets。

## 2. 历史密钥（已停用）

| 版本 | 证书 SHA-256 | 说明 |
|---|---|---|
| v1.0.0 – v1.0.3 | `E2:B0:76:86:…:5D:A3`（无冒号 `e2b0768664fab0…c9f85da3`） | 2026-10 用 `LocationSpoofer Local Build` 别名 `locationspoofer` 的临时密钥签的，DN 与项目无关，**已弃用**。公开证书见 [`docs/signing/retired-2026-10-cert.pem`](signing/retired-2026-10-cert.pem) |

> **v1.0.4 起改用新密钥，与 1.0.3 及更早版本签名不同，无法覆盖安装**（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`）。升级路径只有「卸载旧版 → 安装新版 → 从备份恢复配置」，Release 说明与 `docs/v1.0.4-device-check.md` 都已写明。这是最后一次需要卸载的版本。

## 3. 自检：某个 APK 是不是用当前密钥签的

```bash
# 打印签名证书摘要
apksigner verify --print-certs TsukimiBox-1.0.4-arm64-v8a.apk | grep 'SHA-256 digest'

# 一键校验（CI 与本地都用这个脚本）
python3 buildScript/verify-apk-signatures.py \
  "$ANDROID_HOME/build-tools/35.0.1/apksigner" \
  "$(curl -s -H "Authorization: Bearer $TOKEN" \
      https://api.github.com/repos/plplpl98/TsukimiBox/actions/variables/APK_SIGNING_CERT_SHA256 \
      | python3 -c 'import json,sys; print(json.load(sys.stdin)["value"])')" \
  app/build/outputs/apk/oss/release/*.apk
```

脚本按 `certificate SHA-256 digest:` 子串解析（兼容 build-tools 35/36 的 `Signer #N` 与 37+ 的 `V2 Signer:` 前缀），要求恰好一个签名者且摘要与期望值逐字符相等。

## 4. 密钥在哪些地方被引用

改动密钥时必须**同步**下面全部位置，漏一个就会在 CI 的「Verify APK Signatures」步骤失败：

| 位置 | 内容 |
|---|---|
| GitHub → Settings → Secrets → `ARM_RELEASE_KEYSTORE_BASE64` | `base64 -w0 release.keystore` |
| `ARM_RELEASE_KEYSTORE_PASS` / `ARM_RELEASE_ALIAS_NAME` / `ARM_RELEASE_ALIAS_PASS` | 口令、`tsukimibox`、口令 |
| GitHub → Settings → Variables → `APK_SIGNING_CERT_SHA256` | 上面那串无冒号小写 SHA-256（**校验基准**） |
| `.github/workflows/build-signed-apk.yml` | 用 `secrets.ARM_RELEASE_*` 解出临时 `release.keystore`，用完即 `rm` |
| `buildSrc/src/main/kotlin/Helpers.kt` | 从 `local.properties` / 环境变量读 `KEYSTORE_PASS`、`ALIAS_NAME`、`ALIAS_PASS`，`storeFile = rootProject.file("release.keystore")` |

> 历史上还有一组 `KEYSTORE_*`（无前缀）secrets，只被已删除的 self-hosted `release-signed-apk.yml` 使用。主力流水线不读它们，可以一并删掉，避免以后改密钥时改漏一半（整理规则见 [DEVELOPMENT.md](DEVELOPMENT.md) 第 9 节）。

## 5. 备份

密钥库只有一份，**丢了就永远无法再发可覆盖安装的更新**。至少保存两份异地副本：

- 本机：`.tools/keystore_backup/`（未跟踪）
- 密码管理器或加密压缩包（含 `release.keystore` 与 `local.properties` 里的三个口令）

验证备份可用：

```bash
keytool -list -keystore backup.keystore -storepass '<口令>' -alias tsukimibox
```

## 6. 轮换密钥（会造成一次强制重装）

只有在密钥泄露、丢失或计划改用 Play App Signing 时才轮换。步骤：

```bash
# 1. 生成新密钥（30 年有效期，RSA 4096）
keytool -genkeypair -keystore release.keystore -alias tsukimibox \
  -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=TsukimiBox Release, OU=Android, O=TsukimiBox, L=Local, ST=Local, C=CN" \
  -storetype PKCS12 -storepass '<新口令>' -keypass '<新口令>'

# 2. 更新本地 local.properties 的三个值

# 3. 导出公开证书并提交
keytool -exportcert -rfc -keystore release.keystore -alias tsukimibox \
  -storepass '<新口令>' -file docs/signing/tsukimibox-release-cert.pem

# 4. 计算新指纹
keytool -printcert -file docs/signing/tsukimibox-release-cert.pem | grep SHA256

# 5. 更新 GitHub secrets 与 variable（示例脚本见 .tools/，未跟踪）
base64 -w0 release.keystore   # → ARM_RELEASE_KEYSTORE_BASE64

# 6. 重新构建，用第 3 节的自检命令确认通过
```

轮换后必须：把旧证书移到「历史密钥」表格并保留 `.pem`、在 `RELEASE_NOTES.md` 顶部警告需卸载重装、更新 `nb4a.properties` 的 `VERSION_NAME`。

## 7. Play App Signing（如果将来上架）

上架后签名密钥由 Google 托管，本仓库的 `release.keystore` 变成 **upload key**。届时：

- 上传密钥仍用本文流程，但 `APK_SIGNING_CERT_SHA256` 校验的会是 Google 重新签名后的证书，需要改为校验 upload key 或改用 Play 的 `apksigner` 输出；
- 用户从本仓库 APK 迁移到 Play 版本**仍会签名不匹配**，必须走 Google 的密钥迁移流程或要求用户重装。
