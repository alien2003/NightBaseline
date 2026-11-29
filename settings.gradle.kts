pluginManagement {
    // ADR 0012: the Gradle plugin portal first (it serves every plugin marker, the Kotlin and Android ones included,
    // and redirects to Maven Central for artifacts published there), then Google for the Android Gradle plugin only,
    // then Maven Central directly. A plugin is looked up in each repository in this order.
    repositories {
        gradlePluginPortal()
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "NightBaseline"

include(":app")
include(":core-algo")
include(":algo-cli")
include(":data-local")
include(":data-hc")
include(":work")

// Debug-only dataset exporter (never shipped): reads Health Connect, writes JSONL into its private files dir.
include(":hc-exporter")
project(":hc-exporter").projectDir = file("tools/hc-exporter")

// Debug-only synthetic Health Connect seeder for emulators (never shipped): writes SyntheticNights as its own source.
include(":hc-seeder")
project(":hc-seeder").projectDir = file("tools/hc-seeder")
