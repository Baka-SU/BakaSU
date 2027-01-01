@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.agp.library)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    id("kotlin-parcelize")
}

val baseCFlags = listOf(
    "-Wall", "-Qunused-arguments", "-fvisibility=hidden", "-fvisibility-inlines-hidden",
    "-fno-exceptions", "-fno-stack-protector", "-fomit-frame-pointer",
    "-Wno-builtin-macro-redefined", "-Wno-unused-value", "-D__FILE__=__FILE_NAME__",
)
val baseCppFlags = baseCFlags + "-fno-rtti"

android {
    namespace = "org.bakasu.bakasu"
    compileSdk {
        version = release(rootProject.extra["androidCompileSdkVersion"] as Int) {
            minorApiLevel = rootProject.extra["androidCompileSdkMinorVersion"] as Int
        }
    }
    ndkVersion = rootProject.extra["androidCompileNdkVersion"] as String
    buildToolsVersion = rootProject.extra["androidBuildToolsVersion"] as String

    defaultConfig {
        minSdk = rootProject.extra["androidMinSdkVersion"] as Int
        buildConfigField("String", "APPLICATION_ID", "\"${rootProject.extra["managerPackageName"]}\"")
        buildConfigField("String", "VERSION_NAME", "\"${rootProject.extra["managerVersionName"]}\"")
        buildConfigField("int", "VERSION_CODE", rootProject.extra["managerVersionCode"].toString())
        buildConfigField("boolean", "IS_PR_BUILD", rootProject.extra["isPrBuild"].toString())
        val githubActionsClientId = (findProperty("BAKASU_GITHUB_CLIENT_ID") as? String)?.trim() ?: "Iv23liCxteNylxmofflm"
        buildConfigField(
            "String",
            "GITHUB_ACTIONS_CLIENT_ID",
            "\"${githubActionsClientId.replace("\\", "\\\\").replace("\"", "\\\"")}\"",
        )
        resValue("string", "app_name", rootProject.extra["managerName"] as String)
        consumerProguardFiles("consumer-rules.pro")
        externalNativeBuild {
            cmake {
                arguments += listOf(
                    "-DANDROID_STL=none",
                    "-DZSTD_VERSION=${libs.versions.zstd.get()}",
                )
                cFlags += baseCFlags + "-std=c2x"
                cppFlags += baseCppFlags + "-std=c++2b"
            }
        }
        ndk { abiFilters += listOf("arm64-v8a", "x86_64", "armeabi-v7a", "riscv64") }
    }

    buildTypes {
        debug {
            externalNativeBuild {
                cmake {
                    arguments += listOf("-DCMAKE_CXX_FLAGS_DEBUG=-Og", "-DCMAKE_C_FLAGS_DEBUG=-Og")
                }
            }
        }
        release {
            externalNativeBuild {
                cmake {
                    arguments += "-DCMAKE_BUILD_TYPE=Release"

                    val releaseFlags = listOf(
                        "-flto",
                        "-ffunction-sections",
                        "-fdata-sections",
                        "-Wl,--gc-sections",
                        "-fno-unwind-tables",
                        "-fno-asynchronous-unwind-tables",
                        "-Wl,--exclude-libs,ALL",
                    )
                    val configFlags = listOf("-Oz", "-DNDEBUG").joinToString(" ")

                    cppFlags += releaseFlags
                    cFlags += releaseFlags

                    arguments += listOf(
                        "-DCMAKE_CXX_FLAGS_RELEASE=$configFlags",
                        "-DCMAKE_C_FLAGS_RELEASE=$configFlags",
                        "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,--icf=all -s -Wl,--hash-style=sysv -Wl,-z,norelro",
                    )
                }
            }
        }
    }

    buildFeatures {
        aidl = true
        buildConfig = true
        resValues = true
        compose = true
        prefab = true
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    compileOptions {
        sourceCompatibility = rootProject.extra["androidSourceCompatibility"] as JavaVersion
        targetCompatibility = rootProject.extra["androidTargetCompatibility"] as JavaVersion
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    lintChecks(project(":lint-rules"))
    api(platform(libs.koin.bom))
    api(libs.koin.core)
    implementation(libs.koin.android)
    implementation(libs.koin.compose)

    api(platform(libs.androidx.compose.bom))
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.core.splashscreen)
    api(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.runtime.compose)
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.gson)
    implementation(libs.commons.compress)
    implementation(libs.xz)
    api(libs.okhttp)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.datastore.preferences)
    api(libs.com.github.topjohnwu.libsu.core)
    implementation(libs.com.github.topjohnwu.libsu.service)
    implementation(libs.com.github.topjohnwu.libsu.io)
    api(libs.material.color.utilities)
    implementation(libs.dev.rikka.rikkax.parcelablelist)
    api(libs.io.coil.kt.coil.compose)
    implementation(libs.me.zhanghai.android.appiconloader)
    implementation(libs.me.zhanghai.android.appiconloader.coil)
    implementation(libs.org.lsposed.hiddenapibypass)
    implementation(libs.commonmark)
    implementation(libs.commonmark.ext.gfm.tables)
    implementation(libs.commonmark.ext.gfm.strikethrough)
    implementation(libs.commonmark.ext.autolink)
    implementation(libs.commonmark.ext.task.list.items)
    implementation(libs.syntaxmp.tokenizer)
    implementation(libs.jsoup)
    implementation(libs.androidsvg)
    implementation(libs.androidx.webkit)
    implementation(libs.lsposed.cxx)
}
