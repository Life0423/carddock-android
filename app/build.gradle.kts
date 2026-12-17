import java.net.URI
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val phoneEnabled = providers.gradleProperty("carddockPhone").orNull == "true"

// 账号、共享空间、模板广场使用同一套服务。留空时只提供本机功能，不能让用户代填。
// 内测渠道只在显式构建内测包时启用，地址和渠道标记成对读取，避免发给其他服务。
val preview = if (providers.gradleProperty("carddockPreview").orNull == "true") {
    require(phoneEnabled && !providers.gradleProperty("carddockServiceUrl").isPresent)
    val settings = rootProject.layout.projectDirectory.file(".env.carddock-beta")
    Properties().apply { providers.fileContents(settings).asText.get().reader().use { load(it) } }
} else null
val serviceUrl = (preview?.getProperty("CARDDOCK_SERVICE_URL") ?: providers.gradleProperty("carddockServiceUrl").orNull)
    ?.trim()?.trimEnd('/')
    ?.takeIf { it.isNotEmpty() }?.let { raw ->
        val uri = try { URI(raw) } catch (_: java.net.URISyntaxException) {
            throw GradleException("carddockServiceUrl 格式无效")
        }
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.query == null && uri.fragment == null && !uri.rawAuthority.endsWith(':') &&
            (uri.port == -1 || uri.port in 1..65535)) {
            "carddockServiceUrl 仅接受不含凭据、查询参数或片段的 HTTPS 地址"
        }
        require(preview == null || uri.rawPath == "/carddock") { "内测服务必须使用独立的 /carddock 路径" }
        uri.toASCIIString()
    }.orEmpty()

android {
    namespace = "com.life0423.carddock"
    compileSdk = if (phoneEnabled) 36 else 35

    defaultConfig {
        applicationId = "com.life0423.carddock"
        minSdk = if (phoneEnabled) 30 else 26
        targetSdk = 35
        versionCode = 17
        versionName = "0.1.16"
        buildConfigField("String", "SERVICE_URL", if (preview == null) "\"$serviceUrl\"" else "\"\"")
        buildConfigField("String", "PREVIEW_CHANNEL", "\"\"")
    }

    buildTypes {
        debug {
            // Keep the demo installation separate from a future production app.
            val suffix = providers.gradleProperty("carddockDebugSuffix").orElse(".prototype").get()
            val localPort = providers.gradleProperty("carddockDebugServicePort").orNull
            applicationIdSuffix = if (localPort == null) suffix else "$suffix.local"
            // 开发联调通过 adb reverse 访问本机，只覆盖 Debug，手机体验包和 Release 不继承。
            localPort?.let { port ->
                require(port.toIntOrNull() in 1..65535) { "carddockDebugServicePort 应为有效端口" }
                buildConfigField("String", "SERVICE_URL", "\"http://127.0.0.1:${port.toInt()}\"")
            }
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    if (phoneEnabled) {
        // 手机版沿用 main 精修界面与调试签名，可用独立包名与旧版并存。
        buildTypes.create("phone") {
            initWith(buildTypes.getByName("release"))
            isMinifyEnabled = false
            applicationIdSuffix = providers.gradleProperty("carddockPhoneSuffix").orElse(".merged").get()
            if (preview != null) {
                val channel = preview.getProperty("CARDDOCK_PREVIEW").orEmpty()
                require(serviceUrl.isNotEmpty() && channel.matches(Regex("[a-f0-9]{32}"))) { "内测配置不完整" }
                buildConfigField("String", "SERVICE_URL", "\"$serviceUrl\"")
                buildConfigField("String", "PREVIEW_CHANNEL", "\"$channel\"")
            }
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
        buildConfig = true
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
    implementation(libs.androidx.palette)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.window:window:1.4.0")
    implementation("androidx.webkit:webkit:1.12.1")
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
