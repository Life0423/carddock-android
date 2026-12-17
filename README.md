<p align="center">
  <img src="assets/brand/carddock-mark.svg" width="84" alt="卡坞标志">
</p>
<h1 align="center">卡坞 · CardDock</h1>
<p align="center">把常去的页面和常查的任务收进卡片里。免费开源，适用于 Android。</p>
<p align="center">
  <a href="https://github.com/Life0423/carddock-android/releases/latest"><strong>下载最新版</strong></a> ·
  <a href="https://github.com/Life0423/carddock-android/issues">反馈问题</a> ·
  <a href="CONTRIBUTING.md">参与贡献</a> ·
  <a href="LICENSE">Apache 2.0</a>
</p>

午饭想比三家外卖的到手价？把常用的应用放进同一个卡组，按住图标左右滑动，记下每家的价格，卡坞会算出差额。下次要查快递，也可以把验证过的查询步骤存成任务卡，点开就能看到上次查到的结果和时间。

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="首页的今天吃什么卡组和新手卡包">
  <img src="docs/screenshots/prices.png" width="23%" alt="手动记下三笔练习价，最低价为 18 元">
  <img src="docs/screenshots/templates.png" width="23%" alt="模板页中的包裹、选书和出行任务">
  <img src="docs/screenshots/new-task.png" width="23%" alt="从模板、页面或文字描述创建任务卡">
</p>

首页和任务卡创建页来自 Android 模拟器，手动比价和模板页来自 vivo 真机。图中价格为练习数据。

## 安装

当前公开测试版为 **0.1.16**。首次安装建议选手机版。只想建卡、分组、手动比价，或者手机系统低于 Android 11，可以选基础版。

| 下载 APK | 系统要求 | 包名 |
| --- | --- | --- |
| [手机版 · 内置 Mika 手机助手](https://github.com/Life0423/carddock-android/releases/download/v0.1.16-prototype/carddock-v0.1.16-phone.apk) | Android 11+ | `com.life0423.carddock.merged` |
| [基础版 · 不含 Mika](https://github.com/Life0423/carddock-android/releases/download/v0.1.16-prototype/carddock-v0.1.16-split.apk) | Android 8+ | `com.life0423.carddock` |
| [调试版 · 供开发者测试](https://github.com/Life0423/carddock-android/releases/download/v0.1.16-prototype/carddock-v0.1.16-prototype.apk) | Android 8+ | `com.life0423.carddock.prototype` |

**升级请选相同包名，直接覆盖安装。** 卸载会清除本机数据。三个公开版本沿用上版测试签名，数据各自独立。内测版 `.paperphone` 的卡片也不会迁移到公开手机版 `.merged`。

[查看 0.1.16 更新记录](https://github.com/Life0423/carddock-android/releases/tag/v0.1.16-prototype) · [下载 SHA-256 校验文件](https://github.com/Life0423/carddock-android/releases/download/v0.1.16-prototype/SHA256SUMS.txt)

## 第一次打开

1. **试试卡组。** 打开首页的「今天吃什么」，按住图标左右滑动，分别记下 23、18、20 元。卡坞会标出 18 元最便宜，另外两家分别贵 5 元和 2 元。示例不会打开外卖应用，退出就会清空练习价格。以后可以从「我的 → 试试卡组手势」再次体验。
2. **建一张自己的卡。** 点「卡坞 → ＋ → 添加应用」，选一个常用应用，保存后从首页点开卡片。想直达某个内页，可以再从卡片详情设置，跟着提示验证能否回到目标页。
3. **保存一项任务。** 在「模板」挑一项任务，先看它需要哪个应用和哪些权限。试运行后，核对来源、结果和时间再保存。下次查询失败或取消，卡片会保留上次成功的结果，请留意时间。

想暂时腾出首页，把卡收回「我的卡册」即可，放回时会保留进度。**确认「碎卡」会永久删除选中的卡片**，请先看清确认框里受影响的卡组、手记价格和流程。

## 支持范围与隐私

- **页面直达**取决于来源应用版本、登录状态和系统支持。以淘宝里的菜鸟驿站为例，设置时搜「菜」选择入口，再从淘宝首页复查是否到了「待取件」。只打开淘宝首页还不算成功。部分页面仍需回原应用操作。
- **本机空间**可直接建应用卡、分组和记价，无需账号或模型密钥。公开安装包没有配置内测账号、共享空间和模板广场服务。演示模板使用模拟数据。
- **系统授权**按功能开启。页面读取可能需要无障碍服务，来源通知提醒默认关闭。只在了解授权范围后开启，不再使用时可在 Android 设置中撤回。
- **模型服务**由你自行配置。使用依赖模型的任务时，相关输入和页面内容可能发往所选服务。请避免在任务中提供密码、验证码或支付信息。

## 参与开源

欢迎用中文[提交 Issue](https://github.com/Life0423/carddock-android/issues/new)。即使不写代码，也可以帮忙验证某个应用的页面直达。请写明手机型号、Android 版本、卡坞版本与安装包、来源应用版本，以及从哪一步开始与预期不同。截图和日志请先遮住姓名、地址、取件码、令牌等隐私信息。

准备提交代码或文档时，请先看[贡献指南](CONTRIBUTING.md)。从 `main` 创建分支，每个 Pull Request 聚焦一个问题，并附上复现步骤和验证结果。

### 从源码构建

准备 JDK 17 和 Android SDK，设置 `ANDROID_HOME` 或在 `local.properties` 中指定 `sdk.dir`。调试版使用 Android SDK Platform 35，手机版还需要 Platform 36。

```sh
git clone https://github.com/Life0423/carddock-android.git
cd carddock-android
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

构建内置 Mika 的手机版时运行以下命令。

```sh
./gradlew --no-parallel --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4g -Dfile.encoding=UTF-8' \
  -PcarddockPhone=true -PcarddockPhoneSuffix=.merged :app:testPhoneUnitTest :app:assemblePhone
```

APK 位于 `app/build/outputs/apk/debug/` 或 `app/build/outputs/apk/phone/`。本地构建的签名可能与公开包不同，建议在模拟器或测试设备上安装。

[Android 应用](app/) · [核心逻辑](core/) · [Mika 集成](experiments/mika-android/) · [开发手册](DEVELOPMENT.md) · [工程结构](docs/INTEGRATION.md) · [测试与设备验证](docs/verification.md)

## 许可证

卡坞采用 [Apache License 2.0](LICENSE)。手机版内置的第三方组件按各自许可证分发，详见[第三方声明](experiments/mika-android/licenses/THIRD_PARTY_NOTICES.md)。本版同时提供 [Mika 0.1.38 运行环境对应的 GPL 源码、构建配方和补丁](https://github.com/Life0423/carddock-android/releases/download/v0.1.16-prototype/mika-0.1.38-gpl-sources.tar.gz)。
