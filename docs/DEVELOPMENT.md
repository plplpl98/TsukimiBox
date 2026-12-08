# 开发指南

面向维护本仓库的人。用户向说明见 [README](../README.md)，签名密钥见 [SIGNING.md](SIGNING.md)，内核升级见 [CORE_UPDATE.md](CORE_UPDATE.md)。

## 1. 仓库结构

```
app/                     Android UI、配置生成（ConfigBuilder）、路由与流量统计
libcore/                 Go 内核桥接层（gomobile bind 出 libcore.aar）
buildScript/
  ├─ lib/core/           拉取并编译 sing-box 内核的脚本
  │   ├─ get_source.sh   按 pin 拉源码 + 打补丁
  │   ├─ get_source_env.sh  内核 commit pin（改版本只改这里）
  │   ├─ build.sh        调用 libcore/build.sh
  │   └─ patches/        上游补丁（必须落成 patch，否则 CI 丢失）
  ├─ verify-apk-libraries.py   校验 APK 内 libgojni.so / libsingbox.so
  ├─ verify-apk-signatures.py  校验签名证书摘要
  └─ verify-native-libs.py     构建期校验原生库产物
buildSrc/                Gradle 约定插件（ABI、版本号、签名配置）
docs/                    构建、内核、签名、设计审计与更新日志
RELEASE_NOTES.md         当前版本的发布说明（CI 直接作为 Release 正文）
.gitignore               已忽略 /dist/ /sing-box/ /libneko/ /.tools/ /app/libs/ /.aistudio/
```

`sing-box/`、`libneko/`、`dist/`、`.tools/` 都是**本地工作产物**，不入库；`sing-box/` 由 `bash ./run lib core` 自动 clone。

## 2. 本地构建

前置：JDK 17、Android SDK（platform 35、build-tools 35.0.1）、Go 1.25.x、Android NDK 27.x。

```bash
# 1) SDK 路径（local.properties 已被 gitignore）
cat > local.properties <<'EOF'
sdk.dir=/path/to/Android/Sdk
ndk.dir=/path/to/Android/Sdk/ndk/27.2.12479018
EOF

# 2) 内核（首次约 5-10 分钟，产物 app/libs/libcore.aar + app/executableSo/<abi>/libsingbox.so）
bash ./run lib core

# 3) 签名口令（不写这三个变量会产出未签名包）
cat >> local.properties <<'EOF'
KEYSTORE_PASS=<口令>
ALIAS_NAME=tsukimibox
ALIAS_PASS=<口令>
EOF

# 4) 构建
./gradlew :app:assembleOssRelease     # 正式包 -> app/build/outputs/apk/oss/release/
./gradlew :app:assembleOssDebug       # 调试包（applicationId 带 .debug，可与正式包共存）
```

只编部分架构能省一半时间（CI 只出 ARM）：

```bash
TSUKIMIBOX_ARM_ONLY=1 ./gradlew :app:assembleOssRelease        # arm64-v8a + armeabi-v7a
TSUKIMIBOX_ABIS=arm64-v8a ./gradlew :app:assembleOssRelease    # 只出 arm64
TSUKIMIBOX_SKIP_NATIVE_CHECK=1 ./gradlew ...                   # 跳过原生库完整性校验（仅调试用）
```

> 本机若只编了 arm64 原生库，却让 `TSUKIMIBOX_ABIS` 包含 armeabi-v7a，会得到**没有 .so 的空壳 APK**。构建前的 `verifyNativeLibraries()` 会直接报错拦住这种情况，不要用 `SKIP` 绕过。

输出前自检（CI 用同一套脚本）：

```bash
python3 buildScript/verify-native-libs.py
python3 buildScript/verify-apk-libraries.py app/build/outputs/apk/oss/release/*.apk
python3 buildScript/verify-apk-signatures.py "$ANDROID_HOME/build-tools/35.0.1/apksigner" \
  "<APK_SIGNING_CERT_SHA256>" app/build/outputs/apk/oss/release/*.apk
```

