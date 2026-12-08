# Android 保存的界面状态会引用应用和 Compose 的类名，升级时保留这些名称。
-dontobfuscate
# 待恢复的云页面使用 Java 默认序列化，成员签名参与计算 serialVersionUID。
-keep class com.life0423.carddock.ui.PendingCloudPage { *; }
