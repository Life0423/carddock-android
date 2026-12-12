# 卡坞（CardDock）`maindev` 分支 UI/UX 重构交接文档（2026-12-12）

## 1. 版本与分支概览

- **交付日期**：2026-12-12
- **目标分支**：`maindev`（远端 `origin/maindev`，`https://github.com/Life0423/carddock-android.git`）
- **基线版本**：基于 `0.1.5-prototype`（`3b50be4`）演进，完整保留 `origin/maindev` 历史提交，本次通过保留历史方式合入并发布至 `maindev`。
- **真机验收包**：`app/build/outputs/apk/phone/app-phone.apk`（变体 `phone`，`-PcarddockPhone=true -PcarddockPhoneSuffix=.ui20261211`，包名 `com.life0423.carddock.ui20261211`）
- **验收真机**：vivo `V2359A`（Android 16），覆盖安装保留全部既有卡片、个人路线、模板与会话数据，Logcat 零崩溃（`CrashCount = 0`）。

---

## 2. 本轮完成的全部工作说明

本轮以「极简自解释、去冗余文案、去内部技术标识、收口重复入口、保护全部真实业务能力」为原则，完成了卡坞四大一级 Tab（**空间 / 助手 / 模板 / 我的**）及 **个人路线详情与运行页** 的全量原生 Jetpack Compose 界面升级：

### 2.1 「模板」与「我的」模块精简与重构
- 剥离模板建卡面板（`CreatorSheet.kt`）、规则核对弹窗、试查结果页（`ReviewedResult.kt`）、个人路线列表以及「我的 / 手机操作 / 广场空态 / 关于」中的内部技术标识（如包名、`sourceId`、内部版本号）与教学式冗余文案。
- 重整试查结果与读取内容卡片层级，统一圆角字段标签流与操作权重。
- 优化「我的」与「手机操作」（`ProfileScreen.kt`、`PhoneSetupScreen.kt`、`MikaPhoneSettings.kt`），将模型配置唯一收口至 **`我的 → 进阶设置 → 模型配置`**。

### 2.2 「空间」模块全量优化（A01–A17）
- **画廊与搜索（`SpaceScreen.kt`）**：保留双列卡片画廊、封面与数据层级；搜索、分类管理与新建仅在「卡片」子页出现。
- **新建菜单（`SpaceScreen.kt`）**：升级为带图标分组菜单（第一组：添加网页 / 添加应用 / 添加小组件；分隔线后第二组：新建任务卡），移出重复的「创建对比组」。
- **管理分类（`SpaceCategories.kt`）**：卡片列表行新增缩略图与 `真实来源 · 最近核验时间` 副标题（`CardRecord.cardMetaSubtitle()`），彻底解决同名卡片无法区分的问题。
- **流程子页（`TaskSpace.kt`）**：移除无关的「管理分类」菜单与书面教学段，空态直出「选择第一步」；新建流程页顶部显示「执行顺序 / 已选 N 张」，已选步骤置顶并以深色实心序号（`1, 2…`）高亮，底部置全宽「保存流程」主按钮。
- **对比子页与选卡流（`TaskSpace.kt`、`SpaceScreen.kt`、`CompareWithAssistant.kt`、`CompareCreationChat.kt`）**：
  - 对比空态收敛为单张居中「卡片对比」白卡（主按钮「选择已有卡片」+ 次要文字链接「+ 从零建卡对比」）。
  - 选卡工作表不再提前要求命名，重构为三步流：**选卡 → 对比 N 张卡片（横向并排结果 + 折叠「助手对比」）→ 主动点击「保存为对比组」→ 命名保存**。
  - 「从零建卡对比」统一圆形返回顶栏、居中示例白卡与悬浮圆角输入栏，移除常驻「模型设置」按钮。
