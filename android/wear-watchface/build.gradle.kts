plugins {
    alias(libs.plugins.android.application)
}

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
    namespace = "com.glassous.betterhrbust.watchface"
    compileSdk = 36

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
        applicationId = "com.glassous.betterhrbust.watchface"
        minSdk = 33
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isMinifyEnabled = false
            isShrinkResources = false
        }
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }
}

androidComponents {
    onVariants { variant ->
        val suffix = when (variant.name) {
            "release" -> "-android-watchface"
            "debug" -> "-android-watchface-debug"
            else -> "-android-watchface-${variant.name}"
        }
        variant.outputs.forEach { output ->
            output.outputFileName.set("BetterHRBUST-$appVersionName$suffix.apk")
        }
    }
}
