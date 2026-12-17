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

rootProject.name = "Kleurenwiezen"
include(":platform")
project(":platform").projectDir = file("../cardbot-framework/platform")
include(":kw", ":kw-desktop")
if (providers.gradleProperty("manille.skipAndroidApp").orNull != "true") include(":kw-app")
