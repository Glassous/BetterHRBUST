pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // GlesCompose（com.glassous:gles-ui）通过本地 Maven 仓库引入：
        // 先在 GlesCompose 工程执行 .\gradlew.bat :gles-ui:publishReleasePublicationToMavenLocal
        mavenLocal()
        google()
        mavenCentral()
    }
}

rootProject.name = "BetterHRBUST"
include(":app")
include(":wear-contract")
include(":wear")
include(":wear-watchface")
