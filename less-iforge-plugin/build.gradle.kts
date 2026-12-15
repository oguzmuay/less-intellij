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
    // Resolved from mavenLocal (see repositories); bundled into the plugin's lib/.
    // The IDE ships the Kotlin stdlib, so it is not bundled.
    implementation("dev.iforge:iforge-core:0.1.0") { exclude(group = "org.jetbrains.kotlin") }
    intellijPlatform {
        // Local IDE when installed, otherwise download it (CI).
        if (ideaHome != null) local(ideaHome!!) else intellijIdea(providers.gradleProperty("ideaVersion").getOrElse("2026.3"))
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
