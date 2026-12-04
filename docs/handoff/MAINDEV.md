# maindev 真机版交接

交付日期为 2026-12-04。想看实机效果，可以直接安装分支里的 APK。要接手开发，从仓库根目录构建手机增强版。

## 安装到 Android 手机

1. 在 Android 11 或更高版本的手机上打开 [现场验收 APK](../../dist/carddock-maindev-field.apk)，在 GitHub 文件页点 **Download raw file**，下载后用系统安装器打开。跨应用路线建议先用 ARM64 真机验证。
2. 也可以用 USB 安装。在已开启 USB 调试的手机上接受电脑授权，再在仓库根目录运行以下命令。

```sh
adb devices
adb install -r dist/carddock-maindev-field.apk
adb shell am start -n com.life0423.carddock.trial20261203/com.life0423.carddock.MainActivity
```

| 项目 | 本次交付 |
| --- | --- |
| 版本 | `0.2.1-integrated`，versionCode `39` |
| 应用包名 | `com.life0423.carddock.trial20261203` |
| APK 大小 | 99,441,576 字节 |
| SHA-256 | `9db4c5019c1004f865c6f4b53c6ace3bc4506f78e233a532342e3a2b9e10e53a` |

Windows 用 `Get-FileHash dist/carddock-maindev-field.apk` 核对，Linux 用 `sha256sum dist/carddock-maindev-field.apk`。交付时已与 vivo 实际安装的 APK 逐一核对。覆盖安装要求包名和签名匹配。若提示 `INSTALL_FAILED_UPDATE_INCOMPATIBLE`，需要保留已有数据的设备可使用下文的独立包名安装开发包。

## 首次试用

| 想验证什么 | 操作 | 预期结果 |
| --- | --- | --- |
| 快速体验建卡 | 空间 → 建卡 → 演示模板 → 选择一项 → 创建并运行 | 空间打开新卡，结果来自演示数据。选择后取消，空间卡片数量不变。 |
| 制作个人路线 | 我的 → 配置支持工具调用的模型；在「手机助手」完成本机连接。再到「模板 → 个人路线 → 新建试查」，输入“打开系统时钟，告诉我有哪些标签”，按提示确认查询范围、复验并保存路线模板 | 返回模板页，刚保存的路线排在个人路线列表前面。首次安装需要先创建自己的路线。 |
| 复用这条路线 | 空间 → 建卡 → 个人路线 → 选择已保存的时钟路线 → 确认参数 → 创建并运行 | 直接创建独立卡片并执行，成功后在空间打开新卡查看当次结果。路线模板仍可复用；草稿和未通过复验的路线不会进入选择器。 |
| 查看任务及其他入口 | 空间 → 任务 → 手机任务与回执；空间 → 建卡 → 其他方式 | 前者查看执行状态，后者可进入自定义任务、试查、保存页面等入口。 |

跨应用查询需要模型服务可用、手机助手连接正常，并按系统提示授权。配对码、模型密钥仅在使用者自己的手机填写。云空间与模板广场共用登录会话和开发侧预设的 HTTPS 地址，用户只需注册或登录账号。本地演示建卡可先独立验证。

## 从源码构建同款手机增强版

准备 JDK 17、Android SDK Platform 36、Android SDK Build-Tools 及 Platform-Tools。设置 `JAVA_HOME` 和 `ANDROID_HOME`，或在 Android Studio 配好 SDK。首次构建需要联网下载 Gradle 和 Maven 依赖。下面从仓库根目录启动随项目提供的 Gradle 8.11.1 wrapper，`-p .` 将构建目标指向卡坞主工程。

```sh
git clone --branch maindev --single-branch https://github.com/Life0423/carddock-android.git
cd carddock-android
```

**Windows PowerShell**

```powershell
.\experiments\mika-android\gradlew.bat -p . "-PcarddockPhone=true" "-PcarddockFieldSuffix=.trial20261203" :app:assembleField
```

**macOS / Linux**

```sh
bash experiments/mika-android/gradlew -p . -PcarddockPhone=true -PcarddockFieldSuffix=.trial20261203 :app:assembleField
```

产物在 `app/build/outputs/apk/field/app-field.apk`。`field` 采用日常包界面和本机调试签名。队友用自己的签名构建时，可将上述后缀换为 `.maindevlocal`，再运行 `adb install -r app/build/outputs/apk/field/app-field.apk`。这样能与交付包并排安装，两者有各自的应用数据。

## 验证记录与续测

- **已实测**。vivo 上从个人路线创建系统时钟卡，卡面显示「已更新」，读到闹钟、世界时钟、秒表、计时器四项。另已核对「待取快递」的模板确认页及退出操作。
- **自动化覆盖**。本轮 34 项定向测试通过，覆盖发布后返回模板、已发布路线进入选择器、模板与卡片参数独立、修改需求后创建、首次运行失败保留卡片等。可在 PowerShell 复跑同一组测试。

```powershell
.\experiments\mika-android\gradlew.bat -p . "-PcarddockPhone=true" :core:test --tests "*PrototypeControllerTest" :app:testDebugUnitTest --tests "*PublishedRoutePickerTest" --tests "*CardDockUiTest" --tests "*CompareGroupUiTest" --tests "*PhoneCardBridgeTest.routeDraftVersionsAndInstancesKeepIndependentTargets"
```

- **待续测**。在队友的新设备上从空数据完成首次配对、首次试查和拔线复用；用实际待取快递、外卖订单、书架验证业务结果；用两个测试账号验证云空间协作。Mika 长任务从探索记录中精简步骤的方案留待后续讨论。
- **开发定位**。空间的模板选择器在 [CardTemplatePicker.kt](../../app/src/main/kotlin/com/life0423/carddock/ui/CardTemplatePicker.kt)，个人路线发布与复用在 [RouteScreen.kt](../../app/src/phone/kotlin/com/life0423/carddock/ui/RouteScreen.kt) 和 [PhoneTools.kt](../../app/src/phone/kotlin/com/life0423/carddock/ui/PhoneTools.kt)，普通模板创建与首次运行在 [CreationController.kt](../../core/src/main/kotlin/com/life0423/carddock/core/session/CreationController.kt)。完整功能清单见 [TEST_CHECKLIST.md](../TEST_CHECKLIST.md)。
