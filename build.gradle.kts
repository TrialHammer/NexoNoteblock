plugins { java }

group = "ink.ziip.hammer"
version = "1.0.0"

repositories {
    for (root in listOf("/servers/test/libraries", "/servers/innova/libraries",
            "${System.getProperty("user.home")}/.m2/repository")) {
        val dir = file(root)
        if (dir.isDirectory) {
            maven {
                url = dir.toURI()
                metadataSources { artifact() }
            }
        }
    }
    maven("https://maven.aliyun.com/repository/public/")
    maven("https://repo.papermc.io/repository/maven-public/") {
        content { includeGroup("io.papermc.paper") }
    }
    mavenCentral()
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(25))
configurations.configureEach {
    if (isCanBeResolved) attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}
tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
    options.compilerArgs.add("-parameters")
}

val provided by configurations.creating {
    isCanBeResolved = false
    isCanBeConsumed = false
    isTransitive = false
}
configurations.compileOnly { extendsFrom(provided) }
configurations.testImplementation { extendsFrom(provided) }

val paperVersion = providers.gradleProperty("paperVersion").getOrElse("26.3.build.259-stable")
val adventureVersion = if (paperVersion.startsWith("1.21.")) "4.26.1" else "5.2.0"
val localLibs = fileTree("libs") { include("*.jar") }
val fallbackNexoJar = file("/servers/innova/plugins/nexo-1.30.jar")

dependencies {
    provided("io.papermc.paper:paper-api:$paperVersion") { isTransitive = false }
    provided("net.kyori:adventure-api:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-key:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-legacy:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-gson:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-json:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-commons:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-serializer-plain:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-minimessage:$adventureVersion") { isTransitive = false }
    provided("net.kyori:adventure-text-logger-slf4j:$adventureVersion") { isTransitive = false }
    provided("net.kyori:option:1.1.0") { isTransitive = false }
    provided("net.kyori:examination-api:1.3.0") { isTransitive = false }
    provided("net.kyori:examination-string:1.3.0") { isTransitive = false }
    provided("com.mojang:brigadier:1.3.11") { isTransitive = false }
    provided("org.jetbrains:annotations:26.1.0") { isTransitive = false }
    provided("org.jspecify:jspecify:1.0.1") { isTransitive = false }
    provided("com.google.guava:guava:33.6.0-jre") { isTransitive = false }
    provided("net.md-5:bungeecord-chat:1.21-R0.2-deprecated+build.21") { isTransitive = false }
    provided("org.yaml:snakeyaml:2.6") { isTransitive = false }
    provided("org.slf4j:slf4j-api:2.0.20") { isTransitive = false }
    provided("org.apache.logging.log4j:log4j-api:2.26.1") { isTransitive = false }
    provided("com.google.code.gson:gson:2.15.0") { isTransitive = false }
    provided("org.joml:joml:1.10.8") { isTransitive = false }
    provided("it.unimi.dsi:fastutil:8.5.18") { isTransitive = false }

    if (!localLibs.isEmpty) {
        provided(localLibs)
    } else if (fallbackNexoJar.isFile) {
        provided(files(fallbackNexoJar))
    }

    testImplementation("org.junit.jupiter:junit-jupiter-api:5.13.4")
    testImplementation("org.junit.jupiter:junit-jupiter-params:5.13.4")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-commons:1.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-engine:1.13.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.13.4")
    testImplementation("org.opentest4j:opentest4j:1.3.0")
    testImplementation("org.apiguardian:apiguardian-api:1.1.0")
    testImplementation("org.mockito:mockito-core:5.24.0")
    testImplementation("net.bytebuddy:byte-buddy:1.18.8")
    testRuntimeOnly("net.bytebuddy:byte-buddy-agent:1.17.7")
    testRuntimeOnly("org.objenesis:objenesis:3.3")
}

val mockitoAgent by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies { mockitoAgent("org.mockito:mockito-core:5.24.0") }

tasks.test {
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    doFirst { jvmArgs("-javaagent:${mockitoAgent.singleFile}") }
}

val paperLine = paperVersion.substringBefore(".build.").substringBefore("-R")
val release = "${project.version}-$paperLine"

tasks.processResources {
    inputs.property("release", release)
    filesMatching("plugin.yml") { expand("release" to release) }
}

tasks.jar {
    archiveVersion.set(release)
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}
