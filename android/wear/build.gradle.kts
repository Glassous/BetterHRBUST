plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

// 与手机端保持完全一致的版本号，便于分发与 Wearable Data Layer 配对
val appVersionCode = 18
val appVersionName = "2.4.0"

val releaseKeystorePath = System.getenv("ANDROID_KEYSTORE_PATH") ?: findProperty("androidKeystorePath") as String?
val releaseKeystorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD") ?: findProperty("androidKeystorePassword") as String?
val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS") ?: findProperty("androidKeyAlias") as String?
val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD") ?: findProperty("androidKeyPassword") as String?
val releaseKeystoreFile = releaseKeystorePath?.let { file(it) }?.takeIf { it.exists() }
val hasReleaseSigning = releaseKeystoreFile != null && releaseKeystorePassword != null &&
    releaseKeyAlias != null && releaseKeyPassword != null

android {
    namespace = "com.glassous.betterhrbust.wear"
    compileSdk = 37
    compileSdkMinor = 2

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseKeystoreFile
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    defaultConfig {
        // 必须与手机端 :app 的 applicationId 严格一致
        applicationId = "com.glassous.betterhrbust"
        minSdk = 30
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    buildTypes {
        debug {
            // 与手机端 :app debug 包名后缀保持一致，支持 Wearable Data Layer 同签名调试
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
            isShrinkResources = false
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }

    buildFeatures {
        compose = true
    }
}

androidComponents {
    onVariants { variant ->
        val suffix = when (variant.name) {
            "release" -> "-android-wear"
            "debug" -> "-android-wear-debug"
            else -> "-android-wear-${variant.name}"
        }
        variant.outputs.forEach { output ->
            output.outputFileName.set("BetterHRBUST-$appVersionName$suffix.apk")
        }
    }
}

dependencies {
    implementation(project(":wear-contract"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // Compose for Wear OS
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material3)

    // Wearable Data Layer
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.guava)

    // Tiles & ProtoLayout
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.tiles.material)
    implementation(libs.androidx.wear.protolayout)
    implementation(libs.androidx.wear.protolayout.material)
    implementation(libs.androidx.wear.protolayout.expression)

    // WatchFace Complications（供 WFF 专属表盘与系统表盘读取）
    implementation(libs.androidx.wear.watchface.complications.data.source.ktx)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // Testing
    testImplementation(libs.junit)
}
