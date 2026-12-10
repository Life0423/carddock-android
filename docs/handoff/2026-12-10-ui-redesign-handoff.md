# CardDock `maindev` 队友交接文档（2026-12-10 · 八轮 UI/UX 重构版）

> **面向读者**：接手或协同开发 CardDock Android 客户端与 UI/UX 迭代的队友。
> **交付分支**：`maindev`（已快进合并 `codex/carddock-v2-reviewed` 全部十屏 V2 基线与本轮八轮 UI/UX 重构提交）。
> **实机验收环境**：vivo V2359A · Android 16 · 三键导航 · 包名 `com.life0423.carddock.next20261209` · 版本 `0.1.3-prototype-routes`（versionCode 4）。

---

## 1. 本次交付概览

本轮在完整保留既有核心业务能力（网页卡、任务卡、个人路线试查与独立复验、组合流程、多卡对比组、规则文件导入导出、云空间、模板广场、Mika 手机助手）以及零破坏现有状态机/数据协议的前提下，按移动端前端工程规范（遵循仓库 `AGENTS.md`）完成了 **8 轮（第 0 轮～第 7 轮）全界面 UI/UX 统一与缺陷修复**，并在 vivo 真机上完成编译、安装与 23 屏全界面真机实拍验收。

### 关键亮点与已修复缺陷
1. **根治模板广场状态栏重叠 Bug**：`SquareScreens.kt` 接入标准二级顶栏并补齐 `statusBarsPadding()`，统一 Tab 选中色与指示条。
2. **建立统一全局设计规范与组件**：
   - 新增标准二级子页顶栏 `DockSubPageTopBar` 与统一空状态卡片 `DockEmptyCard`（`ui/theme/DockMotion.kt`）。
   - 补齐 `DockColors.ErrorSoft` 及 Material 3 `surfaceContainer*` 映射（`ui/theme/CardDockTheme.kt`），消除弹窗默认的淡紫底色。
   - 扩展 14 个风格统一的 24dp 线性语义图标（`ui/DockIcons.kt`：`Globe`、`Route`、`SplitScreen`、`AppWindow`、`Widgets`、`AccessibilityEye`、`Smartphone`、`CloudSync`、`FileCode`、`Storefront`、`Bookmark`、`Download`、`SwapVert`、`Workflow`），彻底解决此前“三层叠”图标被近 10 个不同入口混用的问题。
3. **消除手机助手双顶栏割裂**：移除 `MikaPhoneSettings.kt` 外层冗余标题栏，由 `PhoneSetupScreen` 呈现干净的单层顶栏。
4. **高频体验短板重构**：
   - **应用操作卡列表与详情**（`PageCards.kt`）：异步加载真实已安装应用的系统图标替代占位图。
   - **规划路线表单**（`DirectionsCard.kt`）：升级为高德/Google 分段切换 + 步行/驾车分段切换 + 起终点一键互换按钮 + 实体确认主按钮（完全兼容原有 `directionsUrl` 校验协议）。
   - **对比结果矩阵**（`CardPreviews.kt` & `ComparisonValue.kt`）：移除易误导用户的 24dp 粗右箭头 `→`，改为独立浅灰对照单元格 + 弱化缺值“未取得”+ 轻巧 `16dp` 详情指示。
   - **中文短标题兜底**：分类、对比选卡、个人路线选择器、卡片会话目录优先展示 `reviewedPhoneTitle`（如“系统时钟标签”），不再到处截断英文长句。

---

## 2. 改动文件索引（共 22 个 Kotlin 源码文件）

| 模块 | 修改文件 | 核心改动 |
| --- | --- | --- |
| **主题与全局组件** | `ui/theme/CardDockTheme.kt`<br>`ui/theme/DockMotion.kt`<br>`ui/DockIcons.kt`<br>`ui/UiComponents.kt` | 新增 `ErrorSoft` 与防淡紫 `surfaceContainer*`；封装 `DockSubPageTopBar` / `DockEmptyCard`；固定 `DockEditorialSubNav` 高度；新增 14 个语义化图标；`SettingsField` 密码框增加显示/隐藏切换 |
| **空间首页与建卡** | `ui/SpaceScreen.kt`<br>`ui/PageCards.kt`<br>`ui/CreatorSheet.kt`<br>`ui/DirectionsCard.kt` | 搜索框平滑展开动效与清空按钮；网页卡底部渐变托底与地球标识；「新建卡片」「保存页面」全语义图标；应用操作卡真实 App 图标；创建任务卡「选择模板」淡蓝胶囊；规划路线分段切换与起终点互换 |
| **详情、流程与对比** | `ui/FunctionCard.kt`<br>`ui/CardPreviews.kt`<br>`ui/ComparisonValue.kt`<br>`ui/TaskSpace.kt` | 失败态圆角提示 Banner；执行规则 `AnimatedVisibility` 展开；对比结果独立浅灰单元格（去误导箭头）；流程/对比统一空态卡片、紧凑序号节点与单步状态徽章 |
| **模板、广场与云空间** | `ui/TemplatesScreen.kt`<br>`ui/SquareScreens.kt`<br>`ui/CloudSpaceScreen.kt` | 模板页顶栏入口稳定不抖动；演示封面顶部渐变遮罩防徽章压字；规则文件标准顶栏与代码文档图标；**修复模板广场状态栏重叠与 Tab 配色**；云空间未登录换用 `CloudSync` 空态卡 |
| **个人路线与手机助手** | `phone/.../ui/ReviewedRouteScreens.kt`<br>`phone/.../ui/PhoneTools.kt`<br>`phone/.../ui/RouteScreen.kt`<br>`phone/.../phone/MikaPhoneSettings.kt` | 统一圆形返回顶栏 + 带绿点呼吸灯 `Mika` 胶囊；新建试查可点击示例胶囊；路线选择器中文短名与图标；所有 `AlertDialog` 纯白底色；「编辑需求草稿」升级为次级按钮；**消除手机助手双顶栏** |
| **助手与我的** | `ui/CardAssistant.kt`<br>`ui/ConversationDirectory.kt`<br>`ui/ProfileScreen.kt` | 助手首页双快捷胶囊风格对称；卡片会话列表优先中文短名；「我的」页应用页面读取/手机助手换用专属图标并补齐版本号 `v0.1.3` |

