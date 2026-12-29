plugins {
    `java-library`
}

group = "com.zacmods"
version = providers.gradleProperty("mod_version").get()

repositories {
    mavenCentral()
}

java {
    // Built with whatever JDK runs Gradle (Java 25 for Minecraft 26.4), but kept to Java 21
    // bytecode so the game logic stays usable outside the mod too.
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(21)
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // A bug that stops a game from ever ending should fail its test, not hang the build.
    systemProperty("junit.jupiter.execution.timeout.default", "60s")
    systemProperty("junit.jupiter.execution.timeout.thread.mode.default", "separate_thread")
    testLogging {
        events("passed", "failed", "skipped")
        showExceptions = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
