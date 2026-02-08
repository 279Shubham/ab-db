plugins {
    kotlin("jvm") version "1.6.21"
    application
    `java-library`
    `maven-publish`
}

group = "com.abdb"
version = "1.0.0"

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    kotlinOptions {
        jvmTarget = "11"
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation("p6spy:p6spy:3.9.1")
    implementation("net.bytebuddy:byte-buddy:1.12.22")
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("com.h2database:h2:2.2.224")
}

application {
    mainClass.set("com.abdb.agent.MainKt")
}

val libsDir = layout.buildDirectory.dir("libs")

// Standard JAR
tasks.jar {
    archiveBaseName.set("sql-profiler-agent")
    destinationDirectory.set(libsDir)
    manifest {
        attributes(
            "Premain-Class" to "com.abdb.agent.MyDbAgent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true"
        )
    }
}

// Fat JAR assembly task
val fatJar = tasks.register<Jar>("fatJar") {
    group = "build"
    description = "Creates a fat JAR with all dependencies"

    archiveBaseName.set("sql-profiler-agent")
    archiveClassifier.set("all")
    destinationDirectory.set(libsDir)

    manifest {
        attributes(
            "Premain-Class" to "com.abdb.agent.MyDbAgent",
            "Agent-Class" to "com.abdb.agent.MyDbAgent",
            "Can-Redefine-Classes" to "true",
            "Can-Retransform-Classes" to "true",
            "Implementation-Title" to project.name,
            "Implementation-Version" to project.version
        )
    }

    from(sourceSets["main"].output)
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) })

    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

// Make build depend on fat JAR
tasks.build {
    dependsOn(fatJar)
}

publishing {
    publications {
        create<MavenPublication>("mavenJava") {
            artifactId = "sql-profiler-agent"

            // Publish the fat JAR as the main artifact
            artifact(fatJar) {
                classifier = null
            }

            pom {
                name.set("SQL Profiler Agent")
                description.set("A Java agent for SQL profiling and monitoring")
                url.set("https://github.com/abdb/sql-profiler-agent")

                licenses {
                    license {
                        name.set("The Apache License, Version 2.0")
                        url.set("http://www.apache.org/licenses/LICENSE-2.0.txt")
                    }
                }
            }
        }
    }

    repositories {
        mavenLocal()
    }
}

