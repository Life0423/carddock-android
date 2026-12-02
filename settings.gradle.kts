pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "CardDock"
include(":app", ":core")

// 手机增强包复用 dev 的同 APK 运行时；基础包保持 Android 8 起的安装路径。
if (providers.gradleProperty("carddockPhone").orNull == "true") {
    includeBuild("experiments/mika-android") {
        dependencySubstitution {
            substitute(module("com.wangzan101.mika:embedded")).using(project(":embedded"))
        }
    }
}
