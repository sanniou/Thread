plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidLibrary) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kover) apply false
}


allprojects {
    configurations.all {
        resolutionStrategy.cacheChangingModulesFor(24, TimeUnit.HOURS)
        resolutionStrategy.cacheDynamicVersionsFor(24, TimeUnit.HOURS)
    }
}

// ---------------------------------------------------------------------------
// Unified JVM test coverage (Kover 0.9.x)
//
// `:feature-forum` is the Kover *merging module* for JVM coverage. Its `kover(...)`
// dependencies pull the JVM-target coverage of every tested multi-module KMP
// module into a single aggregated report: core-domain, core-data, core-ui,
// feature-feed, feature-reader and composeApp (the application module, merged via
// its `jvm` variant - it applies the Kover plugin only to be mergeable, its gate
// rules live here). Only JVM targets are measured by Kover; Android, iOS and
// native targets are ignored (Kover does not instrument them).
//
// Commands (run from the repo root):
//   ./gradlew :feature-forum:koverXmlReportJvm    # aggregated JaCoCo-compatible XML
//   ./gradlew :feature-forum:koverHtmlReportJvm   # aggregated browsable HTML
//   ./gradlew :feature-forum:koverVerifyJvm       # enforce the baseline thresholds
//   ./gradlew coverageJvmReport                   # convenience: XML + HTML + verify
//
// Reports: feature-forum/build/reports/kover/{reportJvm.xml,htmlJvm/}
// ---------------------------------------------------------------------------
tasks.register("coverageJvmReport") {
    group = "verification"
    description = "Generates the aggregated JVM XML+HTML coverage report and checks the baseline thresholds."
    dependsOn(
        ":feature-forum:koverXmlReportJvm",
        ":feature-forum:koverHtmlReportJvm",
        ":feature-forum:koverVerifyJvm",
    )
}
