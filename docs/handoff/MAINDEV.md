# maindev 队友交接说明（0.1.13 任务卡专项修复版）

- **交付日期**：2026-12-15（北京时间）
- **交付分支**：`maindev`（基于 `main` `0.1.13` 基线 `7cde1c2` + 本轮任务卡专项修复）
- **适用范围**：Android 11+（手机版内置 Mika 助手，编译 SDK 36，目标 SDK 35）

---

## 1. 本版修复内容总览

本轮围绕真机暴露的 3 个核心任务卡问题完成修复，并经过独立代码审查（9 项审查意见全部整改）：

1. **P0：修复 AI 执行器 `TaskRun.execute` 在 Android 16 真机上的 `VerifyError` 崩溃**
   - **根因**：`TaskRun.execute(priorTurns)` 为 732 行超长 `suspend` 函数，跨挂起点捕获大量局部 `var`（编译为 `Ref$ObjectRef`），导致 DEX 状态机寄存器超 `v356`、偏移超 `0x6727`，生成非法 `copy-cat1` 指令被 Android 16 ART 字节码校验器硬拒绝。
   - **改动**：引入 `RunContext` 收拢单次运行资源句柄，将原 `execute` 内聚的 6 个子流程拆分为私有方法（`connectPhone`、`createWebPort`、`moveTaskToDisplay`、`moveBackToAgentDisplay`、`resolveRouteMatcher`、`buildTakeover`、`verifyCardPrice`、`cleanupRun`），保持原有资源生命周期与 `NonCancellable` 清理顺序不变。
   - **关联修复**：修复手动带路进入菜鸟取包裹页时把英文来源应用名（如 `Cainiao`）误当作页内必须出现对象的问题，并将非书籍任务的缺失提示从「对应书目或详情」改为「对应对象或详情页」，同时继续严格拦截无关页面。
   - **关键文件**：
     - [TaskRun.kt](../../experiments/mika-android/app/src/main/java/com/wangzan101/mika/task/TaskRun.kt)
     - [TaskUnderstanding.kt](../../app/src/main/kotlin/com/life0423/carddock/ai/TaskUnderstanding.kt)
     - [PageRouteService.kt](../../app/src/main/kotlin/com/life0423/carddock/platform/routes/PageRouteService.kt)

2. **P1：适配美团 12.71.202 历史外卖订单详情页**
   - **根因**：原 `MeituanPage.kt` 硬编码 12.68.402 的混淆资源 ID（`ifs`、`r19`、`fqa`），美团 12.71.202 重新混淆后持续返回 `WAITING` 直至超时。
   - **改动**：保留 12.68.402 精确容器 ID 兼容路径，新增不依赖易变混淆 ID 的结构化详情核验（要求同一订单详情公共祖先下「订单信息」、目标状态与「订单号码」均唯一，杜绝把订单列表页误认成详情页或接受错单；配送态 ETA 与骑手距离严格限定在状态头部局部容器内读取）。无路由编号时保留 60 秒手动打开路径，不编造路由。
   - **关键文件**：
     - [MeituanPage.kt](../../app/src/main/kotlin/com/life0423/carddock/platform/MeituanPage.kt)
     - [MeituanDeviceGateway.kt](../../app/src/main/kotlin/com/life0423/carddock/platform/MeituanDeviceGateway.kt)

3. **P1：补齐定时后台刷新解锁补查与无障碍异常状态识别**
   - **解锁补查**：在 `AppContainer` 进程级动态监听 `ACTION_USER_PRESENT`（兼容 API 26–36），用户亲自解锁后等待数据加载完成，调用 `PrototypeController.retryPendingScheduledRefresh()` 对锁屏期间延后且当前满足后台读取条件的待检查卡片补查一次（按 `refreshPendingAt` 去重，不抢占前台、不绕过锁屏，在修改/取消计划、删卡、重置时同步清理状态）。
   - **无障碍三态识别**：通过 `ComponentName.unflattenFromString` 区分「已连接」「异常未运行（系统已勾选但未绑定，需关闭后重新开启）」「未开启」，在「我的 → 页面服务」弹窗及缺权限提示中明确区分，并从系统设置返回前台时自动刷新。
   - **刷新条件说明**：在 `TaskRefreshSettings` 中按三类卡片（手机助手路线卡、页面字段带路卡、美团/菜鸟等原生模板卡）清晰说明后台刷新前置条件。
   - **关键文件**：
     - [AppContainer.kt](../../app/src/main/kotlin/com/life0423/carddock/AppContainer.kt)
     - [PrototypeController.kt](../../core/src/main/kotlin/com/life0423/carddock/core/session/PrototypeController.kt)
     - [PhoneCardBridge.kt](../../app/src/phone/kotlin/com/life0423/carddock/PhoneCardBridge.kt)
     - [CardDockAccessibilityService.kt](../../app/src/main/kotlin/com/life0423/carddock/platform/CardDockAccessibilityService.kt)
     - [CapabilitySheet.kt](../../app/src/main/kotlin/com/life0423/carddock/ui/CapabilitySheet.kt)
     - [ProfileScreen.kt](../../app/src/main/kotlin/com/life0423/carddock/ui/ProfileScreen.kt)
     - [TaskRefreshSettings.kt](../../app/src/main/kotlin/com/life0423/carddock/ui/TaskRefreshSettings.kt)

