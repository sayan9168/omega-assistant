// Settings for the Omega project.
// Repositories live here (FAIL_ON_PROJECT_REPOS) so every module resolves
// dependencies from the same predictable sources. No machine-specific config.

pluginManagement {
    repositories {
        google()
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

rootProject.name = "Omega"
include(":app")
