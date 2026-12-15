# 卡坞 0.1.10 自动卡面

目标是让新建和升级保留的应用卡、自建组与卡册拥有一致的纸艺封面。入口仍然只选择已安装的应用。沿用 0.1.9 本地体验包的签名、包名、数据和卡片操作，保持模板、照片、组件和直达配置的优先级。

在 Android 客户端 UI 层完成。复用 PaperIllustrations、DockCardFrame、PaperDeckCover、DeckStage 与 PrintedCard。通过本机包管理器读取已选应用的图标和类别，后台提取颜色，选择场景插画或用纸艺底版排印真实图标。不引入独立服务、网络请求、读屏、数据库改动或建卡必填项。相同来源使用稳定视觉，换标题或调整卡序不能随机换图。

- [x] 使用现有 0.1.9 用户安装包，在独立 Android 14 模拟器创建普通应用、未知应用和自建卡组，留存升级前截图。
- [x] 在 `ui/PaperCoverRules.kt` 和 `PaperCoverRulesTest.kt` 验证直达目标、具体用途、名称、包名和系统类别的优先顺序。小红书不能配成书、微信读书不能配成聊天、微信的南望体育能显示运动场。混合卡组不使用首项强行定性。
- [x] 在 `ui/PaperArt.kt`、`ui/AppCover.kt` 和 `drawable-nodpi` 接入新纸艺与图标主题。用纯色、透明背景、黑白和缺失应用验证配色后备。图集、图标与颜色在后台加载，文字遵循既有明暗主题。
- [x] 将同一套卡面用于 `SpaceScreen.kt`、`PaperDeck.kt` 和 `CardFinishes.kt`。在 `testDebug` 和隔离模拟器上验证大字、窄屏、触摸、换页、四成员组、卡册和长名称。验证手选封面和组件不被替换。
- [x] 使用 `bash gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` 和 `bash gradlew -PcarddockPhone=true -PcarddockPhoneSuffix=.paperphone :app:testPhoneUnitTest :app:lintPhone :app:assemblePhone`，对本轮独立差异审查并回归。核对新装、同签名覆盖、版本、摘要和权限。仅在本地交付。


## 2026-12-15 验收记录

本机体验包为 `com.life0423.carddock.paperphone` 0.1.10，版本号 11。与 0.1.9 的证书及 18 项权限声明相同，安装包增加 875195 字节。本地交付文件 SHA-256 为 `411e9c2664f2b87e59313f489ab32fd0e87d16a4750e0d7e40aa01bc0749e5f5`。

- 核心 84 项、Debug 351 项、Phone 128 项通过，无失败、错误或跳过。两种构建 Lint 均为 0 错误，分别保留 38、35 条警告。取色单测使用基础 Application，完整手机版的启动另在模拟器验证。
- Android 16 中文系统全新安装，飞行模式下从本机应用列表创建 YT Music、Maps、Gmail、Chrome、时钟、日历、相机和设置八张卡，检查重选、定位已有卡、冷启动、深色和 320dp 宽度下 135% 字号的单列排版。示例组横滑到淘宝闪购，选择系统时钟时外部打开后可返回。
- Android 14 独立设备直接从 0.1.9 升级。4 张卡及个人图片保留，首次安装时间为 2026-12-14 23:52:37。另一台从 0.1.9 经开发构建升级的 Android 14 设备保留原来的 13 张卡和 Daily 四成员组。三台设备安装后的 base.apk 均与交付包摘要一致。
- 24 个场景图案可复用。未知用途使用三种纸质底版，混合组用收纳袋。松风、琥珀、Nocturne、流光和微光实验室的第七个小工具为独立离线测试应用，验证类别、未知用途、图标颜色和长标题。没有给这些名称写入识别规则。
- 模拟器宿主负载波动较大，启动和转场时间不能当作实体机基准。未做实体机、第三方商业账号及商店发布验收。自动配图没有扩展第三方应用允许嵌入或直达的范围。