- **云空间（`CloudSpaceScreen.kt`）**：未登录态改为居中白卡，「前往账号设置」精简为「登录卡坞」，自然续接服务器配置与账号登录流程。
- **卡片详情（`CardPreviews.kt`、`FunctionCard.kt`、`TaskRefreshSettings.kt`）**：
  - 合并顶栏齿轮与卡内重复「…」为顶栏唯一「…」菜单（带图标承载自动刷新、建卡记录、移除卡片）。
  - 移除卡片确认弹窗清晰展示卡片名称、来源与核验时间区分信息、移除后果与恢复提示。
  - 「查看执行规则」精简为「执行规则」，展开后展示浅蓝圆角字段标签流 + 蓝色「编辑规则」，隐藏版本号、包名、`sourceId` 与原始步骤。

### 2.3 「助手」模块全量优化（B01–B12）
- **主对话与菜单（`CardAssistant.kt`、`CardDockApp.kt`）**：输入栏「+」图标化分组承载 **新建任务卡 / 跨卡整理 / 空间概览 / 列出卡片**；顶栏「…」仅保留 **会话资料 / 查找聊天记录**，清理重复的建卡会话与模型设置入口。
- **会话目录（`ConversationDirectory.kt`）**：顶栏「…」收敛为 **建卡记录 / 已隐藏的会话**；每行统一展示 `来源 · 核心结果` 副标题、右侧**真实核验时间**（无核验态显示「未核验」，不拿聊天时间冒充）与独立「…」管理按钮。
- **单卡会话结构化近况气泡（`CardAssistant.kt`、`AssistantConversations.kt`）**：保留隐藏底栏的沉浸体验；「查看近况」升级为基于真实快照的结构化轻卡片气泡（顶部来源与核验时间、中部大字核心结果 + 语义状态胶囊 + 补充字段、底部蓝色 `卡片详情 >` 入口），清理旧版「模拟设备 · 」前缀并保留「演示数据」真实性标识。
- **会话资料（`AssistantProfile.kt`）**：补充 `来源 · 核验时间` 副标题区分同名卡，移除无关的模型设置。
- **新建任务卡与建卡记录（`TaskCreationChat.kt`）**：统一命名为「新建任务卡」/「建卡记录」，统一圆形返回顶栏、居中「想查什么？」白卡 + 可点示例胶囊（点击回填输入框不自动发送）、圆角输入栏与干净的建卡记录空态。
- **跨卡整理（`AssistantScreen.kt`）**：移除顶栏常驻「模型设置」，保留生成建议后需用户明确确认再建组的机制。

### 2.4 「个人路线详情与运行页面」通用化重构
- **统一页面骨架（`ReviewedRouteScreens.kt`、`RouteScreen.kt`）**：单层顶栏（40dp 圆形返回 + 「模板详情」/「卡片详情」+ 40dp 圆形「…」更多），彻底消除叠加顶栏、重复大标题与底部零散按钮。
- **完全通用化组件**：所有当前已创建及未来新建的个人路线模板与运行卡片统一走 `RouteHeroCard`、`RouteResultCard`、`RouteActionCard`、`RouteParameters`、`RouteRemoval`：
  - 状态胶囊按真实阶段呈现蓝/绿/橙语义，仅真实复验通过显示绿色「复验通过」，默认隐藏内部版本号。
  - **通用长文本折叠/展开**：超过 6 行自动显示自然预览与 48dp「展开全文 / 收起全文」按钮；展开后完整保留原始 Markdown 进入主滚动区（无内嵌滚动），切换路线或结果后自动重置展开态；隐藏测量节点通过 `clearAndSetSemantics {}` 移出无障碍树防重复朗读。
  - **运行态交互**：无历史结果不渲染空框；有历史结果独立标注「上次成功结果」及历史查询对象；底部左描边「停止查询」（弹二次确认且防重入）+ 右实心「返回空间」（仅 `close()`，不停止任务）；顶栏更多收纳「停止并删除 / 删除模板 / 删除卡片」与版本恢复，危险操作均走红色确认弹窗。

---

## 3. 核心设计与开发约定（后续维护必读）

