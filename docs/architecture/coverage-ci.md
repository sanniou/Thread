# Coverage & CI gate

Snapshot: **2026-12-08**, after deleting the Thread 1.0 UI and the
`feature-forum` / `feature-reader` / `feature-feed` modules. Thread 2.0
(`composeApp/.../v2/**`) is the only UI.

## 1. Command

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew coverageJvmReport :composeApp:compileKotlinJvm
```

`coverageJvmReport` is registered in the root `build.gradle.kts`; it depends on
`:core-data:koverXmlReportJvm`, `:core-data:koverHtmlReportJvm` and
`:core-data:koverVerifyJvm`. Those tasks pull in the JVM test tasks of every merged
module, so the command also re-runs the tests when they are not up to date.

Targeted runs:

```bash
# aggregated XML only
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :core-data:koverXmlReportJvm
# gate only (uses the thresholds in core-data/build.gradle.kts)
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :core-data:koverVerifyJvm
# explicit override, without editing files
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew coverageJvmReport \
  -Pkover.minLineCoverage=55 -Pkover.minBranchCoverage=30
```

## 2. Aggregation scope — `:core-data` is the merging host

The old host was `:feature-forum`; that module no longer exists. `:core-data` now
carries the aggregation block:

```kotlin
kover(project(":core-domain"))
kover(project(":core-ui"))
kover(project(":composeApp"))
```

in `core-data/build.gradle.kts`, which merges the **JVM (desktop) variant** of the
application module and its v2 page/shell Compose smoke tests. Kover 0.9.x requires the
Kover plugin on every merged project, so `composeApp/build.gradle.kts` applies
`alias(libs.plugins.kover)` **for aggregation only** — it defines no verify rules, the
gate lives in `:core-data`. `:core-network` is tested in CI but is not merged into the
aggregate (same as before the deletion).

Android and iOS variants of `composeApp` remain unmeasured (Kover only instruments JVM).

## 3. Measured counters

Current aggregate (`core-data/build/reports/kover/reportJvm.xml`, 2026-12-08):

| Counter | covered/total | % |
|---|---:|---:|
| LINE | 72770 / 95038 | **76.57%** |
| BRANCH | 31208 / 63547 | **49.11%** |
| INSTRUCTION | 693250 / 950454 | 72.94% |
| METHOD | 12123 / 16127 | 75.17% |
| CLASS | 5058 / 5999 | 84.31% |

The numbers are higher than the pre-deletion snapshot (60.50% / 33.64%) because the
deleted v1 UI carried a large, thinly-covered surface and because the earlier
`feature-forum` aggregation was measurably truncated (see the stale-artifact note
below). The gate thresholds were intentionally not changed.

Test totals after the deletion (Gradle XML, all green):

| module | test classes | tests |
|---|---:|---:|
| core-domain | 41 | 296 |
| core-data | 148 | 859 |
| core-network | 15 | 115 |
| core-ui | 35 | 238 |
| composeApp | 315 | 2657 |

Before the deletion: core-ui 317, composeApp 2954, feature-forum 513, feature-reader 91,
feature-feed 35 (1015 tests removed with the deleted modules/pages).

Measurement pitfall: a *stale or truncated* `*/build/kover/bin-reports/jvmTest.ic`
(e.g. left behind by a test compile failure) silently lowers the aggregate. Always
regenerate the binary reports before trusting a new baseline:

```bash
./gradlew :core-domain:jvmTest :core-data:jvmTest :core-ui:jvmTest :composeApp:jvmTest --rerun-tasks
./gradlew coverageJvmReport
```

## 4. Thresholds

`core-data/build.gradle.kts`:

```kotlin
val koverMinLineCoverage   = providers.gradleProperty("kover.minLineCoverage").orNull?.toInt() ?: 60
val koverMinBranchCoverage = providers.gradleProperty("kover.minBranchCoverage").orNull?.toInt() ?: 33
```

* Floor = the pre-deletion measured baseline rounded **down** to a whole percent.
* `-Pkover.minLineCoverage=NN` / `-Pkover.minBranchCoverage=NN` still override. Verified:
  `-Pkover.minLineCoverage=99` fails with
  `Rule 'jvm-line-coverage' violated: lines covered percentage is 76.569400, but expected minimum is 99`
  and the default 60/33 gate passes.

## 5. Artifacts

| Artifact | Path |
|---|---|
| Aggregated XML (JaCoCo format) | `core-data/build/reports/kover/reportJvm.xml` |
| Browsable HTML | `core-data/build/reports/kover/htmlJvm/index.html` |
| Gate failure details | `core-data/build/reports/kover/verifyJvm.err` |
| Per-module binary reports | `<module>/build/kover/bin-reports/jvmTest.ic` |
| Per-module test reports | `<module>/build/reports/tests/jvmTest/index.html` |
| Per-module test XML | `<module>/build/test-results/jvmTest/*.xml` |

CI uploads all of them as `jvm-test-and-coverage-reports` (7 days), on failure too
(`if: always()`).

## 6. CI (`.github/workflows/desktop.yml`)

The verify step runs every surviving JVM test task, the coverage gate and the desktop
compile before packaging:

```yaml
./gradlew --no-daemon
  :core-domain:jvmTest
  :core-data:jvmTest
  :core-ui:jvmTest
  :composeApp:jvmTest
  :composeApp:compileKotlinJvm
  coverageJvmReport
```

Packaging is untouched: `:composeApp:createReleaseDistributable`, the launch smoke
(`"$binary" --smoke-check` in a temp dir with `trap` cleanup), the single-jar/single
`app.classpath` assertions, `:composeApp:packageReleaseDeb`, and both artifact uploads
remain identical. Job timeout stays 45 minutes.

## 7. Screenshot / golden gate

The bitmap-level screenshot gate lives in the v2 test tree
(`composeApp/src/jvmTest/kotlin/ai/saniou/thread/v2/V2ScreenshotTest.kt` and
`WorkbenchHomeScreenshotTest.kt`): they render real v2 surfaces, capture the root image
and assert dimensions, opaque coverage and colour variety. They are **not**
golden/pixel-diff tests: font rasterization and Skia versions differ per machine, so only
"the page actually painted content" is asserted. Headless runs are supported (Skiko
software renderer), so the GitHub runner does not need Xvfb.

## 8. Residual risks

1. **Stale binary reports** mislead both HTML and verify; regenerate tests before
   re-baselining.
2. **Gate margin**: the measured aggregate is now well above the floor, so the gate is a
   regression tripwire rather than a tight budget.