---

## 3. 真机验收截图证据（共 23 张）

全部原尺寸截图已随本交接文档存入 `docs/handoff/evidence/2026-12-10-ui-redesign/`：

- **空间与首页**：[01 空间首页](evidence/2026-12-10-ui-redesign/01_space_home.png) · [02 搜索展开](evidence/2026-12-10-ui-redesign/02_space_search.png) · [03 新建分类](evidence/2026-12-10-ui-redesign/03_space_category.png) · [12 时钟卡详情](evidence/2026-12-10-ui-redesign/12_card_detail.png)
- **建卡与路线**：[04 新建卡片](evidence/2026-12-10-ui-redesign/04_create_menu.png) · [05 保存页面](evidence/2026-12-10-ui-redesign/05_save_page.png) · [06 应用操作卡真实图标](evidence/2026-12-10-ui-redesign/06_app_control_list.png) · [07 规划路线](evidence/2026-12-10-ui-redesign/07_directions.png) · [08 创建任务卡](evidence/2026-12-10-ui-redesign/08_create_task.png)
- **流程、对比与云空间**：[09 流程](evidence/2026-12-10-ui-redesign/09_workflow.png) · [10 对比](evidence/2026-12-10-ui-redesign/10_compare.png) · [10a 对比选卡](evidence/2026-12-10-ui-redesign/10a_compare_picker.png) · [11 云空间](evidence/2026-12-10-ui-redesign/11_cloud_space.png)
- **模板与个人路线**：[15 模板总览](evidence/2026-12-10-ui-redesign/15_templates_home.png) · [16 个人路线](evidence/2026-12-10-ui-redesign/16_personal_routes.png) · [17 规则文件](evidence/2026-12-10-ui-redesign/17_rule_files.png) · [18 模板广场（状态栏已修）](evidence/2026-12-10-ui-redesign/18_square_market.png) · [19 共用账号](evidence/2026-12-10-ui-redesign/19_square_account.png) · [20 新建试查](evidence/2026-12-10-ui-redesign/20_new_trial.png)
- **助手与我的**：[13 助手首页](evidence/2026-12-10-ui-redesign/13_assistant_home.png) · [14 卡片会话](evidence/2026-12-10-ui-redesign/14_assistant_directory.png) · [21 我的](evidence/2026-12-10-ui-redesign/21_profile.png) · [22 手机助手单顶栏](evidence/2026-12-10-ui-redesign/22_phone_helper.png)

---

## 4. 本地构建与真机复现命令

**前置环境**：JDK 17（项目 Gradle 8.9 要求 Java 17 工具链）、Android SDK（含 API 35/36）。

### 构建 Phone 版真机 APK（Windows PowerShell 注意属性需加双引号）
```powershell
.\gradlew.bat :app:assemblePhone "-PcarddockPhone=true" "-PcarddockPhoneSuffix=.next20261209"
```

### 安装到已连接的真机（覆盖安装保留数据）
```powershell
adb install -r app\build\outputs\apk\phone\app-phone.apk
```

### 运行基础单测与 Lint
```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:lintDebug
```

---

## 5. 队友后续接手建议（待跟进项）

1. **真实云账号与协作链路验收**：仍需两组真实测试账号验证云空间多端同步、邀请、只读/编辑/撤权以及模板广场真实发布/下载。
2. **高德网页路线图层**：`DirectionsCard` 表单交互已重构完成，但 WebView 内高德步行/驾车路线图层渲染与连续导航仍需后续专项适配。
3. **是否内置固定字体**：当前 App 跟随手机系统字体（在开启艺术字/手写体的设备上会同步显示手写体）；若产品侧希望统一商务/极简质感，可在 `CardDockTheme.kt` 的 `DockTypography` 中统一指定内置字体家族。
4. **第三方业务实测样本**：美团真实订单、菜鸟有待取包裹样本、系统微件绑定后的真机展示以及分屏操控双向响应，可在有对应业务样本时继续补齐验证。