---

## 2. 从源码拉取与构建

### 环境要求
- **JDK**：JDK 17（如 Temurin 17）
- **Android SDK**：Platform 36（手机版）/ Platform 35（基础 Debug 版）、Build-Tools 36.0.0、Platform-Tools
- **Windows 中文路径注意**：AGP 8.7.3 在 Windows 上要求工程路径为纯 ASCII 字符。如本地目录含中文，可用 `subst` 映射纯英文盘符后在映射盘根目录构建（零拷贝且同步）：

```powershell
# 拉取 maindev 分支
git fetch origin maindev
git checkout maindev

# 若本地路径含中文，映射到纯英文盘符（示例）
subst Q: "D:\你的仓库路径"
Set-Location Q:\

# 构建手机版 APK（独立测试包名，不覆盖原包数据）
.\gradlew.bat "-PcarddockPhone=true" "-PcarddockPhoneSuffix=.repairqa" :app:assemblePhone

# 构建基础 Debug APK 与运行核心单测
.\gradlew.bat :core:test :app:assembleDebug
```

**macOS / Linux**：
```sh
./gradlew -PcarddockPhone=true -PcarddockPhoneSuffix=.repairqa :app:assemblePhone
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug
```

- **手机版 APK 产物路径**：`app/build/outputs/apk/phone/app-phone.apk`（约 97.6 MB，因接近 GitHub 单文件 100 MB 上限，本分支不直接提交二进制 APK，请按上述命令本地构建或从本轮本地交付获取）
- **本轮验收构建校验**：
  - 包名：`com.life0423.carddock.repairqa`（`0.1.13`，`versionCode=14`，debug 测试签名）
  - SHA-256：`365CA71F672549929E6D4D1E23BCE25AC113524B662D6CA0A2A1BCC4847DC5D7`

### 真机安装与启动
```powershell
adb devices -l
adb -s <DEVICE_ID> install -r app/build/outputs/apk/phone/app-phone.apk
adb -s <DEVICE_ID> shell am start -n com.life0423.carddock.repairqa/com.life0423.carddock.MainActivity
```

> 建议使用独立后缀（如 `.repairqa` 或 `.maindevlocal`）与已有 `.paperphone` 包并存，避免覆盖原有账号与卡片数据；测试无障碍读取时请仅启用当前被测包的对应服务，测完后恢复。

---

## 3. 已完成验证与待队友续测清单

### 已通过验证
- **Android 16 真机 ART 校验与冷启动**：在 vivo V2359A（Android 16 / API 36）安装 `com.life0423.carddock.repairqa` 后，执行 `cmd package compile -m verify -f` 返回 `Success` 且零 `VerifyError`（修复前基线包稳定复现 `[0x6727] copy-cat1 v13<-v356`）；冷启动 `MainActivity` 耗时 `293ms`，进程正常无崩溃。
- **自动化回归测试**：
  - `:core:test`：**89/89** 全通过（含锁屏延后与解锁补查回归 `PrototypeControllerTest`）。
  - 本轮新增回归用例全通过：`CardDockAccessibilityServiceTest`（美团 12.71.202 详情/错单/列表/两层头部配送态/首页 + 无障碍三态）、`TaskHandoffTest`（英文应用名不阻断交接 + 非书籍对象拦截）、`ProfileOptionsTest`（无障碍「异常未运行」文案）。
  - 注：Windows NTFS 下 `:app:testPhoneUnitTest` 有 5 项既有环境失败（`FileTriggerStore.kt:112` 与 `PrivateCipherFile.kt:49` 的 `File.renameTo` 覆盖已存在文件行为），Linux/macOS CI 下不受影响。

### 待队友在真机上继续验收
1. **AI 执行器端到端（P0）**：在 `.repairqa` 配置测试模型并获准发送菜鸟页面内容后，分别用中文「帮我查看菜鸟当前有几个待取包裹」与英文 `Check the number of packages waiting for pickup in Cainiao` 完成冷启动及重复试查（≥3 次），核对无崩溃、独立复查、保存、重启找回与刷新，同时验证取消及「我来带路」进入菜鸟取包裹页。
2. **美团 12.71.202 真实订单（P1）**：用同一笔真实已完成订单完成试运行、保存、重启和两次刷新；再用另一笔订单作错单负例，核对原卡结果和成功时间不变；如有在途订单补测配送态。
3. **定时后台刷新与解锁恢复（P1）**：通过界面设置近期计划自然到点触发，核对「来源在前台」「其他应用前台」「来源未启动/错页」「熄屏锁屏 → 用户解锁自动补查」「无障碍关闭/异常绑定 → 恢复」「多卡与关闭计划」。
4. **缺样本/缺客户端项**：番茄免费小说（测试机未安装 `com.dragon.read`）、菜鸟待取包裹正样本（取件码与驿站对应）、真实账号自然登录过期恢复。
