plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val phoneEnabled = providers.gradleProperty("carddockPhone").orNull == "true"
val cloudEndpoint = providers.gradleProperty("carddockCloudEndpoint").orElse("https://8.140.236.38")

android {
    namespace = "com.life0423.carddock"
    compileSdk = if (phoneEnabled) 36 else 35

    defaultConfig {
        applicationId = "com.life0423.carddock"
        minSdk = if (phoneEnabled) 30 else 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.3-prototype"
        resValue("string", "carddock_cloud_endpoint", cloudEndpoint.get())
    }

    buildTypes {
        debug {
            // Keep the demo installation separate from a future production app.
            applicationIdSuffix = providers.gradleProperty("carddockDebugSuffix").orElse(".prototype").get()
            resValue("string", "carddock_cloud_endpoint",
                providers.gradleProperty("carddockDebugCloudEndpoint").orElse(cloudEndpoint).get())
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    if (phoneEnabled) {
        // 额外的验收构建沿用 main 的常规界面与调试签名，可用独立包名与旧版并存。
        buildTypes.create("phone") {
            initWith(buildTypes.getByName("release"))
            isMinifyEnabled = false
            applicationIdSuffix = providers.gradleProperty("carddockPhoneSuffix").orElse(".prototype").get()
            versionNameSuffix = "-routes"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
        sourceSets.getByName("phone").java.srcDir("src/release/kotlin")
        packaging { jniLibs { useLegacyPackaging = true } }
        androidResources { noCompress += "xz" }
    }
    listOf("debug", "release").forEach { variant ->
        sourceSets.getByName(variant).java.srcDir("src/basic/kotlin")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        aidl = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // 共享 Android 用例使用与本次构建清单兼容的 SDK，基础构建继续在 API 28 上验证。
    sourceSets.getByName("test").resources.srcDir(if (phoneEnabled) "src/testSdk35/resources" else "src/testSdk28/resources")

    // 基础版主入口测试使用基础 Application，Debug 与 Release 共享同一组用例。
    listOf("testDebug", "testRelease").forEach { variant ->
        sourceSets.getByName(variant).java.srcDir("src/testBasic/kotlin")
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    if (phoneEnabled) add("phoneImplementation", "com.wangzan101.mika:embedded:0.1.38")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.window:window:1.4.0")
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons.core)
    testImplementation(testFixtures(project(":core")))
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test)
}
