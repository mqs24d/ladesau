pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "ladesau"

// Reihenfolge = Schichten von innen nach außen. Wer wen kennen darf: ARCHITEKTUR.md
include(":domain")
include(":source-ocpdb")
include(":source-tariffs")
include(":presentation")
include(":ui-map")
include(":ui-phone")
include(":ui-car")
include(":app")
