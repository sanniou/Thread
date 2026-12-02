import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import kotlinx.kover.gradle.plugin.dsl.AggregationType
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kover)
}

kotlin {
    sourceSets.all {
        languageSettings.optIn("kotlin.time.ExperimentalTime")
        languageSettings.optIn("androidx.compose.material3.ExperimentalMaterial3Api")
    }
    android {
        namespace = "ai.saniou.forum"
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
            baseName = "NMB"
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
        commonMain.dependencies {
            implementation(project(":core-ui"))
            implementation(project(":core-common"))
            implementation(project(":core-domain"))
            implementation(libs.compose.foundation)
            implementation(libs.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.components.ui.tooling.preview)
            implementation(libs.compose.webview)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.voyager.navigator)
            implementation(libs.compose.ui.backhandler)
            implementation(libs.material3.adaptive)
            implementation(libs.material3.adaptive.layout)
            implementation(libs.material3.adaptive.navigation.core)
            implementation(libs.paging.compose)
            // https://saket.github.io/telephoto/zoomable-peek-overlay/
            // not multi platform
            // implementation("me.saket.telephoto:zoomable-image-coil3:0.15.1")
            // for multi platform but not image subsampling
            // implementation("me.saket.telephoto:zoomable-peek-overlay:0.15.1")
            // implementation("me.saket.telephoto:zoomable-peek-overlay:0.15.1")
//            implementation(libs.room.runtime)
//            implementation(libs.sqlite.bundled)
            implementation(libs.reorderable)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }

        iosMain.dependencies {
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.ui.tooling)

    // Aggregation (JVM only): this module is the merging host. Every
    // `kover(...)` dependency contributes its JVM-target coverage to
    // `:feature-forum:koverXmlReportJvm` / `:feature-forum:koverHtmlReportJvm`.
    // Merged projects must apply the Kover plugin themselves.
    kover(project(":core-domain"))
    kover(project(":core-data"))
    kover(project(":core-ui"))
    kover(project(":feature-feed"))
    kover(project(":feature-reader"))
    // Application/consumer module: contributes its JVM (desktop) variant coverage,
    // including the page/shell Compose smoke tests. See docs/architecture/coverage-ci.md.
    kover(project(":composeApp"))
}

// ---------------------------------------------------------------------------
// Coverage gate (JVM only).
//
// Defaults are the measured aggregate baseline rounded DOWN to whole percent
// (2026-12-03 post-Theme 9A/9B/9C state including :composeApp): `koverVerifyJvm`
// measures line 60.23%, branch 33.31% (aggregated XML: 60.37% / 33.50%).
// Keeping the gate just below the measured floor means a real regression fails
// the build while unrelated refactors do not. Override without editing files, e.g.:
//   ./gradlew :feature-forum:koverVerifyJvm -Pkover.minLineCoverage=55 -Pkover.minBranchCoverage=30
// ---------------------------------------------------------------------------
val koverMinLineCoverage = providers.gradleProperty("kover.minLineCoverage").orNull?.toInt() ?: 60
val koverMinBranchCoverage = providers.gradleProperty("kover.minBranchCoverage").orNull?.toInt() ?: 33

kover {
    reports {
        // Generated sources are not hand-written production code; excluding them
        // keeps the number honest (SQLDelight, Wire protobuf, KSP, Compose res.).
        filters {
            excludes {
                classes(
                    "ai.saniou.thread.db.*",
                    "com.huanchengfly.tieba.post.api.models.protos.*",
                    "com.kmpalette.*",
                    "*.generated.*",
                    "*ComposableSingletons*",
                    "*_Impl*",
                    "*_Factory*",
                )
            }
        }
        variant("jvm") {
            verify {
                rule("jvm-line-coverage") {
                    minBound(koverMinLineCoverage, CoverageUnit.LINE, AggregationType.COVERED_PERCENTAGE)
                }
                rule("jvm-branch-coverage") {
                    minBound(koverMinBranchCoverage, CoverageUnit.BRANCH, AggregationType.COVERED_PERCENTAGE)
                }
            }
        }
    }
}

composeCompiler {
    // for sketch
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_compiler_config.conf"))
}
