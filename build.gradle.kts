buildscript {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralMirror" }
        mavenCentral()
    }
    dependencies {
        // Pin transitive build-tool libraries to patched releases (Dependabot alerts).
        classpath("io.netty:netty-buffer:4.1.137.Final")
        classpath("io.netty:netty-codec:4.1.137.Final")
        classpath("io.netty:netty-codec-http:4.1.137.Final")
        classpath("io.netty:netty-codec-http2:4.1.137.Final")
        classpath("io.netty:netty-codec-socks:4.1.137.Final")
        classpath("io.netty:netty-common:4.1.137.Final")
        classpath("io.netty:netty-handler:4.1.137.Final")
        classpath("io.netty:netty-handler-proxy:4.1.137.Final")
        classpath("io.netty:netty-resolver:4.1.137.Final")
        classpath("io.netty:netty-transport:4.1.137.Final")
        classpath("io.netty:netty-transport-native-unix-common:4.1.137.Final")
        classpath("org.bouncycastle:bcprov-jdk18on:1.87")
        classpath("org.bouncycastle:bcpkix-jdk18on:1.87")
        classpath("org.bouncycastle:bcutil-jdk18on:1.87")
        classpath("com.google.guava:guava:33.8.0-jre")
        classpath("com.google.protobuf:protobuf-java:3.25.5")
        classpath("com.google.protobuf:protobuf-java-util:4.37.1")
        classpath("com.google.protobuf:protobuf-kotlin:3.25.5")
        classpath("commons-io:commons-io:2.22.0")
        classpath("org.apache.commons:commons-compress:1.28.0")
        classpath("org.bitbucket.b_c:jose4j:0.9.7")
        classpath("org.jdom:jdom2:2.0.6.1")
    }
}

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
}

// AGP creates internal unified-test-platform configurations in :app whose
// transitive dependencies resolve older copies of these libraries than the
// app/buildscript pins. Force every project configuration onto patched
// releases so builds and dependency-graph submissions never carry both
// vulnerable and fixed versions (Dependabot alerts).
allprojects {
    configurations.configureEach {
        resolutionStrategy {
            force(
                "com.google.guava:guava:33.8.0-jre",
                "com.google.protobuf:protobuf-java:3.25.5",
                "com.google.protobuf:protobuf-java-util:4.37.1",
                "com.google.protobuf:protobuf-kotlin:3.25.5",
                "commons-io:commons-io:2.22.0",
                "io.netty:netty-buffer:4.1.137.Final",
                "io.netty:netty-codec:4.1.137.Final",
                "io.netty:netty-codec-http:4.1.137.Final",
                "io.netty:netty-codec-http2:4.1.137.Final",
                "io.netty:netty-codec-socks:4.1.137.Final",
                "io.netty:netty-common:4.1.137.Final",
                "io.netty:netty-handler:4.1.137.Final",
                "io.netty:netty-handler-proxy:4.1.137.Final",
                "io.netty:netty-resolver:4.1.137.Final",
                "io.netty:netty-transport:4.1.137.Final",
                "io.netty:netty-transport-native-unix-common:4.1.137.Final",
            )
        }
    }
}