## 3. 版本号与发布

版本号**只有一处**来源：[`nb4a.properties`](../nb4a.properties)。

```properties
VERSION_NAME=1.8        # 展示版本，同时是 Release tag（v1.8）与 APK 文件名
PRE_VERSION_NAME=pre-1.8
VERSION_CODE=14         # 内部版本，实际 versionCode = VERSION_CODE * 5
```

发版流程：

1. 改 `nb4a.properties` 的 `VERSION_NAME` / `PRE_VERSION_NAME` / `VERSION_CODE`
2. 把旧版本的 `RELEASE_NOTES.md` 内容归档到 `docs/CHANGELOG.md`，再把当前版本的说明写进 `RELEASE_NOTES.md`（只保留当前版本；CI 用它作 GitHub Release 正文）
3. 需要实机验收时，按需新增 `docs/v1.0.x-device-check.md` 这类清单（例如 v1.0.4 的验收清单可作模板）
4. 提交并推送，Actions → **Build Signed APK** → Run workflow（`flavor=oss`，`publish_release=true`）
5. 流水线会自动：编译 → 校验原生库 → 校验签名 → 归档 → 创建/更新 Release → 上传 APK、`SHA256SUMS.txt`、源码包

推送 `main` 也会自动触发构建与发布（`paths-ignore` 跳过 md/docs 改动）。

## 4. CI 工作流

| 文件 | 运行环境 | 用途 |
|---|---|---|
| `build-signed-apk.yml` | `ubuntu-latest` | 构建 ARM 双架构签名包、CodeQL 扫描并发布 Release（单 workflow） |

`codeql.yml` 已于 2026-12 并入 `build-signed-apk.yml`：原独立扫描每次 push 都要重新编译内核，与构建流水线重复。现在 CodeQL（`go`、`java-kotlin`，`build-mode: manual`）作为构建 job 内的步骤，复用同一次内核与 Gradle 构建；扫描失败不阻断发布（`continue-on-error`）。
`release.yml`、`release-signed-apk.yml`、`preview.yml` 已于 2026-12 删除：它们依赖已不存在的 self-hosted runner，且不校验签名与原生库（`release.yml` 还写死 NDK 25）。需要 self-hosted 构建时用 `git log --diff-filter=D` 找回再改。

主力流水线的关键点：

- `TSUKIMIBOX_ARM_ONLY=1`：只编 `arm64-v8a` 与 `armeabi-v7a`
- libcore 有缓存，key = `libcore-v3-<workflow+libcore 源码哈希>`；**改动 `buildScript/` 或 `libcore/` 后缓存会自动失效**，无需手动清
- 签名密钥从 `secrets.ARM_RELEASE_*` 解出临时 `release.keystore`，步骤结束与 `always()` 各删一次
- `vars.APK_SIGNING_CERT_SHA256` 是签名校验的基准值，缺了会让构建失败（这是有意的）
- libcore 构建失败的常见原因：上游 pin 的分支本身编不过 → 见 [CORE_UPDATE.md](CORE_UPDATE.md) 第 3 节

## 5. 内核升级

只有一条入口：改 [`buildScript/lib/core/get_source_env.sh`](../buildScript/lib/core/get_source_env.sh) 里的 `COMMIT_SING_BOX` / `COMMIT_LIBNEKO`。完整流程（选版本、打补丁、依赖对齐、API 适配、配置 schema 迁移、验证清单）见 **[CORE_UPDATE.md](CORE_UPDATE.md)**，照着做即可。

升级后必须同步的三处：

1. `libcore/go.mod`（依赖与 sing-box 对齐，注意 gvisor 伪版本陷阱）
2. `app/` 里的配置生成代码（DNS server 新格式、inbound 规则动作、WireGuard endpoint）
3. `README.md` 的「内核为 sing-box x.y」与 `CORE_UPDATE.md` 的版本基线表

## 6. 分支策略

