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
rootProject.name = "lds-companion"
include(":app")
// Copies from LazyDroidSMS. See CONTRIBUTING.md.
include(":backup")
include(":updater")
include(":design")
