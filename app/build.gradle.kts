plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val phoneEnabled = providers.gradleProperty("carddockPhone").orNull == "true"
// 广场和云空间共用开发侧配置的入口；本机联调可单独覆盖 debug 包。
val cloudEndpoint = providers.gradleProperty("carddockCloudEndpoint").orElse("https://8.140.236.38")

android {
    namespace = "com.life0423.carddock"
    compileSdk = if (phoneEnabled) 36 else 35

    defaultConfig {
        applicationId = "com.life0423.carddock"
        minSdk = if (phoneEnabled) 30 else 26
        targetSdk = 35
        versionCode = 39
        versionName = "0.2.1-integrated"
        resValue("string", "carddock_cloud_endpoint", cloudEndpoint.get())
    }

    val engine = if (phoneEnabled) "phone" else "basic"
    sourceSets.getByName("main").java.srcDir("src/$engine/kotlin")
    sourceSets.getByName("test").resources.srcDir("src/${engine}Test/resources")
    if (phoneEnabled) {
        sourceSets.getByName("test").java.srcDir("src/phoneTest/kotlin")
        sourceSets.getByName("main").manifest.srcFile("src/phone/AndroidManifest.xml")
        packaging { jniLibs { useLegacyPackaging = true } }
        androidResources { noCompress += "xz" }
    }

    buildTypes {
        debug {
            // Keep the demo installation separate from a future production app.
            applicationIdSuffix = ".prototype"
            resValue("string", "carddock_cloud_endpoint",
                providers.gradleProperty("carddockDebugCloudEndpoint").orElse(cloudEndpoint).get())
        }
        release {
            isMinifyEnabled = false
        }
        // 现场包采用正式版的界面和网络配置，沿用验收包签名及数据目录。
        create("field") {
            initWith(getByName("release"))
            applicationIdSuffix = providers.gradleProperty("carddockFieldSuffix").orElse(".prototype").get()
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    // 日常包的应用画面来自内嵌设备助手，基础包保留来源应用入口。
    val dailyCover = if (phoneEnabled) "dailyPhone" else "dailyBasic"
    listOf("release", "field").forEach { type ->
        sourceSets.getByName(type).java.srcDir("src/$dailyCover/kotlin")
    }
    if (phoneEnabled) listOf("testRelease", "testField").forEach { type ->
        sourceSets.maybeCreate(type).java.srcDir("src/dailyPhoneTest/kotlin")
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
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":core"))
    if (phoneEnabled) {
        implementation("com.wangzan101.mika:embedded:0.1.38")
    }
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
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
