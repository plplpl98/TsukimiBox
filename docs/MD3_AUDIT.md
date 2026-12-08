# Material 3 合规性自检报告

> **记录状态**：本报告是 2026-12-04 的基线评分。1.8 新增了可折叠设置分类与可选的「液态玻璃」主题覆盖层，未重新评分；下次大范围改 UI 时按本文方式重新审计并更新日期与分数。

目标：TsukimiBox Android 客户端（View/XML 体系，`app/`）
日期：2026-12-04
总分：**86/100**

> 本项目的 UI 是 Android View 体系，不是 Web，因此按 [Material 3 规范](https://m3.material.io/) 落地为
> **Material Components 1.12 + 设计令牌资源**，等价使用技能中的色彩/字体/形状/层阶/动效规则；
> `@m3e/react` 那一层的 React 组件不适用。色彩值由官方 `@material/material-color-utilities`
> 以 HCT 色调（TonalSpot）生成，而不是手写的品牌色。

## 按类别评分

| 类别 | 分数 | 状态 |
|------|------|------|
| 色彩令牌 | 9/10 | 通过 |
| 字体排版 | 9/10 | 通过 |
| 形状 | 9/10 | 通过 |
| 层阶 | 9/10 | 通过 |
| 组件 | 8/10 | 通过 |
| 布局 | 8/10 | 通过 |
| 导航 | 8/10 | 通过 |
| 动效 | 8/10 | 通过 |
| 无障碍 | 8/10 | 通过 |
| 主题 | 10/10 | 通过 |

## 本次改动概览

- **色彩令牌**：`values/colors_m3.xml` 与 `values-night/colors_m3.xml` 由
  `.tools/m3gen/gen.mjs`（本地开发工具，不随仓库发布） 生成，覆盖 `primary` / `secondary` / `tertiary`
  / `error` / `surface`（含 5 级容器）/ `outline` / `inverse-*` 共 30+ 角色；每套主题保留自己的
  14 个彩色角色，中性面与错误色全局共享。
- **主题**：[`themes.xml`](../app/src/main/res/values/themes.xml) 重写为 M3 主题族：基类
  `Theme.SagerNet`、21 套配色、对应 21 套对话框主题、`Theme.Start` 启动主题；旧属性
  （`colorMaterial100/300`、`whiteOrTextPrimary` 等）作为令牌别名保留，避免牵动全部页面。
- **字体**：列表标题/正文/辅助文字全部改为 `?attr/textAppearanceTitleMedium` /
  `BodySmall` / `LabelSmall` 等 M3 字阶，移除硬编码 `textSize` 与 `textStyle="bold"`。
- **形状**：卡片统一 `ShapeAppearance.Material3.Corner.Medium`（12dp，Filled 卡片、0 阴影），
  按钮/标签为 full 圆角，对话框沿用 M3 extra-large 圆角。
- **层阶**：应用栏与列表卡片不再使用 `colorPrimary` 大色块 + 4dp 阴影，改为
  `surface` / `surfaceContainerHighest` 色调面；抽屉使用 M3 `NavigationView` 的圆角容器与
  `secondaryContainer` 选中态；FAB 使用 `primaryContainer` + `onPrimaryContainer` 图标。
- **组件**：`MaterialToolbar`（OnSurface）、`MaterialCardView`、`MaterialButton`、
  `MaterialSwitch`、`MaterialCheckBox`、`Material3.Chip.Filter`、`TextInputLayout.OutlinedBox.Dense`、
  `MaterialAlertDialog`、`NavigationView`、`TabLayout` 均为 M3 组件。
- **动效**：新增 M3 曲线插值器（emphasized decelerate/accelerate）与对话框、Fragment
  淡入/位移过渡（[`anim/`](../app/src/main/res/anim)、[`interpolator/`](../app/src/main/res/interpolator)）。
- **动态取色**：设置页新增「动态取色（Material You）」开关，Android 12+ 通过
  `DynamicColors.applyToActivityIfAvailable()` 叠加壁纸配色（[`ThemedActivity.kt`](../app/src/main/java/io/nekohasekai/sagernet/ui/ThemedActivity.kt)）。

## 关键问题

无 0–3 分项。上一轮遗留的两处硬编码问题已修复：

- `layout_import.xml` 的红色提示文字此前写死 `@color/material_red_accent_200`，现为 `?attr/colorError`。
- `layout_edit_config.xml` 的键盘条把 `?primaryOrTextPrimary` 当背景色使用（映射后会与图标同色），
  现改为 `?attr/colorSurfaceContainerHigh`。

## 警告（4–6 分项与已知局限）

| 项目 | 说明 |
|------|------|
| 进度条 | 流量监控的细进度条仍用 `AppCompat.ProgressBar.Horizontal`，但已换成 M3 令牌着色的圆角 `progressDrawable`（[`progress_bar_m3.xml`](../app/src/main/res/drawable/progress_bar_m3.xml)），未改控件类以免影响现有 binding。 |
| 设置页 | AndroidX Preference 没有官方 M3 控件，设置页依赖主题令牌继承 M3 配色，控件形态仍是 AppCompat 偏好项。 |
| 大屏 | 未加入 840dp+ 的最大内容宽度 / 导航栏（NavRail）；当前按手机与 TV 两种形态设计。 |
| 动效 | View 体系没有弹簧物理（Expressive spring），使用 M3 缓动曲线 + 时长令牌替代。 |
| 主题切换 | 「Black」主题只在深色模式下启用纯黑 AMOLED 面（浅色模式保持中性灰），避免系统状态栏图标对比度失效。 |

## 通过项

- 色彩角色配对正确（`on-*` 只与对应容器配对），日间/夜间两套完整。
- 对比度实测（`.tools/m3gen/contrast.py`，本地开发工具）：
  正文/背景 16.38:1（浅）/14.36:1（深）；辅助文字/背景 8.91:1 / 10.94:1；
  卡片正文 13.28:1 / 9.57:1；主色文字/卡片 5.01:1 / 7.29:1；FAB 图标 7.22:1；
  选中抽屉项 7.22:1 —— 均达到 WCAG 2.x 的 4.5:1（普通文本）。
- 触摸目标：返回按钮由 36dp 调整为 48dp；列表项、FAB、按钮、开关均 ≥ 48dp。
- TV 焦点：保留 `tv_focus_fill` / `tv_focus_stroke` 状态，描边色改为 `?attr/colorPrimary`。
- 抽屉、应用栏、统计条、应用列表、配置列表、分组、路由、流量监控、备份/导入、编辑器等页面全部 token 化。
- 无 MD2 与 M3 组件混用（`Widget.AppCompat.Button.Colored`、`@android:style/...` 彩色按钮已移除）。

## 推荐后续（按优先级）

1. 为平板/折叠屏加 `NavigationRailView` 与内容最大宽度（840–1040dp）。
2. 将流量进度条迁移到 `LinearProgressIndicator`（需同步改 binding 与 `setProgressCompat`）。
3. 给设置页增加一层 `PreferenceThemeOverlay` 定制（分类标题/图标色/圆角）。
4. 如后续升级到 Material 1.14+，可用 `MaterialShapes` 引入 Expressive 形状与弹簧动效。

## 复现方式

```bash
# 重新生成色彩令牌与主题（改动主题种子后执行）
node .tools/m3gen/gen.mjs .   # 本地工具，未入库

# 对比度自检
python .tools/m3gen/contrast.py .   # 本地工具，未入库

# 本地构建（内核产物已在 app/libs）
./gradlew :app:assembleOssDebug :app:assembleOssRelease
```