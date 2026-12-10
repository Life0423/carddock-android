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

// 手机版沿用 maindev 的本机运行时，主线基础构建继续支持 Android 8。
if (providers.gradleProperty("carddockPhone").orNull == "true") {
    includeBuild("experiments/mika-android") {
        dependencySubstitution {
            substitute(module("com.wangzan101.mika:embedded")).using(project(":embedded"))
        }
    }
}