- `main`：默认分支，永远是可发布状态；推送即触发构建
- 功能分支：`feat/*`，合入 `main` 后删除
- 发版分支：历史上用过 `tv-v1.0.3` 这类版本分支，**新流程不建版本分支**，直接用 tag 标记已发布提交

tag 与 Release 一一对应：`v1.8` ↔ `TsukimiBox 1.8`。发布完成后不要再移动 tag。

## 7. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| `Verify APK Signatures` 失败 | 密钥换了但 `APK_SIGNING_CERT_SHA256` 没更新，或反过来 | 见 [SIGNING.md](SIGNING.md) 第 4 节的引用清单 |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | 新包与已装包签名不同 | 卸载旧版再装；v1.0.4 换过密钥，属预期 |
| APK 能装但连不上、关于页看不到内核版本 | 缺 `libgojni.so` / `libsingbox.so` | 跑 `verify-native-libs.py`，重建 libcore |
| CI 编不过且报上游符号缺失 | pin 的分支不自洽 | 按 CORE_UPDATE 第 3 节补 patch |
| 本机构建缺 v7 原生库 | 只跑了 arm64 的内核构建 | `bash ./run lib core`（ARM_ONLY 时出双架构）或只用 `TSUKIMIBOX_ABIS=arm64-v8a` |

## 8. 提交约定

- 提交信息用英文祈使句，一条提交只做一件事（例：`Harden signing verification and fail fast on missing native libraries`）
- **不要提交**：`release.keystore`、`local.properties`、`dist/`、`.tools/`、`app/libs/`、`app/executableSo/`、`.aistudio/`、`sing-box/`、`libneko/`
- 改动 `buildScript/` 里的上游补丁时，patch 文件与 `go.mod` 要一起提交
- 改 UI 后同步 `docs/MD3_AUDIT.md` 的评分与说明；改发布流程后同步本文件

## 9. 仓库整理

2026-12 做过一轮清理，规则如下，后续维护照着来：

**只保留必需的 workflow。** 现在只有 `build-signed-apk.yml`（构建 + 发布 + CodeQL 扫描，单 workflow）。新增流水线前先问：主力流水线能不能加个 input 解决？能就不要新建文件。

**分支只留 `main`。** 功能分支 `feat/*` 合入后立即删除；不建版本分支，用 tag 标记发布点。命令：

```bash
git branch -r --merged origin/main | grep -v 'origin/main' | grep -v HEAD   # 找出已合并的远程分支
git push origin --delete <branch>
```

**不入库的东西**：`dist/`（发布产物）、`sing-box/`、`libneko/`（内核源码 clone）、`.tools/`（本地脚本与密钥备份）、`app/libs/`、`app/executableSo/`（构建产物）、`.aistudio/`（AI 助手草稿）、`.kotlin/`。发现被跟踪就 `git rm -r --cached <path>`。

**License 与致谢**：`LICENSE`、`libcore/LICENSE`、`app/src/main/assets/LICENSE` 三份必须**逐字节一致**，都是「项目版权头 + GPL-3.0 全文」（About 页直接读取 `assets/LICENSE` 显示）。改动时先改根目录 `LICENSE`，再复制到另外两处，GitHub 侧应识别为 GPL-3.0。`AUTHORS` 目前只列上游 SagerNet 作者，新增署名直接追加。

**Release 命名**：统一 `TsukimiBox <版本>`（正文来自 `RELEASE_NOTES.md`，资产名统一 `TsukimiBox-<版本>-<abi>.apk`）。历史遗留的 `v` 前缀只存在于 tag，不改历史 Release。`RELEASE_NOTES.md` 只保留当前版本；旧版本进 `docs/CHANGELOG.md`，避免 Release 正文越滚越长。

**子仓库里的凭据**：`sing-box/.git/config`、`libneko/.git/config` 曾被写入带 token 的 remote URL。clone 内核请走 `buildScript/lib/core/get_source.sh`，不要让私人 token 落到这些目录；一旦落过就要去 GitHub 吊销重发。
