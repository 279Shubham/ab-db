pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "ab-db"

include(":plugin")

project(":plugin").projectDir = file("plugin")
