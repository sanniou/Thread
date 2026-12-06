# Family 1.16 — consent and update

Row-by-row result for the six capabilities in `matrix-audit-c.md` §1.16. References were read
as behaviour/protocol evidence only: `lightdao` (Flutter, NMB) and `CFluxDo` (Flutter,
Discourse). No code was copied.

Rollup: **6 done / 0 partial / 0 missing / 0 non-goal** (was 0/0/6/0).

| ID | Verdict | Evidence | What remains |
|---|---|---|---|
| `consent.thirdParty` | **done** | `core-domain/.../model/consent/ThirdPartyConsent.kt` — `ConsentState(asked, consented)` keeps the two sets separate per stable id; `answered()` touches only the ids a page showed; `ThreadThirdPartyServices` is the catalog. `composeApp/.../v2/consent/ConsentGateV2.kt` blocks the frame with one way forward and treats 稍后决定 as a real answer. Tests: `ConsentTransportGateTest.theSourcesOwnHostIsNeverGated`, `aDeclinedDefaultOnServiceStaysOff`, `answeringNewServicesDoesNotReConsentOldOnes`, `everyCatalogIdIsStableAndUnique`; `ConsentGateV2Test` (4). | — |
| `consent.transportGate` | **done** | `core-network/.../ThirdPartyConsentGate.kt`, enforced in `SaniouNetworkGuard` `onRequest` **and per redirect hop**; `ConsentRefusedException` carries host + reason. Wired into every source client and the update client in `core-data/.../di/Di.kt`. Tests: `ConsentTransportGateTest.anUnconsentedHostIsRefusedBeforeTheEngineSeesIt` (asserts the MockEngine was never called), `aConsentedHostReachesTheEngine`. | — |
| `update.policy` | **done** | `core-domain/.../model/update/UpdateModels.kt` `UpdatePolicy{Auto, Check, Never}` with user-facing label/description; persisted at `update_policy`, unknown value falls back to `Check`. Test: `policyIsPersistedAndUnknownValuesFallBackToCheck`. | — |
| `update.check` | **done** | `core-data/.../update/GithubUpdateRepository.kt`: `GET api.github.com/repos/sanniou/Thread/releases/latest`, parses `tag_name`/`body`/`assets[].browser_download_url`, numeric version compare (a release beats its own beta). Tests: `anAvailableReleaseIsParsedFromTheRealPayloadShape`, `aNewerReleaseIsAvailableAndAnOlderOneIsNot`, `aServerErrorIsReportedAsAFailureNotAsUpToDate`, `versionsCompareNumericallyNotLexicographically`. | — |
| `update.install` | **done** | `UpdatePackageSink` + `DesktopUpdatePackageSink` stream to the app storage `updates/` directory via a `.part` file renamed only after the last byte. `composeApp/.../v2/update/PlatformOpenFileV2.kt` is the platform opener: JVM uses `Desktop.getDesktop().open(file)` (the same thing as double-clicking it — it hands the package to the OS installer and says 已把 … 交给系统处理, never 已安装), and android/ios/wasmJs return `null` so `UpdateSheetV2(canOpenPackage = false)` hides 打开安装包 and prints where the file is instead. `UpdateStoreV2.stop()` cancels the transfer **through the port**, so closing the sheet deletes the partial file rather than leaving it on disk. Tests: `DomainUpdateDependenciesV2Test.aPlatformWithoutAnOpenerSaysSoInsteadOfFailingLater`, `anOpenerMakesTheActionAvailableAndReportsWhatTheOsDid`, `cancelIsForwardedSoThePartialFileIsDeleted`; `UpdateSheetV2Test.aDownloadedPackageOffersOpenOnlyWhereThePlatformCanOpenIt`, `aPlatformWithAnOpenerRendersTheButtonAndCallsBackWithThePath`. | No self-install: `dpkg -i`/`msiexec` need elevation, so the app hands the file over. That is the design, not a gap. |
| `update.changelog` | **done** | Release notes are parsed by `GithubUpdateRepository.parseRelease` and rendered as selectable text in `UpdateSheetV2` (`SelectionContainer`, 320dp cap). Reachable from 设置 → 关于 → 检查更新 (`SettingsAboutSectionV2.kt` `settings-update-open`), gated on a real port so the row does not exist without one. Tests: `UpdateSheetV2Test.anAvailableReleaseShowsItsVersionAndNotes`, `SettingsUpdateRowV2Test.aGraphWithoutAnUpdatePortShowsNoUpdateRow`, `theRowOpensTheSheetAndTheSheetChecksThroughThePort`. | Markdown is shown as plain text by choice: a half-rendered inline markdown view is worse than copyable text, and release notes are read once. |

## Defects found while building this

1. **A consent flag is not a gate.** The transport did not consult any consent state, so even a
   declined service would still be reached by a background refresh or an image load. Fixed by
   putting the check in `SaniouNetworkGuard`, including on redirect hops (GitHub redirects
   release downloads to `objects.githubusercontent.com`, which is why that host is listed).
2. **DoH must not be in the consent catalog.** Picking a DoH provider in 设置 → 网络 *is* the
   consent action; gating the resolver host on a second permission would make "turn on DoH"
   fail until the user finds another page. The catalog therefore lists only services reached
   without the user having already chosen them.
3. **Image mirrors already have their own consent.** `SettingsCdnPolicyStore` owns the
   `asked`/`consented` pair for the mirror pin. A second `cdn` id in the catalog would be two
   truths for one permission; the catalog documents this instead.
4. **A shared default is a bug.** The first version of `ConsentTransportGate` was created with
   a default snapshot; an un-wired graph would have *allowed* third parties. The default is now
   an empty `ConsentState`, i.e. unconsented services refuse.

## Deliberately not done

- Markdown rendering for release notes: a half-rendered markdown view is worse than plain
  selectable text, and the notes are read once.
- Auto-install on desktop: `dpkg -i`/`msiexec` need elevation and would show a system password
  prompt from inside the app. The sheet downloads and hands the file over instead.
- Live verification of the GitHub endpoint from this machine: the check is pinned by a contract
  test against the documented payload, not by a real network call in CI.
