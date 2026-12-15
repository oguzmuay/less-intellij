plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
}

group = "dev.less"
version = providers.gradleProperty("pluginVersion").getOrElse("0.1.0")

val ideaHome: String? by rootProject.extra

repositories {
    mavenCentral()
    // iforge-core comes from ../iforge via `mvnw install` (scripts/install.sh runs it).
    mavenLocal { content { includeGroup("dev.iforge") } }
    intellijPlatform { defaultRepositories() }
}

dependencies {
    // Resolved from mavenLocal (see repositories); bundled into the plugin's lib/ without its dependencies:
    // kotlin-stdlib, kotlinx-coroutines, kotlinx-serialization-json and snakeyaml-engine are on the IDE's classpath.
    implementation("dev.iforge:iforge-core:0.1.0") { isTransitive = false }
    // Plain JUnit tests run without the IDE, so they get iforge-core's real dependencies.
    testImplementation("dev.iforge:iforge-core:0.1.0")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5:2.4.21")
    testImplementation("com.google.code.gson:gson:2.13.1")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.13.4")
    intellijPlatform {
        // Local IDE when installed, otherwise download it (CI).
        if (ideaHome != null) local(ideaHome!!) else intellijIdea(providers.gradleProperty("ideaVersion").getOrElse("2026.3"))
        // All optional at runtime (see plugin.xml): preview, annotator, MCP tools.
        bundledPlugin("com.intellij.modules.jcef")
        bundledPlugin("org.jetbrains.plugins.yaml")
        bundledPlugin("com.intellij.mcpServer")
    }
}

kotlin { jvmToolchain(25) }

intellijPlatform {
    pluginConfiguration {
        id = "dev.less.iforge"
        name = "iForge"
        version = project.version.toString()
        ideaVersion { sinceBuild = "263" }
    }
}

tasks.test { useJUnitPlatform() }

// Rebuilds forge-hammer's embed bundle in ../iflow and copies it to src/main/resources/iforge (the copy is committed).
tasks.register<Exec>("syncForgeHammer") {
    group = "iforge"
    description = "Build forge-hammer's embed bundle and copy it into the plugin resources"
    commandLine("./scripts/sync-forge-hammer.sh")
}
