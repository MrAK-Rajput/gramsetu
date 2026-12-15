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
        google()
        mavenCentral()
    }
}

rootProject.name = "GramSetu"
include(":app")
include(":core:domain")
include(":core:ui")
include(":core:data")
include(":core:ai")
include(":feature:onboarding")
include(":feature:hub")
include(":feature:grievance")
include(":feature:assistant")
include(":feature:field")
