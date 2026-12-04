// The Android build: the pvc library and its sample app.
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
}

rootProject.name = "pvc-android"

include(":pvc")
project(":pvc").projectDir = file("library")
include(":demo")
project(":demo").projectDir = file("demo")
