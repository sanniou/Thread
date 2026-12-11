# Thread project rules

Inherit the global workflow. The rules below are specific to this repository and
override generic examples where they conflict.

## Reference sources (read-only)

Three working client implementations are available locally (one inside this repo,
two siblings). They are the ground truth for wire format, feature behaviour and UX
grammar — not for code.

| Reference | Local path | Stack | Use it for |
|---|---|---|---|
| TiebaLite 4.0 | `TiebaLite-4.0-dev/` (inside this repo) | Kotlin/Android | Tieba protobuf + web/JSON endpoints, composer fields, sub-post (楼中楼) reads, poll payload |
| lightdao | `../lightdao/` | Dart/Flutter | NMB (A岛) endpoints, multipart posting, page termination, subscription semantics |
| CFluxDo | `../CFluxDo/` | Dart/Flutter | Discourse plugin surfaces (boosts, post-voting, solved, chat AI, nested tree), network/gateway design, desktop interaction grammar |

Rules:

- **Read before designing.** Any task that touches a source's API, wire format,
  page termination, or a capability one of these clients implements starts by
  reading the relevant reference (doc first, then source). Do not design a request
  or a behaviour from memory when the reference is on disk.
- **Read-only.** Never edit, format, stage or commit anything under these paths.
  `TiebaLite-4.0-dev/` is tracked in this repo — leave it untouched.
- **Never copy code or assets into Thread.** TiebaLite and CFluxDo are GPLv3.
  Extract the protocol shape (method, path, query/form names, page base, page
  size, required vs optional response fields), the state machine, or the
  interaction grammar; then implement it in Thread's own architecture.
- **Fast path first.** Before reading reference code, read the distilled doc for
  that area — it already cites `path:line` in the reference:
  - `docs/reference/tiebalite-inventory.md`, `lightdao-inventory.md`,
    `cfluxdo-inventory.md` — what each client does, module by module.
  - `docs/reference/api-audit-{tieba,nmb,discourse}.md` +
    `api-audit-summary.md` — every endpoint Thread calls vs the reference call.
  - `docs/reference/feature-matrix.md` — the 304-row capability matrix the three
    clients imply.
  Open the reference source only to verify a specific claim, and cite the file
  you looked at in the commit or the report.
- **A doc is not evidence.** The inventories and audit ledgers were written at a
  fixed commit and drift. Before claiming a row is done/missing, verify against
  current Thread code; before claiming a wire shape, verify against the reference
  file. `live-probe.md` and `api-probe-nmb-live.md` record what was actually
  observed against a live server — prefer those over inference, and never present
  an unprobed shape as verified.

## Build and test concurrency

- Desktop-first Kotlin Multiplatform checkout. Gradle daemon, `build/`,
  `build/test-results`, SQLite test data and the running desktop app are shared
  mutable resources: run one Gradle invocation at a time in this checkout.
- Do not run `:composeApp:jvmTest`, `:composeApp:run` or `--rerun-tasks` in
  parallel with another agent in the same worktree. For concurrent validation,
  give the agent a separate worktree or serialize the runs. Subagents share
  `/tmp/thread-gradle.lock`; wrap every Gradle call in
  `flock /tmp/thread-gradle.lock env JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew …`.
- Use JDK 21: `JAVA_HOME=/usr/lib/jvm/java-21-openjdk`.
- Before a serial full run, stop stale daemons with `./gradlew --stop` and remove
  only the affected result directory (`composeApp/build/test-results/jvmTest`).
  Do not delete unrelated build outputs or caches.
- Known reporter failure: `EOFException` or
  `NoSuchFileException .../in-progress-results-generic.bin` can appear under
  concurrent builds or memory pressure even when test XML is green. Read the XML
  counts first; if they are complete and green, rerun once serially. Do not treat
  the reporter error as a test failure and do not loop retries.

## UI ownership

- The product UI lives in `composeApp/src/commonMain/kotlin/ai/saniou/thread/ui/`
  (`app/`, `pages/`, `shell/`) on top of `composeApp/.../feature/` state and
  `composeApp/.../feature/wiring/`. Desktop, Android and iOS compose the same app
  (the wasm target is commented out in `composeApp/build.gradle.kts`); there is no
  per-version UI tree and no `--legacy-ui` switch.
- `core-ui` splits into `coreui/design` (tokens, primitives), `coreui/components`
  (content, media, patterns, theme), `coreui/interaction` and `coreui/platform`.
- Use `core-ui/design` primitives/patterns and the theme; do not add raw Material
  controls or a second token stack to product pages.
- Real data over previews: a page is not done because a screenshot renders; wire
  the real connector/repository and state the unwired parts explicitly.

## Verification and commits

- Verify the **commit**, not the working tree. A dirty checkout can compile while
  HEAD does not: after committing, run the suite in a clean
  `git worktree add /tmp/thread-head-check HEAD` and remove it afterwards.
- Read `*/build/test-results/jvmTest/*.xml` for the real count; a Gradle "BUILD
  SUCCESSFUL" with everything up-to-date proves nothing about the current tree.
- A platform port that can fail returns `Result`, never `Unit`: a page must not
  print 「已复制」/「已保存」 for work that did not happen. Reducers emit the
  effect, the store folds the verdict, and a missing host fails honestly.
- A test that fakes both sides of a seam hides the bug it was meant to catch.
  Cross at least one real boundary (real repository, real serialized request, or
  in-memory database) for anything that touches wire format or persistence.

## Repository hygiene

- Stage only paths owned by the current task. Do not commit unrelated
  `.hermes/`, `.qoder/`, local plan, or generated artifact changes.
- Before a broad commit, inspect the staged path list and confirm every path
  belongs to the requested change plus its claimed adjacent fixes.
- Never run `git checkout`/`git restore` on a directory to discard scratch work:
  it silently reverts other agents' uncommitted edits in the same worktree.
  Restore a single file with `git show HEAD:<path> > <path>`.
