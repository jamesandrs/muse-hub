pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("""com\.android.*""")
                includeGroupByRegex("""com\.google.*""")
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

rootProject.name = "MuseHub"

include(
    ":app",
    ":core:common",
    ":core:database",
    ":core:security",
    ":core:ui",
    ":core:network-vpn",
    ":core:webview-engine",
    ":core:automation",
    ":core:backup",
    ":feature:hub",
    ":feature:workspace",
    ":feature:queue",
    ":feature:network",
    ":feature:spoof",
    ":feature:vault",
    ":feature:more",
)
