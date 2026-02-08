pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
    plugins {
        id("org.jetbrains.kotlin.jvm") version "1.6.21"
    }
}

rootProject.name = "ab-db"

include(":plugin")
include(":sql-profiler-agent")

project(":plugin").projectDir = file("plugin")
project(":sql-profiler-agent").projectDir = file("sql-profiler-agent")
