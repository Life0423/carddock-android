# 卡坞「纸境」开发与验收计划

目标是在 2026-12-14 10:00（北京时间）前交付可以安装和实际操作的 Android 体验版。以 3b50be4 为基线，沿用 Kotlin、Compose、现有四个主入口、卡片持久化和云服务协议。交付以本机代码与独立包为界。

## 从首次启动到日常使用

- [x] 入口和视觉。修改 ui/theme/CardDockTheme.kt、DockMotion.kt 和 ui/SpaceScreen.kt。空空间一屏内可看到加卡、可玩的「今天吃什么」及模板入口。实卡显示自己的图标、名称、来源和状态。浅暗两套色板在 360dp 宽度下检查，真实数据不被插画遮挡。
- [x] 卡组。新增 ui/PaperDeck.kt，调整 ui/CardPreviews.kt。按下有反馈，横向扫过成员时近处放大、两侧让位。松手只选择，点击才进入成员详情。下拉或返回收起，保留原列表与搜索。示例不写入本机，不运行任务，不自动打开外部应用。
- [x] 从零建组。新增 ui/AppGroupPicker.kt，在 PrototypeController.kt、PrototypeState.kt 增加 saveAppGroup。一次选择多个已安装的 App，未确认前不建卡。尽量复用已有普通入口，与新卡一起原子保存，保留原组、已有直达和卡片数据。沿用 GroupEditor 选择现有卡，保留助手逐张取证和比较。
- [x] 建卡和助手。PageCards.kt 的搜索、重选、添加和网页确认均可用。CardAssistant.kt、TaskCreationChat.kt、CompareCreationChat.kt 共用 AssistantComposer.kt。输入清空、不可发送、失败重试和返回保留草稿由界面测试与模拟器分项核验。
- [x] 账号与引导。ProfileScreen.kt、SquareScreens.kt 使用已有 SquareClient。允许只在本机使用，说明登录的用途和自建服务入口。分别验证地址错误、注册、退出、错误密码、重新登录、进程重启。保留注销二次确认与加密会话，不内置公共地址或凭据。

## 验证

- [x] 用 CompareGroupTest 验证有序引用、重启、写入失败回滚。在 Compose 测试中检查示例、切换、返回、建卡与旧流程。执行 `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`。
- [x] 执行 `./gradlew :app:assemblePhone :app:testPhoneUnitTest -PcarddockPhone=true -PcarddockPhoneSuffix=.paperphone`。在隔离模拟器上核对包名和 SHA-256，运行实卡和多次操作，查看截图、录屏、崩溃记录和重启后的内容。
- [x] 检查最终差异、独立审查、修复复验。真机、远程云服务、第三方登录或真实业务在没有证据时单列，不把演示或启动应用算作接入成功。

## 2026-12-14 本地验收记录

本次勾选限于本地开发与复验。分支为 `codex/paper-dock-1213`，基线为 `3b50be4`。没有合入主线或发布。手机版包名为 `com.life0423.carddock.paperphone`，版本为 `0.1.6-paper-phone`，要求 Android 11 及以上。它使用独立的本机存储和调试签名，不会读取旧包数据。

- Android 14 全新安装。首页直接使用示例，选择 Clock 后保存应用卡，再选 Calendar、Clock、Files 建组。冷启动后顺序一致，助手显示共 3 张卡。移出 Clock 再解散其余两张，原卡均在，仍可打开。
- Android 14 覆盖早期纸境体验包。保留置顶、卡组和单卡。第 3 张 Files 提示不支持嵌入，进入系统下载页并返回后仍选中 Files。允许嵌入的独立测试应用 Paper Probe 在卡内由 7 变为 8 再变为 9，强停源应用后单独冷启动仍为 9。没有用这项结果推断其他应用可嵌入。
- Android 16。修复同帧连点误开底层模板。连续 8 轮点向模板、按钮或底栏，均停在示例预览。动画结束后可以正常建组。在 160% 字号和深色主题下复核名称、展开和收回。云空间选本机后回到卡片。
- 账号。调试版只连接隔离的本机服务。两次密码不一致在本地拦截，注册、退出、错密、重新登录和冷启动恢复原云空间均已验证。手机版未配置公网服务，要求 HTTPS。没有接入真实大模型，助手故障重试由界面测试验证。
- 测试。核心 81 项、调试版 213 项、手机版 112 项无失败或跳过。变体之间有重复用例。服务端 4 项通过。两版全量 Lint 均为 0 错误，调试版有 39 个警告，手机版有 35 个警告。独立审查发现的问题已修复并复测。
- 流畅度。在两台模拟器分别用 `dumpsys gfxinfo` 重置统计并采样。连续开合 4 次，Android 14 的 157 帧中有 17 个卡顿帧，Android 16 的 160 帧中有 13 个。横滑 4 个来回分别为 10/514 和 8/519。运行负载与设备不同，未据此估算真机帧率。

三次安装后提取的 SHA-256 均与交付的 APK 相同。

```text
fad8969a3a61923621d21df2bc307e416e6a3bfec4fedc1096cbf4e0aa1dc943
```

两段交付录屏分别来自 Android 16 的示例卡组和 Android 14 的独立计数应用。首屏「今天吃什么」仅供试用手势。美团、京东秒送、淘宝闪购等实际业务、微信小程序直达及真机流畅性仍待单独验收。上面勾选的范围不涵盖这些场景。
