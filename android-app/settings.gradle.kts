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

rootProject.name = "UltimateDevStudio"

// Phase 1 active module
include(":app")

// Planned modules (uncommented as each phase creates its build.gradle.kts):
// Phase 2:
// include(":core:common", ":core:database", ":core:security")
// include(":feature:dashboard", ":feature:importer", ":feature:editor")
// Phase 3:
// include(":feature:designer")
// Phase 4:
// include(":core:network", ":feature:builder")
// Phase 5:
// include(":feature:ai")
// Phase 6:
// include(":feature:git")