1. **视觉系统**：严守 `CardDockTheme.kt`（画布 `#F2F4F7`、卡片 `#FFFFFF`、主墨 `#111827`、钴蓝 `#2563EB`、翡翠 `#10B981`），禁止引入非必要的渐变、重阴影或装饰文案。
2. **模型配置单一入口**：常驻入口统一位于 **`我的 → 进阶设置 → 模型配置`**；其他业务页不得再次平铺常驻「模型设置」按钮，仅在用户触发依赖模型操作且未配置模型时（经 `updateModelSettings` 安全读取）提供轻量跳转。
3. **同名卡片区分与真实性**：所有选卡、分类、流程、对比、会话目录列表统一复用 `FunctionCard.kt` 中的 `CardRecord.cardMetaSubtitle()` 与 `CardRowLeadingIcon()`；会话目录时间列必须使用 `snapshot?.fetchedAt`，禁止用聊天时间冒充核验时间。
4. **本地数据向后兼容**：`AssistantConversations.kt` 中 `CardMessage.cardSnapshot: CardStatusSnapshot? = null` 带默认值，升级覆盖安装可直接反序列化旧版 JSON 历史记录，切勿修改已有字段名或删除默认值。
5. **个人路线严禁示例特判**：禁止按应用包名、需求文案或路线 ID 为具体样例写死页面，必须基于 `DockRoute` 的真实 `phase`、`saved`、`isTemplate`、`slots`、`result`、`taskId` 动态驱动展示。
6. **图标依赖约束**：项目不依赖 `material-icons-extended`，优先使用 `material-icons-core` 与 `DockIcons.kt` 中内联的矢量图标。

---

## 4. 本地构建、测试与真机安装指南

### 4.1 环境要求
- **JDK**：JDK 17（项目 Gradle Toolchain 要求 JDK 17；如本机默认 JDK 21，需显式设置 `JAVA_HOME`）。
- **Android SDK**：`compileSdk = 36`（如 `D:\AndroidSDK`）。
- **Windows 非 ASCII 路径注意**：若仓库位于含中文字符路径下（如 `D:\智能终端开发\carddock-main-qa`），`protoc` / `aidl` / `:core:test` 会报错，需先通过 `subst` 映射纯 ASCII 盘符再执行 Gradle：

```powershell
subst W: "d:\智能终端开发"
try {
    $env:JAVA_HOME = "W:\AppReorganizer\toolchain\jdk-17.0.21+9"
    $env:ANDROID_HOME = "D:\AndroidSDK"
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
    Set-Location "W:\carddock-main-qa"
    .\gradlew.bat ":core:test" ":app:testPhoneUnitTest" ":app:assemblePhone" `
        "-PcarddockPhone=true" "-PcarddockPhoneSuffix=.ui20261211" --console=plain
} finally {
    Set-Location "d:\智能终端开发"
    subst W: /D
}
```

### 4.2 真机覆盖安装（保留用户数据）
```powershell
adb -s <设备序列号> install -r app\build\outputs\apk\phone\app-phone.apk
```
> 禁止在未获用户明确授权前执行 `adb uninstall` 或 `pm clear`，以免丢失已有卡片、个人路线、模型配置与会话数据。

---

## 5. 验证结果与已知待测边界

### 5.1 已通过项
- **单元测试**：`:core:test`、`:app:testPhoneUnitTest` 全部通过。
- **静态检查**：`:app:lintVitalPhone` 0 错误；本轮修改的 Kotlin 文件 0 新增警告。
- **独立代码审查**：每轮改造均经独立只读子代理审查，全部 Must-Fix 项均已修复并二次验证。
- **真机实拍验收（vivo V2359A，Android 16）**：
  - 空间（16 张，A01–A17）与助手（10 张，B01–B11）全路线截图核验通过；
  - 个人路线模板详情（系统时钟折叠/展开全文、顶栏更多、删除确认、创建确认、网易 BUFF 通用化验证，共 6 张）截图核验通过；
  - 覆盖安装后既有 6 张卡片与 2 条个人路线模板完整保留，`CrashCount = 0`。

### 5.2 待实测边界（供测试/后续联调关注）
- 依赖真实外部在线大模型推理的链路（新建任务卡多轮规划、从零建卡对比方案生成、跨卡整理在线建议）需在配置真实 API Key 后做端到端联调。
- 个人路线实时运行态（运行中停止查询、查询失败重试、可变参数多槽位提交）及真实删除/保存对比组写入因本轮非破坏性验收约束未实际修改真机数据，建议在测试机上结合测试账号/夹具做完整破坏性回归。
