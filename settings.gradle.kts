// Kotlin 2.4 metadata requires a newer shrinker than AGP 8.7 bundles.
pluginManagement {
    buildscript {
        repositories {
            google()
            // Google's Maven Central mirror avoids shared-runner HTTP 429s from repo.maven.apache.org.
            maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
            mavenCentral()
        }
        dependencies { classpath("com.android.tools:r8:9.2.41") }
    }

    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
}

rootProject.name = "Orbit-Drive"
include(":app")
