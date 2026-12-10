# CardDock maindev 交付与接手

> **最新更新（2026-12-10 八轮 UI/UX 重构版）**：请优先阅读 [2026-12-10 八轮 UI/UX 重构队友交接文档](2026-12-10-ui-redesign-handoff.md)（含全部 22 个改动文件索引、23 张 vivo 真机验收截图及构建复现命令）。

## 版本与下载

| 项目 | 记录 |
| --- | --- |
| 交付分支 | `maindev` |
| 已验收代码来源 | `15bd073`（功能实现 `ac4cf52`，Mika 运行库导入 `0ea1aef`） |
| 界面与验收基线 | `main@25cccb2`（v0.1.3） |
| 原 maindev 参考与历史 | `30c1f26`，由融合提交保留为祖先 |
| 实机 APK | [carddock-maindev-vivo.apk](../../dist/carddock-maindev-vivo.apk) |
| 包名 | `com.life0423.carddock.next20261209` |
| 版本 | `0.1.3-prototype-routes`，versionCode 4 |
| SHA-256 | [校验文件](../../dist/SHA256SUMS) · `94eb3d443a40751919b70d8a2aeb59ac2cf7f4b8623d70f701f62af1fb17e306` |
| 原型图 | [46 张 V1 + 10 张专项稿](prototypes/README.md) |

融合提交选用经过 vivo 验收的 main 派生版本作为完整应用树，将旧 maindev 历史接为同一提交的另一条父链。验收 APK 继续沿用空间、助手、模板、我的四页及其主线设计。设计原型在仓库内随附，当前处于评审阶段。

## 已实现

- 网页建卡修正顶部与底部系统边距的计算。预览中的「使用此页」可点击，确认后能保存到空间。
- 个人路线支持新建试查、确认查询范围、独立复验和保存模板。空间能选择已验证模板，确认参数后创建并运行。草稿在选择器中不可见，取消确认不建卡。
- 云空间与模板广场使用预设 HTTPS 服务和同一账号会话。普通用户填写账号密码。本轮 APK 使用独立包名，可与设备已有验收包共存。

## 真机通过

- vivo V2359A，Android 16，三键导航。网页卡经过预览、确认、保存到空间、强制停止后冷启动重开。
- 系统时钟路线完成从首次试查到复验、保存模板、创建两张卡。两张卡分别保存结果及时间 `17:11:03` 和 `17:12:22`。第二张由用户拔下 USB 后启动并成功。整机重启后，两张卡和路线模板都恢复。
- 模板广场访问预设 HTTPS 公开目录。云空间与模板广场均能打开同一账号入口。
- 时钟路线使用固定参数。两张卡输入不同参数并分别保留结果，由手机版定向自动化验证。

## 自动化与复现

- Windows 基线 199/210，修正后 210/210（核心 63/63，应用 147/147），Debug Lint 0 错误、53 警告。
- 手机版定向用例 1/1。模板广场与云空间本地服务集成用例 4/4。标准 `assemblePhone` 已通过，构建产物与实机包的 APK 内部文件校验一致。
- Linux CI 记录来自 main 基线提交。仓库自动检查的推送触发分支是 `main`。[Linux CI 基线](https://github.com/Life0423/carddock-android/actions/runs/48138258702)
- Windows JDK 17 环境可执行 `.\gradlew.bat :core:test :app:testDebugUnitTest :app:lintDebug :app:assemblePhone`。需要手工安装时可用 `adb install -r dist/carddock-maindev-vivo.apk`，安装后按「模板 → 新建试查」与「空间 → 建卡」复核时钟路线。
- 上一版 maindev 真机交付可通过原提交追溯。[历史交付说明](https://github.com/Life0423/carddock-android/blob/30c1f26/docs/handoff/MAINDEV.md)

## 等待真实样本

需要两组实际测试账号及可发布的模板样本，才能验收云空间的邀请、只读、编辑、撤权，以及模板广场的真实发布和下载。
