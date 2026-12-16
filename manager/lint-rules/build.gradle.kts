plugins {
    id("org.jetbrains.kotlin.jvm")
    `java-library`
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(libs.lint.api)
}

tasks.jar {
    manifest {
        attributes("Lint-Registry-v2" to "org.bakasu.bakasu.lint.BakaSuIssueRegistry")
    }
}
