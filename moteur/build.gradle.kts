plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

java {
    targetCompatibility = JavaVersion.VERSION_17
    sourceCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation(project(":simulateur"))
    testImplementation(libs.junit)
    testRuntimeOnly(libs.junit.lanceur)
}

tasks.test {
    useJUnitPlatform()
}
