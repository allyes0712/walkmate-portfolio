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
        google()
        mavenCentral()
        flatDir { dirs("modules/ai-engine/libs") }
        maven { url = uri("https://devrepo.kakao.com/nexus/repository/kakaomap-releases/") }
    }
}

rootProject.name = "chatAgent"
include(":app")
include(":ai-engine")
include(":colorfind")
include(":music")
include(":rendering3d")
project(":ai-engine").projectDir = file("modules/ai-engine")
project(":colorfind").projectDir = file("modules/colorfind")
project(":music").projectDir = file("modules/music")
project(":rendering3d").projectDir = file("modules/rendering3d")
