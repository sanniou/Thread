import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import kotlinx.kover.gradle.plugin.dsl.AggregationType
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktorfit)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.wire)
    alias(libs.plugins.kover)
}

wire {
    kotlin {}
}

kotlin {
    sourceSets.all {
        languageSettings.optIn("kotlin.time.ExperimentalTime")
        languageSettings.optIn("androidx.paging.ExperimentalPagingApi")
    }
    android {
        namespace = "ai.saniou.thread.data"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "CoreData"
            isStatic = true
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core-domain"))
            implementation(project(":core-network"))
            implementation(project(":core-common"))
            api(libs.ktorfit.lib)
            api(libs.kodein.di)
            api(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.runtime)
            implementation(libs.sqldelight.paging3)
            implementation(libs.sqldelight.coroutines)

            implementation(libs.ksoup)
            implementation(libs.xmlutil.serialization)
            api(libs.wire.runtime)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        iosMain.dependencies {
            implementation(libs.sqldelight.native.driver)
        }
    }
}

sqldelight {
    databases {
        create("Database") {
            dialect(libs.sqldelight.sqlite.dialect)
            packageName.set("ai.saniou.thread.db")
            generateAsync.set(true)
        }
    }
}

dependencies {
    // Aggregation (JVM only): this module is the merging host. Every
    // `kover(...)` dependency contributes its JVM-target coverage to
    // `:core-data:koverXmlReportJvm` / `:core-data:koverHtmlReportJvm`.
    // Merged projects must apply the Kover plugin themselves.
    kover(project(":core-domain"))
    kover(project(":core-ui"))
    // Application/consumer module: contributes its JVM (desktop) variant coverage,
    // including the v2 page/shell Compose smoke tests. See docs/architecture/coverage-ci.md.
    kover(project(":composeApp"))
}

// ---------------------------------------------------------------------------
// Coverage gate (JVM only).
//
// Defaults are the measured aggregate baseline rounded DOWN to whole percent
// (line 60, branch 33), unchanged from the pre-Thread-2.0 gate. Override without
// editing files, e.g.:
//   ./gradlew :core-data:koverVerifyJvm -Pkover.minLineCoverage=55 -Pkover.minBranchCoverage=30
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
