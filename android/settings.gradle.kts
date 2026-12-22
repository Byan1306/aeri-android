pluginManagement {
    repositories {
        google()
        // Shared Actions runners sometimes hit Maven Central's per-IP limit.
        if (System.getenv("GITHUB_ACTIONS") == "true")
            maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        if (System.getenv("GITHUB_ACTIONS") == "true")
            maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "AeriMobile"
include(":app")
