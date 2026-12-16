@file:Suppress("UnstableApiUsage")

import cc.star0.wear.lib.cnwearoverlay.gradle.CnWearOverlayPlugin.ExtractRuntimeJars
import cc.star0.wear.lib.cnwearoverlay.gradle.asm.CnWearOverlayClassVisitorFactory
import com.android.build.api.instrumentation.InstrumentationScope

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.lsplugin.apksign)
    alias(libs.plugins.aboutLibraries)
    alias(libs.plugins.cnwearoverlay) apply false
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
    bundle {
        language { enableSplit = false }
    }
    compileSdk {
        version = release(rootProject.extra["androidCompileSdkVersion"] as Int) {
            minorApiLevel = rootProject.extra["androidCompileSdkMinorVersion"] as Int
        }
    }
}

// Scope overlay runtime and instrumentation to this application.
val wearOverlayRuntime = tasks.register<ExtractRuntimeJars>("extractWearOverlayRuntime") {
    outputDir.set(layout.buildDirectory.dir("cnwearoverlay/wear"))
    resources.set(listOf("/cnwearoverlay-runtime.jar", "/cnwearoverlay-stub.jar"))
}

androidComponents {
    onVariants { variant ->
        variant.instrumentation.transformClassesWith(
            CnWearOverlayClassVisitorFactory::class.java,
            InstrumentationScope.ALL,
        ) { parameters ->
            parameters.enabled.set(true)
            parameters.patchHapticsKt.set(true)
            parameters.injectHasWearSdk.set(true)
            parameters.remapXiaomiConstants.set(true)
            parameters.patchDynamicColor.set(false)
            parameters.patchAmbientMode.set(false)
        }
    }
}

dependencies {
    implementation(project(":common"))
    lintChecks(project(":lint-rules"))
    implementation(libs.koin.android)
    implementation(libs.koin.compose.viewmodel)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.runtime.tracing)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.aboutlibraries.core)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.accompanist.drawablepainter)
    baselineProfile(project(":baselineprofile:wear"))
    implementation(libs.com.github.topjohnwu.libsu.io)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(files(wearOverlayRuntime.map { it.outputDir.file("cnwearoverlay-runtime.jar") }).builtBy(wearOverlayRuntime))
    implementation(files(wearOverlayRuntime.map { it.outputDir.file("cnwearoverlay-stub.jar") }).builtBy(wearOverlayRuntime))
}
