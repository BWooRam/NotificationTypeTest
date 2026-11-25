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
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // FCM v2 (AndroidConfigV2) EAP SDK - 로컬 Maven 저장소 (공개 Maven 미배포)
        maven { url = uri("${rootDir}/m2repository") }
        google()
        mavenCentral()
    }
}

rootProject.name = "NotificationTest"
include(":app")
 