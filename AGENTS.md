# Thread project rules

Inherit the global workflow and the subagent reference. The rules below are
specific to this repository and override generic examples where they conflict.

## Build and test concurrency

- This is a Desktop-first Kotlin Multiplatform checkout. Gradle daemon, `build/`,
  `build/test-results`, SQLite test data, and the running desktop app are shared
  mutable resources: run one Gradle invocation at a time in this checkout.
- Do not run `:composeApp:jvmTest`, `:composeApp:run`, or `--rerun-tasks` in
  parallel with another agent in the same worktree. For concurrent validation,
  give the agent a separate worktree or serialize the runs.
- Use JDK 21:
  `JAVA_HOME=/usr/lib/jvm/java-21-openjdk`.
- Before a serial full run, stop stale daemons with `./gradlew --stop` and remove
  only the affected result directory (`composeApp/build/test-results/jvmTest`).
  Do not delete unrelated build outputs or caches.
- Known reporter failure: `EOFException` or
  `NoSuchFileException .../in-progress-results-generic.bin` can appear under
  concurrent builds or memory pressure even when test XML is green. Read the XML
  counts first; if they are complete and green, rerun once serially. Do not treat
  the reporter error as a test failure and do not loop retries.

## UI v2 ownership

- Thread 2.0 under `composeApp/.../v2/` is the only UI. The legacy shell and the
  `feature-forum` / `feature-reader` / `feature-feed` modules were deleted; there is
  no `--legacy-ui` switch to fall back to. Behavioural references are the sibling
  repositories (`TiebaLite-4.0-dev`, `lightdao`, `CFluxDo`).
- Use `core-ui/v2` primitives/patterns and the v2 theme; do not add raw Material
  controls or a second token stack to product pages.
- Real data over previews: a page is not done because a screenshot renders; wire
  the real connector/repository and state the unwired parts explicitly.

## Repository hygiene

- Stage only paths owned by the current task. Do not commit unrelated
  `.hermes/`, `.qoder/`, local plan, or generated artifact changes.
- Before a broad commit, inspect the staged path list and confirm every path
  belongs to the requested change plus its claimed adjacent fixes.
