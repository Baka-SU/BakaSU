@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.lsplugin.apksign)
    alias(libs.plugins.aboutLibraries)
    id("kotlin-parcelize")
}

apksign {
    storeFileProperty = "KEYSTORE_FILE"
    storePasswordProperty = "KEYSTORE_PASSWORD"
    keyAliasProperty = "KEY_ALIAS"
    keyPasswordProperty = "KEY_PASSWORD"
}

baselineProfile {
    mergeIntoMain = true
    saveInSrc = true
    automaticGenerationDuringBuild = false
}

aboutLibraries {
    library {
        duplicationMode = com.mikepenz.aboutlibraries.plugin.DuplicateMode.MERGE
        duplicationRule = com.mikepenz.aboutlibraries.plugin.DuplicateRule.SIMPLE
    }
}

android {
    compileSdk {
        version = release(rootProject.extra["androidCompileSdkVersion"] as Int) {
            minorApiLevel = rootProject.extra["androidCompileSdkMinorVersion"] as Int
        }
    }
    buildTypes.named("debug") { applicationIdSuffix = ".debug" }
    buildTypes.named("release") { proguardFiles("proguard-rules.pro") }
}

dependencies {
    implementation(project(":common"))
    lintChecks(project(":lint-rules"))
    implementation(libs.koin.android)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.androidx.compose.material3)
    implementation(libs.material.kolor)
    implementation(libs.monet.compat)
    implementation(libs.material.components)
    implementation(libs.androidx.palette.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.runtime.tracing)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.aboutlibraries.core)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.accompanist.drawablepainter)
    debugImplementation(libs.androidx.compose.ui.tooling)
    baselineProfile(project(":baselineprofile:mobile"))
    implementation(libs.miuix.blur)
    implementation(libs.miuix.material)
    implementation(libs.miuix.nav)
    implementation(libs.ucrop)
    implementation(libs.capsule)
    implementation(libs.aboutlibraries.compose.m3)
}
