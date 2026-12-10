@file:OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)

import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    // `@Serializable` documents live in this module (media download queue + profile
    // extras); without the compiler plugin they have no serializer at runtime.
    alias(libs.plugins.kotlinxSerialization)
    // Applied so the Kover merging host (:core-data) can merge this module's JVM
    // coverage into the aggregate report (Kover 0.9.x requires the plugin on every
    // merged project). This module is an application/consumer module: it has no
    // Kover verify rules of its own, the gate lives in :core-data.
    alias(libs.plugins.kover)
}

kotlin {
    android {
        namespace = "ai.saniou.thread.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        androidResources.enable = true
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

//    js {
//        browser()
//        binaries.executable()
//    }

//    @OptIn(ExperimentalWasmDsl::class)
//    wasmJs {
//        browser()
//        binaries.executable()
//    }

    sourceSets {
        sourceSets.all {
            languageSettings.optIn("kotlin.time.ExperimentalTime")
            languageSettings.optIn("androidx.paging.ExperimentalPagingApi")
        }
        commonMain.dependencies {
            implementation(project(":core-ui"))
            implementation(project(":core-data"))
            implementation(project(":core-domain"))
            implementation(project(":core-common"))
            implementation(project(":core-network"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.components.ui.tooling.preview)
            // Nav/window state codecs (hand-written JsonObject documents, no
            // serialization compiler plugin). Already on the classpath of core-data;
            // declared here because this module now parses its own persisted state.
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.viewmodel.compose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.navigation.compose)
            implementation(libs.voyager.navigator)
            implementation(libs.paging.compose)
        }
        androidMain.dependencies {
            implementation(libs.compose.webview)
        }
        iosMain.dependencies {
            implementation(libs.compose.webview)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
            implementation(libs.compose.webview)
            implementation(libs.sqldelight.sqlite.driver)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
            implementation(libs.sqldelight.sqlite.driver)
            // Compose UI smoke tests for page/section composables (desktop/JVM target only).
            implementation(compose.uiTest)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.ui.tooling)
}

compose.desktop {
    application {
        mainClass = "ai.saniou.thread.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            modules(
                "java.instrument",
                "java.management",
                "java.net.http",
                "java.sql",
                "jdk.unsupported",
            )
            packageName = "ai.saniou.thread"
            packageVersion = providers.gradleProperty("thread.version").get()
            description = "Desktop-first multi-source forum and feed reader"
            vendor = "Saniou"
            copyright = "Copyright © 2026 Saniou"
            linux {
                iconFile.set(project.file("src/androidMain/res/mipmap-xxxhdpi/ic_launcher.png"))
                shortcut = true
                menuGroup = "Network"
            }
        }

        buildTypes.release.proguard {
            configurationFiles.from("compose-desktop.pro")
            optimize.set(false)
            joinOutputJars.set(true)
        }
    }
}


afterEvaluate {
    tasks.withType<JavaExec> {
        jvmArgs("--add-opens", "java.desktop/sun.awt=ALL-UNNAMED")
        jvmArgs("--add-opens", "java.desktop/java.awt.peer=ALL-UNNAMED")

        if (System.getProperty("os.name").contains("Mac")) {
            jvmArgs("--add-opens", "java.desktop/sun.awt=ALL-UNNAMED")
            jvmArgs("--add-opens", "java.desktop/sun.lwawt=ALL-UNNAMED")
            jvmArgs("--add-opens", "java.desktop/sun.lwawt.macosx=ALL-UNNAMED")
        }
    }
}
