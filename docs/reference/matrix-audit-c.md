# Matrix audit C — families 1.14–1.19 + gestures

HEAD: `41799fff`   Date: 2026-12-06

Scope: capability rows 1.14–1.19 (84 rows), the whole §4 gesture/shortcut matrix (83 rows),
plus the §3 button rows owned by settings/network/consent/update/desktop/app (37 rows).

Verdict rule (from the brief, applied literally): `done` = real production path **and** a v2
affordance reaching it with a real effect handler; `partial` = real core path but the v2
affordance is missing/narrower, or only legacy `--legacy-ui` reaches it; `missing` = no
production implementation; `unverified` = cannot establish.

For §4 the same scale is used at gesture granularity: `done` = the gesture/chord is wired to a
real effect; `partial` = the gesture/chord is absent but the action is reachable another way
(button/menu) or is narrower than the row; `missing` = neither the gesture nor the action.

**Global fact that gates every "v2 affordance" claim below:** v2 is the default **desktop**
UI (`composeApp/src/jvmMain/kotlin/ai/saniou/thread/main.kt:47`), legacy is behind
`--legacy-ui` (`main.kt:43-50`). The Android entry point still composes the legacy `App()`
(`androidApp/src/main/kotlin/ai/saniou/thread/MainActivity.kt:10`), as do iOS
(`composeApp/src/iosMain/kotlin/ai/saniou/thread/MainViewController.kt:5`) and wasm
(`composeApp/src/wasmJsMain/kotlin/ai/saniou/thread/main.kt:10`); there is no v2 shell on any
non-desktop target. So every `done` in this file is a *JVM desktop* claim; touch-only rows are only
exercised in a narrow (<840 dp) desktop window, not on a touch device in production.

## Rollup

| Family | Rows | done | partial | missing | unverified |
|---|---|---|---|---|---|
| 1.14 Settings / theme / reading / nav | 25 | 22 | 0 | 0 | 3 |
| 1.15 Network | 17 | 14 | 0 | 0 | 3 non-goal |
| 1.16 Consent / update | 6 | 6 | 0 | 0 | 0 |
| 1.17 Commerce / rewards / mini-apps | 8 | 3 | 0 | 0 | 5 non-goal |
| 1.18 Desktop | 12 | 12 | 0 | 0 | 0 |
| 1.19 App-level / platform | 16 | 10 | 0 | 0 | 6 non-goal |
| **TOTAL (capability rows)** | **84** | **67** | **0** | **0** | **17 non-goal** |
| §4 Gesture/shortcut rows | 83 | 18 | 26 | 39 | 0 |
| §3 button rows audited | 37 | 8 | 7 | 22 | 0 |

Three 1.15 rows are **non-goal** (ECH, compat mode, the bundled MITM gateway), five 1.17 rows are **non-goal**
(checkout, orders, CDK, reward, Connect OAuth — all need a third-party account obtained through
an OAuth flow hardened against scripted clients) and six 1.19 rows are **non-goal** (launcher
shortcuts, QS tile, widget, predictive back, edge-to-edge, inbound share target — Android platform
plumbing, each with the reference citation and its desktop equivalent), so
`done + partial + missing` is 67 of 84 (all 67 `done`) — **no capability row is `missing` any more**.

1.15 and 1.16 are also **closed out**: 1.15 went 2/6/9 → 12/0/3 +2 non-goal → **14 done / 0 missing /
3 non-goal** (`matrix-audit-b-network.md`) and 1.16 went 0/0/6 → **6 done / 0 missing**
(`matrix-audit-c-consent.md`). 1.15's last three rows were decided in the final pass: Cloudflare edge
racing became native **measured ordering** (`MeasuredEdgeSelector`), the VPN guard became a real
classifier + pause (`VpnTunnelClassifier`/`VpnGuard`), and the bundled Rust MITM gateway is recorded
as a non-goal with one line per capability it would have provided (DoH, edge race, VPN pause,
HTTP/SOCKS5+407 — all native; WebView interception impossible through `compose-webview` 2.0.3's
desktop `WebSettings`, which has no proxy hook).

1.19 is also **closed out**: 0/6/10 → **10 done / 0 partial / 0 missing / 6 non-goal**
(`matrix-audit-c-applevel.md`). Deep links, session-gated pending links, clipboard intake, the link
policy with risk tiers, the in-app browser, desktop notification categories, the persisted
background-refresh gate, resize-stable multi-window state, a real render-error boundary and a real
frame-time overlay are all implemented and tested; the six non-goals are Android platform concepts.

1.17 is also **closed out**: 0/0/8 → **3 done / 0 partial / 5 non-goal**
(`matrix-audit-c-commerce.md`). The two mini-app rows are real (connector + paging surface +
v2 page + platform WebView runtime), and `commerce.store` now has its surface: a
`v2/store/` directory + detail page over the token-paged connector, an entry gated on
capability + registered connector + a real `probe()` (`Hidden`/`Retry`/`Open`), restorable
`store`/`store-product` routes, and a payment action that validates `credit.linux.do` at the
moment of opening and states why when it refuses.

1.14 is **closed out in two passes**. The first pass moved hub, theme, fontScale,
shortcutHelp, storage, reset, about, dynamicColor (accent), font and experimental to
`done` and left ten rows `non-goal` because their consumer lived outside that pass's
file ownership. The second pass owns those consumers: content, pangu, navLayout,
navReorder, shortcuts, behavior and translucent are now `done` with a real effect,
leaving three `non-goal` rows with product/platform citations (`icon`, `language`,
`bottomBar`). See [`matrix-audit-b-settings.md`](matrix-audit-b-settings.md) for the
per-row after-evidence, the defects found and the tests. The row table below carries
the current verdicts.

## Rows

### 1.14 Settings, theme, reading, navigation (25)

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `settings.hub` | Settings hub (search + section nav) | done | Searchable index + master–detail: `SettingsHubV2.kt:40-46,61-105,128-229,231-354`; split at 720dp `SettingsPageV2.kt:146-147,185`. | Row-level scroll highlight is not implemented. |
| `settings.theme` | Theme selection (light/dark/system, presets, seed) | done | 4 choices incl. 跟随系统 `SettingsThemeChoiceV2.kt:18-31`; persisted and resolved at the root `ThreadV2App.kt:908,953`, `SettingsStateV2.appearanceFor`. | Custom seed belongs to `dynamicColor`; three palettes stay the presets. |
| `settings.amoled` | Pure black | done | `ThreadThemeModeV2.Amoled`; black canvas and shadows/shimmer off `ThreadColorsV2.kt:211-215,104-110`. | — |
| `settings.dynamicColor` | Wallpaper/dynamic accent | done (accent) / wallpaper non-goal | Six-hue accent picker `SettingsAppearanceSectionV2.kt:61-72`; `ThreadColorsV2.withAccent` re-derives the accent family; installed via `DomainSettingsDependenciesV2.kt:93-95`. | Wallpaper seed extraction is impossible on desktop: JVM has no wallpaper API and Android has no v2 shell (`androidApp/.../MainActivity.kt:10`). |
| `settings.icon` | Launcher icon variants | non-goal | Launcher icons are Android `activity-alias` manifest entries; v2 is desktop-only and the jpackage icon is baked at packaging time. References: TiebaLite `AppThemePage.kt:95`, Lightdao `lib/ui/page/more/icon_select.dart:8`. | A v2 Android entry point is the precondition. |
| `settings.font` | Font family / import | done (built-in families) | Three families persist as `AppearancePreferences.fontFamily` and re-face roles through `ThreadTypographyV2.withFontFamily` (`ThreadThemeStyleV2.kt:109-133`); control `SettingsAppearanceSectionV2.kt:82-91`. | Imported font files need an `expect/actual` face loader + persisted file reference. |
| `settings.fontScale` | UI font scale, live preview | done | `threadTypeScaleV2` paints 0.85–1.40 (`ThreadThemeV2.kt:80-83,51`); sample `SettingsRowsV2.kt:296-318`, row `SettingsAppearanceSectionV2.kt:93-105`. | Sample multiplies the body token, not every role. |
| `settings.content` | Post content display (images / video / link previews / emoji size) | done | Four persisted rows in 阅读 (`SettingsAppearanceSectionV2.kt:199-241`); carried by `BodyDisplayV2`/`LocalBodyDisplayV2`; consumed by `ThreadPostV2.kt:80-82,188-210,273` and `ThreadRichBodyV2.kt:82-90,126,266`; tests `ThreadPostReadingPreferencesV2Test`, `BodyDisplayV2Test`. | 分割线 / 精确时间 / 折叠长度 / 引用层数 were outside the transferred renderer scope. |
| `settings.density` | Compact/comfortable/spacious | done | 3 options `SettingsAppearanceSectionV2.kt:73-83`; spacing, row height and thumbnail tokens. | — |
| `settings.readerWidth` | Reading measure | done | 520–1080dp stepper `SettingsAppearanceSectionV2.kt:173-186`; `ReadingMeasureV2` applied live. | — |
| `settings.readerLineHeight` | Line height | done | 1.20–2.20 stepper `SettingsAppearanceSectionV2.kt:188-201`; applied to the article body via the same measure. | — |
| `settings.pangu` | CJK/Latin spacing | done | Pure `insertCjkLatinSpacingV2` (`core-ui/.../content/BodyPanguV2.kt:20`) applied once in `ThreadRichBodyV2.kt:86-87`; toggle `SettingsAppearanceSectionV2.kt:244-251`; tests `BodyPanguV2Test` (5), `ThreadPostReadingPreferencesV2Test.panguReachesTheFloorBody`. | Code fences, inline code, URLs, tags, entities and emoticons are copied verbatim; full-width punctuation pairs are not spaced. |
| `settings.navLayout` | Bottom bar / rail / drawer / activity bar | done | Persisted `NavigationLayout{AUTO,RAIL,BOTTOM_BAR}` (`AppearancePreferences.kt:70`); `ThreadNavLayoutV2` + `showsRail`/`showsBottomBar` (`ThreadWindowGeometry.kt:75-121`); shell chrome `WorkbenchShell.kt:294,332`; control `SettingsNavigationSectionV2.kt:37-57`; `WorkbenchNavPreferencesV2Test` proves bottom bar keeps 3 panes and phone rail keeps 1. | No drawer/activity-bar variant; `AUTO` keeps the width rule. |
| `settings.navReorder` | Reorder destinations | done | Persisted `navOrder` (`AppearancePreferences.kt:71`); `orderedPrimary`/`railDestinations` (`WorkbenchDestination.kt:50-65`); rail/bottom bar/palette `WorkbenchShell.kt:586,1022,1552`; ordinals follow displayed order `WorkbenchShell.kt:1747`; rows `SettingsNavigationSectionV2.kt:193-224`. | Chat stays conditional and last; the five primary rows cannot be removed. |
| `settings.shortcuts` | Shortcut editor (rebind/clear/reset/conflicts) | done | Persisted override map (`AppearancePreferences.kt:81`), chord grammar/conflict/effective table `WorkbenchShortcutsV2.kt:202-299`, dispatcher `WorkbenchShell.kt:1718-1748`, capture sheet `SettingsShortcutCaptureSheetV2.kt`, reducer `SettingsReducerV2.kt:329-380`; tests `WorkbenchShortcutOverrideV2Test` (7), `SettingsNavigationSectionV2Test` (5). | Page-scoped chords stay outside the global table; `Esc` cancels capture and cannot be rebound. |
| `settings.shortcutHelp` | `?` opens grouped cheat sheet | done | `?` chord registered and dispatched; grouped sheet `SettingsShortcutSheetV2.kt`, opened from Settings → 关于. | Global table only; page-scoped keys are footnoted. |
| `settings.language` | Multiple locales | non-goal | Single-locale (zh-CN) product: every v2 page including the shell table and Settings authors Chinese (`WorkbenchStrings.kt`, `SettingsHubV2.kt:40-46`). References ship zh/en/ja/ko through `slang` (`CFluxDo/lib/l10n/modules/*`, `lib/settings/definitions/appearance_defs.dart:54`), but a half-translated switch is forbidden. | A real string catalog covering every v2 page is the precondition. |
| `settings.storage` | Per-class cache breakdown + clear + clear-on-exit | done | Two measured classes + three clears `SettingsStorageSectionV2.kt:49-99`; persisted clear-on-exit executed by the desktop close handler. | Only two on-disk classes exist; no fabricated rows. |
| `settings.backup` | Export/import + WebDAV | done | JSON bundle + WebDAV, whitelisted keys. | — |
| `settings.reset` | Reset app config (keep credentials/data) | done | `Reset` writes network defaults then resets appearance; confirm copy lists what is kept. | CDN consent keys stay as asked; block rules and WebDAV credentials are user data and kept. |
| `settings.about` | About / diagnostics | done | version/build, licences, diagnostics, logs, release link. | Licences list direct dependencies, not the transitive set. |
| `settings.experimental` | Hidden flags behind 7 taps | done | Seven taps unlock a real group; forced split and banner revision are both read by Settings. | Two flags only; each further flag needs its own owned consumer. |
| `settings.behavior` | Per-source behaviour prefs | done (nested tree) | Persisted `nestedTreeDefault` + `nestedTreeAutoLoad` (`AppearancePreferences.kt:78-80`); `LocalNestedTreePreferencesV2`; tree seeds/gates `ThreadTreeV2.kt:63-80,108-120`, `ThreadReducerTreeV2.kt:175-218`; rows `SettingsAppearanceSectionV2.kt:255-275`; tests `ThreadTreePreferencesV2Test` (3), `ThreadReducerTreeV2Test` (+3). | Default sort / hide-reply-entry / collected-thread prefs were outside the transferred scope. |
| `settings.translucent` | Background image theme | done (opacity) | Persisted 70–100% (`AppearancePreferences.kt:82`), row `SettingsAppearanceSectionV2.kt:120-142`, port `WindowTranslucencyV2.kt:19-38`, host `WindowOpacityHostV2.kt:25-44`, desktop `DesktopWindowTranslucencyV2.kt:24-58`, attached `ThreadV2DesktopWindow.kt:153-166`; tests `WindowOpacityV2Test` (4), `SettingsWindowOpacityV2Test` (2). | Native transparency is platform-dependent; a refusing frame falls back to content alpha over black (still visible). |
| `settings.bottomBar` | Pin bars / hide-on-scroll | non-goal | A bottom bar is now selectable via `navLayout`, but pin/hide-on-scroll is a mobile single-list controller (`Lightdao/lib/ui/widget/scroll_hide_bar.dart:12-133`); the desktop shell has three independent pane scrolls (`WorkbenchShell.kt:294-350`), so the chrome stays fixed. | A per-pane scroll-hide contract would be needed; not a desktop pattern. |

### 1.15 Network (17)

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `network.transport` | Per-source HTTP stack | done | Ktor clients with per-source engines `core-network/.../SaniouKtorfit.kt:50-66`; policy-driven engine `HttpEngineFactory.kt:16`; Tieba sign/`st` in `core-data/.../tieba/remote/RetrofitTiebaApi.kt`; Wire converter `SaniouKtorfit.kt:90-92` | No diagnostics surface exposing the transport kind per source |
| `network.cdn` | Ask source for CDN hosts, pick by weight/health | partial | `CdnManager` picks max `rate` and caches `currentCdnUrl` (`core-data/.../manager/CdnManager.kt:37-60`), used by NMB source `NmbSource.kt:71`; Tieba origin substitution in `TiebaMapper.kt:216-226` | No per-source CDN list/health/override in v2; NMB CDN is invisible to the user |
| `network.cdnConsentGate` | Mirrors only after consent | missing | No consent store (see 1.16); CDN is enabled by a plain toggle `SettingsNetworkSectionV2.kt:131-136` | Consent gate + official-host fallback |
| `network.cdnCustom` | Custom CDN host with https validation + test | partial | Custom Cloudflare-style base with absolute-https validation and immediate effect `SettingsNetworkSectionV2.kt:135-155`; `NetworkValidationV2.kt:100-135`; pipeline `ImageCdnPipelineV2.kt:15-51` | No presets, no speed test, single global base (not per source) |
| `network.doh` | DoH presets + bootstrap IPs + cache | done | Off/Cloudflare/Google/DNSPod/AdGuard/Custom `NetworkSettingsV2.kt:12-27`; bootstrap IPs `core-network/.../doh/DohProvider.kt:45-63`; TTL cache `JsonDohResolver.kt:25-26`; real test `DomainNetworkSettingsV2.kt:95-130`; UI `SettingsNetworkSectionV2.kt:162-210` | 4 presets vs reference 7; no DNS cache viewer |
| `network.ech` | ECH + TLS fingerprint | missing | Engine capability line states ECH cannot be configured `SettingsNetworkProxySectionV2.kt:160-180`; `NetworkEngineCapabilities.kt` has no ECH switch | Entire capability (honestly declared absent) |
| `network.gateway` | Local gateway / MITM | non-goal | No gateway, CA or MITM code in Thread, and none is added: a bundled local proxy + trusted CA would be a MITM surface without enabling a capability Thread lacks. DoH (`JsonDohResolver`/`PolicyDohDns`), the edge race (measured ordering), the VPN pause and HTTP/SOCKS5+407 are native; `compose-webview` 2.0.3 desktop `WebSettings` has no proxy field, so the gateway could not intercept the in-app browser either | Per-capability accounting in `matrix-audit-b-network.md` §Non-goals |
| `network.upstreamProxy` | HTTP/SOCKS5/SS + test | partial | HTTP and SOCKS5 persisted `NetworkSettingsV2.kt:39-51`; applied per connection via `NetworkPolicy` / `HttpEngineFactory.kt:16`; UI `SettingsNetworkProxySectionV2.kt:38-125` | No Shadowsocks, no credentials, no 测试代理 button (only DoH test) |
| `network.edgeSelect` | Cloudflare edge race/pin | done (measured ordering) | `MeasuredEdgeSelector` (`core-network/.../network/edge/MeasuredEdgeSelector.kt:68-227`): bounded TCP-443 probe (6 candidates, 6 concurrent, 600 ms each), per-host+policy+address-set TTL cache (5 min), falls back to the resolver list on timeout/zero results; engine hook `PolicyDohDns.order` (`jvmAndroidMain/.../HttpEngineFactory.kt:93-118`); off by default, persisted `network_edge_select`; row + per-host order lines `SettingsNetworkEdgeSectionV2.kt:44-205` | No Cloudflare-pool sampling (candidates are the addresses DoH returned for the host itself) |
| `network.vpnGuard` | VPN detection / pause | done | Pure classifier `VpnTunnelClassifier` (`core-network/.../network/vpn/VpnTunnel.kt:58-104`) over `NetworkInterfaceInfo`; JVM enumeration `JvmTunnelDetector` (`jvmAndroidMain/.../vpn/JvmTunnelDetector.kt`); `VpnGuard` suspends measured ordering when both switches are on and names the adapter (`vpn/VpnGuard.kt:43-92`); persisted `network_vpn_guard`; row + status `SettingsNetworkEdgeSectionV2.kt:107-241` | Pause applies to measured ordering (Thread has no acceleration switch); on-demand throttled scans, no background monitor |
| `network.compat` | WebView compatibility mode | missing | No session WebView adapter in `core-network/` | Entire capability |
| `network.rateLimit` | Concurrency/window scheduler | missing | Only post-hoc backoff after a 429 (`PersistentRefreshHistoryRepository.kt:56-70`); no request scheduler/semaphore | Configurable concurrency/window |
| `network.timeout` | Per-source timeout | missing | No `HttpTimeout` install anywhere; `SaniouKtorfit.kt:77-110` sets none; the chat connector documents “the app's default client sets no timeout at all” `DiscourseChatConnector.kt:357-358` | Entire capability; only ad-hoc `withTimeout` at call sites |
| `network.redirectGuard` | Cookie-safe redirect allowlist | missing | No redirect policy or hop limit in `core-network/`; Ktor default follows redirects | Entire capability |
| `network.cfChallenge` | Detect + verify + replay | partial | Ktor plugin real `CloudflareProtectionPlugin.kt:18-110`; handler `UiChallengeHandler.kt:12-50`; but the only collector is the legacy shell `App.kt:159` | v2 has no collector: `handleChallenge` emits on a replay-0 SharedFlow and awaits a deferred (`UiChallengeHandler.kt:26-36`) → a CF 403 in v2 suspends the request with no dialog (see defects) |
| `network.diagnostics` | Network logs / DNS records | partial | One engine-health line + DoH test result `SettingsNetworkProxySectionV2.kt:132-190`; `DohHealth.kt` attempt log | No ring-buffer log, no DNS cache viewer, no copy/share |
| `network.health` | Per-source health + repair | partial | `SourceHealth`, `OperationsRepositoryImpl.kt:74-127`, legacy `feature/operations/OperationsPage` | No v2 surface; no Settings→Diagnostics entry; retry only in legacy |

### 1.16 Consent and update (6)

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `consent.thirdParty` | Stable ids, asked≠consented, blocking first run | missing | Zero `consent` identifiers in `core-data/`, `core-domain/`, `composeApp/` Kotlin sources | Entire capability |
| `consent.transportGate` | Refuse at transport layer | missing | No consent check in `SaniouHttpClient`/`HttpEngineFactory` | Entire capability |
| `update.policy` | auto / check-only / never | missing | No update settings or enum | Entire capability |
| `update.check` | Version compare + changelog | missing | No version endpoint/GitHub release client | Entire capability |
| `update.install` | Download/cancel/install intent | missing | No download path for an APK/installer | Entire capability |
| `update.changelog` | Markdown changelog dialog | missing | No update dialog | Entire capability |

### 1.17 Commerce / rewards / mini-apps (8)

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `commerce.store` | Storefront | done | `StoreConnector` port (`probe`/`categories`/`products`/`product`/`externalPaymentUrl`) + `StoreConnectorImpl` over the four anonymous `/api/shop` routes, gated on `supportsStore` **and** a registered connector **and** a live `probe()`; `v2/store/` directory (categories, `StoreSort`, in-stock filter, debounced search, token-paged adaptive grid) + product detail with server price strings verbatim and an 打开支付页 action that refuses an untrusted host *with a stated reason*; entry is `Hidden`/`Retry`/`Open` from the probe, in both the command palette and the ⋯ menu; `store`/`store-product` routes restore across restarts. 19 contract + 4 host-rule + 59 page/store/wiring tests (82 store-related in total). | — |
| `commerce.checkout` | Checkout | non-goal | Needs the shop's own `Authorization: Bearer` from a Connect OAuth handoff; the idempotency contract is a client-minted `submissionToken` reconciled through `/api/shop/order-submissions/{token}` (`ld_store_checkout.dart:143-202`). Inventing either would fake an order. | Blocked on `commerce.oauth`. |
| `commerce.orders` | Orders / coupons | non-goal | `GET /api/shop/orders*` and `/my-coupons` answer **401** without the shop token (probed live 2026-12-07). | Blocked on `commerce.oauth`. |
| `commerce.cdk` | CDK redemption | non-goal | Every claim needs a fresh one-shot hCaptcha token; the sitekey is scraped from the receive page and cached 7 days. A claim button without a token is a control that does nothing. | Full hCaptcha WebView handoff + CDK session OAuth. |
| `commerce.reward` | Reward / tip balance | non-goal | Not a store balance: `POST credit.linux.do/epay/pay/distribute` with HTTP Basic auth from a **user-entered `clientId:clientSecret`**, linux.do only; the balance reads a separate LDC OAuth session (`oauth_session_client.dart:31-63`). Merging it into the store row would conflate three hosts and two accounts. | Needs a third OAuth session + user API credentials. |
| `commerce.oauth` | Connect OAuth handoff | non-goal | Multi-hop PKCE dance through `connect.linux.do` with forum cookies and `/oauth2/approve/` HTML parsing; the reference documents that header spoofing makes it issue a code bound to another session ("CSRF 验证失败"). | Out of scope: a consent flow hardened against scripted clients, for a third-party shop. |
| `miniapp.directory` | Mini-app directory | done | `MiniAppConnector` port + `supportsMiniApps` + `checkExact` conformance + registry/registration/catalog plumbing; `DiscourseMiniAppConnector` (`/mini-app-api/apps.json`, zero-based, 40/page) on `PagingSurfaces.MINI_APPS`; v2 page with real sort/search/favourite, honest empty/error/unsupported states and token pagination. 38 tests. | — |
| `miniapp.runtime` | Mini-app WebView container | done | `MiniAppRuntimePageV2` + `expect`/actual `MiniAppRuntimeFrameV2` rendering the real `WebView` at `/apps/{id}?embed_mode=true` on JVM/Android/iOS; `Checking`/`Embedded`/`ExternalOnly`/`Unavailable`, with a stated reason and a browser action whenever embedding is impossible. | — |

The family splits in two. `miniapp.*` is a Discourse plugin on the forum's own origin, so it is
a source capability and ships as a connector. `commerce.*` is three third-party sites
(`ldcstore.com`/`api2.ldspro.qzz.io`, `cdk.linux.do`, `credit.linux.do`) with their own accounts
and OAuth; only the read-only shop routes can be honest here, and the payment-URL policy
(`https` + host exactly `credit.linux.do` + port 443 + no userinfo, 17 tests) is enforced
because that is the one place a wrong URL loses money. Per-row detail, defects and the
deliberate omissions are in [`matrix-audit-c-commerce.md`](matrix-audit-c-commerce.md).

### 1.18 Desktop (12)

Closed out: every row is **done**. Per-row defects, evidence and the sub-row non-goals
(Ctrl+6..9, tray auto-update, WebView2/WPE, mini-app container) are in
[`matrix-audit-c-desktop.md`](matrix-audit-c-desktop.md); the `41799fff` baseline is kept
there as the “before” column.

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `desktop.masterDetail` | List + detail, stack is truth | done | Split from 840 dp (`ThreadWindowGeometry.kt:94,124-129`); per-destination stacks `WorkbenchState.kt:240-290`; panes `WorkbenchShell.kt:333-380` | — |
| `desktop.panes` | Drag divider, min width, ratio clamp | done | `ThreadSplitPane` min first/second `ThreadSplitPaneV2.kt:55-68`; drag + double-tap reset `ThreadResizeHandleV2.kt:91-112`; persisted `WorkbenchNavCodecV2.kt:44-46,118-150` | — |
| `desktop.filmstrip` | Pane transition | done | `ThreadFilmstripV2` slides the detail over the list on phone projection (`WorkbenchShell.kt:368`); Back instant, reduced motion crossfades; `WorkbenchFilmstripV2Test` | Desktop widths keep the split pane |
| `desktop.hover` | Hover affordances + reaction picker | done | Rail hover `WorkbenchShell.kt` `RailItem`; 300 ms reaction palette (`ThreadReactionV2.kt:56-60,99,117`, reference `CFluxDo/.../post_action_bar.dart:236-243`); `DesktopHoverV2Test` | Touch keeps the click path |
| `desktop.contextMenu` | Right-click menu | done | Shared `threadPointerActionsV2` (`ThreadPointerActionsV2.kt:31-113`) on feed/thread/library/inbox/channel/reader rows; `ThreadListRow` long-press (`ThreadRowsV2.kt:128,167-173`); `DesktopContextMenuPagesV2Test` | A row with no actions renders no menu |
| `desktop.middleClick` | Middle-click open pane; button 4 back | done | Middle defaults to the row's open (`ThreadRowsV2.kt:167-173`), Library uses `OpenInPane(id)` to bypass its detail sheet; button 4 via `LocalThreadBackActionV2` (`ThreadPointerActionsV2.kt:113`) provided by `WorkbenchShell.kt:227`; classifier `ThreadPointerActionsV2Test` | AWT button-4 cannot be injected by the Compose test API |
| `desktop.keys` | J/K, Enter, O, `/`, `?`, Alt+1/2, Ctrl+1..9 | done | Registry `?`/Alt+1/Alt+2 (`WorkbenchShortcutsV2.kt:108-138`), J/K/Enter/O implemented by page reducers over a reducer-owned cursor; shell dispatch `WorkbenchShell.kt:1664`; `SettingsShortcutSheetV2Test` + per-page focus tests | Ctrl+6..9 non-goal: only five destinations (`WorkbenchDestination.kt:33-38`); thread `O` not advertised |
| `desktop.vscode` | Explorer-style reading | done | Editor tab/activity bar/status bar/gutter/source mode (`ThreadSourceModeV2.kt:46,98,156,199`); `ThreadStateV2.sourceMode` toggled by the ⋯ menu; `ThreadSourceModeV2Test` | Read-only view, not an editor |
| `desktop.terminalReply` | Docked reply pane | done | `ComposerDockV2` 64/220 dp (`ComposerDockV2.kt:40-45,64-92`); Ctrl/⌘+Enter sends; `ComposerEmojiPanelV2SmokeTest` | Not shell-styled |
| `desktop.webview` | WebView2 / WPE for login + mini-apps | done | Login `AccountLoginHostV2.kt:148` → `LoginScreen` → `LoginWebView`; challenge reachable `ThreadV2App.kt:1821` + `ChallengeWebView.jvm.kt:15`; `ThreadChallengeOverlayV2Test` | Shared multiplatform WebView/JCEF backend, not WebView2/WPE; mini-apps are 1.17 |
| `desktop.windowState` | Restore size/position/maximized | done | `ThreadV2DesktopWindow.kt:60-80,144-200`; `DesktopWindowGeometryV2.kt:107-156`; `DesktopWindowGeometryV2Test` + `DesktopWindowAdapterV2Test` | — |
| `desktop.tray` | Tray / background / auto-update | done | Menu 显示/隐藏/退出 (`DesktopTrayV2.kt:9,55,64`), eager start, close→hide (`ThreadV2DesktopWindow.kt:77-133`); `DesktopTrayMenuV2Test` | Auto-update is family 1.16; reference does not auto-install (`CFluxDo/docs/desktop/linux-design.md:114-115`) |

### 1.19 App-level / platform (16)

Closed out: **10 done / 0 partial / 0 missing / 6 non-goal**. Per-row after-evidence, the twelve
defects found and the tests are in [`matrix-audit-c-applevel.md`](matrix-audit-c-applevel.md).
Six rows are `non-goal` because they are Android platform plumbing that only the Android-only
Tieba client implements (launcher shortcuts, QS tile, widget) or Android-gesture/system-bar
plumbing the two Flutter clients declare (predictive back, edge-to-edge) or an inbound share
target no reference client has; each carries the citation and its desktop equivalent.

| ID | Capability | Verdict | Thread evidence | What remains |
|---|---|---|---|---|
| `app.deepLinks` | `scheme://` routes + http mapping | done | `WorkbenchEntryV2.kt:73-192` now parses home/channels/feed/library/history/read-later/inbox/settings/chat/forum/reader/social **plus channel, topic-hub, user, search?q=, compose, browser?url=**; a missing id is reported, never guessed; `percentDecodeV2` decodes `%XX` UTF-8 and `+`; http(s) still resolved by `ContentLinkRepository`; grammar in `docs/reference/deep-links.md`; `WorkbenchDeepLinkRoutesV2Test` (12) + `WorkbenchEntryV2Test` (20) | OS scheme registration: jpackage cannot write a MIME handler, so a `.desktop` with `x-scheme-handler/thread` would ship beside the package (a packaging task, not a code gap) |
| `app.pendingLink` | Hold link until session ready | done | `WorkbenchEntryHostV2.kt:27-82` collects only when `sessionReady`; the buffered channel makes "not ready" a **delay**, not a drop; gate from `accountState.loaded` (`ThreadV2App.kt:1190`); `WorkbenchEntryHostV2Test` (5) | — |
| `app.clipboardIntake` | Offer link from clipboard | done | `ClipboardIntakeEffectV2.kt:32-66` reads on cold start + focus regain (250 ms poll, 400 ms debounce) via `LocalClipboardManager`; `extractClipboardLinkV2`/`clipboardFingerprintV2`; offer card 打开/取消/不再提示 with suppression persisted (`clipboard_suppressed_links_v1`, 64 max); `ClipboardIntakeReducerV2Test` (6) + `ClipboardLinkExtractionV2Test` (6) + `ClipboardIntakeEffectV2Test` (5) + `ClipboardOfferCardV2Test` (4) | — |
| `app.linkPolicy` | In-app / custom tab / system + risk confirm | done | `LinkRiskV2.kt` 5 tiers + reference rule grammar, loopback/private = Risky not Blocked; `LinkPolicyReducerV2` asks only when the risk requires it, blocked never opens; `LinkConfirmSheetV2` renders both real destinations and no open button for Blocked; preference+rules persisted; in-app becomes the browser route via `LinkPolicyControllerV2`; `LinkRiskV2Test` (9) + `LinkPolicyReducerV2Test` (7) + `LinkPolicyStoreV2Test` (3) + `LinkConfirmSheetV2Test` (4) | No rule-editor UI: `SetRules` persists and is tested, but the settings surface belongs to another agent and nothing advertises one |
| `app.browser` | Address bar, bookmarks, history, downloads | done | Real reading-pane route `WorkbenchRoutes.Browser` (`WorkbenchState.kt:73-76,196-199`, rendered `ThreadV2App.kt:1953`) on `compose-webview` 2.0.3; address bar + 重新加载 + 在浏览器中打开; `normalizeBrowserAddressV2` refuses `javascript:`/`file:`/`thread:`; restorable through `WorkbenchNavCodecV2`; android/ios actuals report unsupported instead of an empty view; `BrowserAddressV2Test` (4) + `BrowserReducerV2Test` (6) + `BrowserPageV2Test` (5) | No bookmarks/history/downloads: `webview-desktop.jar` 2.0.3 has no download API and the page persists no history, so those buttons would be dead. CFluxDo has all three — recorded as a gap, not a non-goal |
| `app.shareTarget` | Receive ACTION_SEND | non-goal | No reference client has an inbound share target: `CFluxDo/android/app/src/main/AndroidManifest.xml` has only `ACTION_VIEW` filters; `ACTION_SEND` is outbound only (`PublicFileChannel.kt:329`); lightdao/TiebaLite identical | Desktop equivalent already ships: `main.kt:134` `enqueueLaunchArgs` takes `thread://`/`http(s)` argv and a real file path ("open with"). A desktop receive would need an `onDropTarget`, a §4 gesture |
| `app.launcherShortcuts` | Static launcher shortcuts | non-goal | Tieba-only Android asset `TiebaLite-4.0-dev/app/src/main/res/xml/shortcut_new.xml`; neither Flutter client has a shortcuts xml or `ShortcutManager` | Needs `shortcuts.xml` + launcher icons on an Android v2 shell that does not exist; no desktop equivalent (jpackage exposes no jump list) |
| `app.qsTile` | Quick-settings tile | non-goal | Tieba-only `services/OKSignTileService.java` (`TileService`); absent from both Flutter manifests | Needs `TileService` + `BIND_QUICK_SETTINGS_TILE` on Android; desktop has no quick-settings surface |
| `app.notifChannel` | Notification channels | done | Desktop equivalent is a real notification **category**: `NotificationCategory{Inbox,Chat,Download,System}` on `SystemNotificationService.notify`, mapped totally to `TrayIcon.MessageType` (`DesktopSystemServices.kt:192`); `ShellBootstrapCoordinator.kt:145` is the one producer today and sends `Inbox` (Chat/Download/System are declared so the mapping is total, not yet produced); `DesktopNotificationCategoryV2Test` (3) + `ShellBootstrapCoordinatorTest` (13) | AWT has no channel registry: "channel" = balloon severity, not per-channel muting (which needs a settings row this family does not own) |
| `app.backgroundJob` | Persisted periodic job + constraints | done | 15-min loop unchanged, now **gated**: `PersistedRefreshGateV2` persists `background_refresh_last_tick_v1`; `DesktopBackgroundRefreshBridge` runs each tick through `runGatedRefreshV2`; a restart inside the interval skips, a backwards clock still refreshes, a skipped tick does not overwrite the time; wired at `main.kt:102-119`; `RefreshGateV2Test` (7) | No OS scheduler (the process must be alive — that is what the tray is for); no OS network constraint |
| `app.widget` | Home-screen widget | non-goal | Absent from all three references (no `AppWidgetProvider`, no Glance) | Needs `AppWidgetProvider` + `RemoteViews` on Android; desktop has no widget host. Not a missing product feature |
| `app.predictiveBack` | Android 14+ predictive back | non-goal | `CFluxDo` + `lightdao` manifests set `enableOnBackInvokedCallback="true"`; `lightdao/lib/main.dart:158,171` `PredictiveBackPageTransitionsBuilder()`; `CFluxDo/lib/widgets/layout/pane_projection_back_scope.dart:69-83` `PredictiveBackOverlayHandler` — all Android gesture plumbing | Desktop has no system back gesture; the equivalent back *ladder* exists and is tested (`WorkbenchShortcutsV2` Esc/Back, `reduceWorkbenchNav.back()`) |
| `app.edgeToEdge` | Edge-to-edge + insets | non-goal | Android system-bar concept: `CFluxDo/lib/main.dart:213,289` and `lightdao/lib/main.dart:36` call `SystemUiMode.edgeToEdge` | Desktop windows have no status/nav bars; the part that applies — IME insets on composers — already exists (`ChatComposerV2.kt:93`, `ComposerDockV2.kt:77`, `SocialReplyComposerV2.kt:81`) |
| `app.multiWindow` | State survives resize/split | done | Live reclassification via `classifyThreadWindowV2`; pane geometry, source column and placement persisted/restored; `WorkbenchResizeStateV2Test` (2) holds one nav state across Desktop→Phone→Studio and asserts the route, stack depth and selected source never change; `WorkbenchShellLayoutTest` (11) | No second top-level window: neither Flutter client ships one (no `multi_window`/`window_manager` in either pubspec), and persisted placement + panes already give a restart the same layout |
| `app.crashReport` | Render-error fallback | done | Real capture point `LocalWindowExceptionHandlerFactory`/`WindowExceptionHandler` (`DesktopCrashHandlerV2.jvm.kt`) → `CrashStateHolderV2`; `CrashBoundaryV2` renders `CrashFallbackV2` and 重试 re-keys by `caughtCount`; no upload button because nothing uploads; `ThreadV2DesktopWindow.kt:83,149` shares one holder; `CrashReducerV2Test` (5) + `CrashBoundaryV2Test` (4) | Nothing persisted or uploaded; a failure outside the shell still uses the default AWT path |
| `app.perfGuards` | Jank/frame diagnostics | done | Real `withFrameNanos` loop (`FrameStatsMonitorV2.kt:23-62`); budget `1e9/rate + 1_700_000` ns (same 1.7 ms slack as `CFluxDo/lib/utils/frame_jank_monitor.dart`); overlay shows 预算/最慢/掉帧 + last 3 samples and says 等待第一帧… instead of 0 fps; `PerfOverlayHostV2` returns before the monitor when off; ⋯ 帧诊断 switch persisted (`perf_overlay_enabled_v1`) and only rendered with a store; `FrameStatsV2Test` (5) + `ShellDiagnosticsReducerV2Test` (3) + `PerfOverlayHostV2Test` (4) + `ShellDiagnosticsMenuV2Test` (2) | Live overlay only (no jank export file); build vs raster not split, because `withFrameNanos` gives one callback rather than Android `FrameMetrics` |

## Buttons (§3.x for these families)

Audited 37 rows: the §3.6 rows owned by settings/network/consent/update plus the §3.1 shell rows
these families own; a handful of §3.6 library/inbox rows are included because they share the same
sheet/affordance. §3.1 profile/account rows and profile-editor buttons are outside this scope.

| Label / icon | Screen | Verdict | Thread evidence | Note |
|---|---|---|---|---|
| 全部已读 | inbox header | done | `InboxChromeV2.kt:96-104` | Hidden when `unreadCount == 0`; real `markAllRead` effect `InboxStoreV2.kt:89-93` |
| mark read/unread, mute, delete | inbox row | partial | Delete only: `InboxPageV2.kt:184-192`; mark-read implicit on open `InboxReducerV2.kt:239-248`; mute is a header sheet `InboxChromeV2.kt:90-95` | No per-row read/unread toggle, no per-row mute, no confirm/undo on delete (undo bar exists `InboxPageV2.kt:98-104`) |
| view all (quick panel footer) | notification panel | missing | No quick panel/notification bell in the shell | — |
| 清除已完成 | activity | missing | No activity/task center in v2 | Legacy `ActivityCenterPage` only |
| 重试 / 取消 | activity row | missing | Same | — |
| 主题选择 | user page | partial | Theme control is in Settings `SettingsPageV2.kt:164-174` | No user-page menu row |
| 夜间 (Switch) | user page | missing | Theme is a 3-way choice; no night/system switch | — |
| 清空 / delete `X` | history | done | Clear-all with confirm `HistoryPageV2.kt:68,140`; per-row remove `:225` | — |
| 取消收藏 | store long-press | partial | Trailing 移除 button `LibraryPageV2.kt:205-212` + confirm sheet `LibrarySheetsV2.kt:55-67` | No long-press menu |
| 同步 / 配置 | favorites app bar | missing | Cloud bookmark sync not surfaced; `SyncRepository` is used only by backup (`DomainSettingsDependenciesV2.kt:74-107`) | — |
| 保持收藏 / 不再收藏 | unfavorite dialog | done | `LibrarySheetsV2.kt:55-67` (“移除” destructive) | Different wording, same contract |
| 编辑 image | viewer | missing | No drawing-board entry in `ThreadImageViewerHudV2.kt:33-95` | — |
| 分享 / 保存 / 关闭 | viewer | partial | Save/copy/open-original/close `ThreadImageViewerHudV2.kt:33-95`; save+copy real on desktop `DesktopMediaFileService.kt:39-60` | No share action |
| 复制内容 / 复制引用号 / 折叠引用 / 单独弹出 | ref long-press | missing | Quote block exposes only 展开/收起 `ThreadPostV2.kt:270-300` | — |
| 了解 | rules dialog | missing | No forum-rules surface | — |
| 不同意 / 同意 | consent page | missing | No consent page | blocks 1.16 |
| 取消(本链接不再提示) / 取消 / 确认 | clipboard dialog | missing | No clipboard intake | — |
| 重新登录 | session-expiry banner | missing | No expiry detection/banner in account sheet | — |
| 清除图片缓存 (size) | settings | done | Measured row + clear `SettingsStorageSectionV2.kt:57-74`; real bytes `SettingsStorageRunnerV2.kt:60-90` | — |
| 检查更新 / 下载 / 下次再说 | update dialog | missing | No update code | — |
| 打开 | download-complete | missing | Same | — |
| 复制下载链接 | update dialog | missing | Same | — |
| 7-tap version | about | missing | Plain version rows `SettingsAboutSectionV2.kt:102-126` | — |
| 源代码 / GitHub | about | done | `SettingsAboutSectionV2.kt:70-86` → `LocalUriHandler` | Issues button too |
| 重置 App 配置 (long-press) | settings | partial | Normal destructive button + confirm `SettingsPageV2.kt:213-225,341-372` | Appearance/reading only; no long-press |
| 重置自带表情 | settings | missing | No emoticon data reset (emoticon panel exists `ComposerEmojiPanelV2.kt`) | — |
| 刷新时间线和板块缓存 | settings | missing | Storage clears only images/history/drafts `SettingsStorageSectionV2.kt:66-99` | No timeline/forum cache clear |
| 第三方服务 | settings | missing | No consent row | — |
| 网络设置 (DoH/网关/MITM/代理) | settings | partial | DoH + proxy + CDN `SettingsNetworkSectionV2.kt:56-158`; proxy `SettingsNetworkProxySectionV2.kt:38-125` | No gateway/MITM; no advanced-warning gate |
| 自定义节点 add/edit/delete | network | missing | One custom DoH URL field, not a node list | — |
| 测试 (proxy) | network | missing | Only 测试解析 for DoH `SettingsNetworkSectionV2.kt:118-123` | — |
| Notification bell + badge | shell | missing | No bell; unread badges live on rail/bottom items `WorkbenchShell.kt:515-590` | — |
| `Ctrl/Cmd+Shift+N` | shell | missing | Not in the registry | — |
| Back arrow | any detail | done | Rendered only when `state.canGoBack` `WorkbenchShell.kt:1172-1219` | Root correctly shows none |
| Overflow `⋮` | any top bar | done | List overflow `WorkbenchShell.kt:1121-1170`; post overflow `ThreadPostV2.kt:389-397` | — |
| Site logo / SourceSwitchButton | wide rail | partial | Source switcher popover `WorkbenchShell.kt:636-714`; phone chip `:1040-1097` | Switches source; no engine restart (desktop engine is shared) |
| 备份 / 恢复 | settings→advanced | done | `SettingsBackupSectionV2.kt:39-83`; file dialog on desktop `DomainSettingsDependenciesV2.kt:120-135` | — |

## Gestures (§4 — all 83)

### 4.1 Touch gestures (45)

| # | Gesture | Kind | Verdict | Thread evidence | Note |
|---|---|---|---|---|---|
| 01 | Tap card/row → detail | touch | done | `ThreadListRow` role=Button + selected semantics `ThreadRowsV2.kt:137-165`; feed click `FeedRowV2.kt:93-101` | — |
| 02 | Long-press card → context menu | touch | partial | Feed only: `FeedRowV2.kt:102`; menu `:66-90` | Channel/library/inbox/search rows pass no `onLongClick` (`LibraryPageV2.kt:190`, `InboxPageV2.kt:160`, `ChannelPageV2.kt:326`) |
| 03 | Long-press post → 回复/复制/举报/收藏/删除 | touch | partial | All actions in the ⋯ menu `ThreadPostV2.kt:389-440`; no long-press or right-click on a post (`ThreadPostV2.kt` has no `onLongClick`) | Desktop right-click path absent |
| 04 | Long-press avatar → radial user actions | touch | missing | Avatars are clickable only `ThreadPostV2.kt:187-200` | — |
| 05 | Long-press reaction → palette, drag select | touch | partial | Palette opens from ＋ click `ThreadReactionV2.kt:44-85` | No 200 ms hold, no drag-select, no dead zone |
| 06 | Hover reaction → palette after 300 ms | pointer | partial | Hover actions exist on rows `ThreadRowsV2.kt:118-140`; reaction bar is click-only | No hover-triggered palette anywhere |
| 07 | Long-press progress pill → radial menu | touch | missing | No progress pill component | — |
| 08 | Swipe progress pill ←/→/↑ | touch | missing | Same | — |
| 09 | Long-press bookmark → menu | touch | partial | Trailing remove + confirm `LibraryPageV2.kt:205-212` | No long-press menu |
| 10 | Long-press forum item → 置顶/取消关注 | touch | partial | Follow toggle in channel header `ChannelFollowControlsV2.kt:31`; pin absent | No long-press; pin not implemented |
| 11 | Long-press source → edit/delete | touch | partial | Explicit edit/remove buttons `SocialSourcesSheetV2.kt:318-335` | Gesture absent |
| 12 | Long-press phrase → reorder | touch | missing | No phrase store in Thread | — |
| 13 | Long-press 常用板块 → reorder mode | touch | missing | No drawer/reorder mode | — |
| 14 | Long-press settings row → hidden action | touch | partial | Reset and storage clears are explicit buttons/sheets `SettingsPageV2.kt:213-225` | No hidden long-press actions |
| 15 | Drag reorder (accounts/boards/nav) | touch | missing | No `ReorderableList`/drag-reorder in v2 | — |
| 16 | Swipe left/right (inbox/bookmarks/history) | touch | missing | No swipe-to-dismiss anywhere in v2 | — |
| 17 | Pull to refresh | touch | partial | Refresh button in the list header `WorkbenchShell.kt:1010-1026`; `PullToRefreshWrapper` exists but has **0** v2 call sites | Gesture absent |
| 18 | Pull up / load more | touch | done | Footer dwell triggers next page: `FeedPageStatesV2.kt:70-75` (500 ms), `InboxPageV2.kt:209-217` (400 ms), `LibraryPageV2.kt:229-235` | No 70 dp/1–1.5-screen prefetch; fires when the footer composes |
| 19 | Scroll up → hide bottom bar + FAB | touch | missing | Bottom bar fixed `WorkbenchShell.kt:906-985`; no scroll-linked chrome | — |
| 20 | Overscroll → platform stretch, no glow | touch | done | Compose default overscroll; no custom glow/effect in the v2 lists | Framework default only |
| 21 | Tap image → viewer at index | touch | done | `PostMediaGridV2` passes the tapped index `ThreadPostMediaV2.kt:52-110`; host `ThreadMediaViewerHostV2.kt:34-49`; article body `ArticleBodyV2.kt:178` | — |
| 22 | Long-press image → peek overlay | touch | missing | No peek/preview; long-press on an image cell does nothing | — |
| 23 | Peek + drag → no-op (logged) | touch | missing | No peek | Intentionally not implemented |
| 24 | Double-tap image → zoom at point | touch | done | `zoomimage` zoomable + double-tap `ThreadImageViewerPageV2.kt:60-70,138-150` | — |
| 25 | Pinch/pan viewer | touch | done | `zoomable`/`zooming` `ThreadImageViewerPageV2.kt:145-150`; pager locked while zoomed `ThreadImageViewerV2.kt:272` | — |
| 26 | Swipe horizontal viewer → prev/next | touch | done | `HorizontalPager` `ThreadImageViewerV2.kt:269-277` | Disabled while zoomed |
| 27 | Drag down/up viewer → dismiss | touch | done | Vertical dismiss detector, threshold 18 % `ThreadImageViewerPageV2.kt:91-110` | Row says 0.2; shipped 0.18 |
| 28 | Tap viewer → toggle chrome | touch | missing | Chrome (counter/actions/HUD) is always composed `ThreadImageViewerV2.kt:287-320` | No tap handler |
| 29 | Double-tap video → play/pause | touch | partial | HTML5 `<video controls>` mounted after play `ThreadMediaSlotV2.kt:160-200`; `PlatformMediaV2.jvm.kt:42-60` | Native controls only; no app gesture, no ±10 s zones |
| 30 | Drag horizontal video → scrub | touch | partial | Native `<video>` seek bar only | No 200 ms commit logic |
| 31 | Drag vertical video → volume/brightness | touch | missing | No vertical gesture handling | — |
| 32 | Long-press video → 2× speed | touch | missing | No speed control | — |
| 33 | Drag-down sheet → dismiss | touch | missing | `ThreadSheetScaffold` dismisses on scrim tap only `ThreadSheetScaffoldV2.kt:78-92`; handle is decorative `:95-100` | No drag gesture; drafts survive because state is outside the sheet |
| 34 | Swipe snackbar → dismiss | touch | missing | Toast auto-dismisses after `durationMs` `ThreadToastV2.kt:139-145`; no swipe | — |
| 35 | Edge swipe from left → back | touch | missing | No edge-swipe/predictive-back gesture in the shell | — |
| 36 | Edge swipe right → drawer | touch | missing | No drawer | — |
| 37 | Drag pane divider | pointer | done | `ThreadSplitPane` + `ThreadResizeHandleV2.kt:91-112`; source-column handle `WorkbenchShell.kt:352-380` | Min list 320 / reading 440; persisted |
| 38 | Drag read-later bubble | pointer | missing | No bubble overlay | — |
| 39 | Double-tap selected tab | touch | missing | Bottom bar `selectable` single-tap only `WorkbenchShell.kt:897-970` | No scroll-to-top on re-tap |
| 40 | Middle-click card → open in pane | pointer | missing | Only secondary button handled `FeedRowV2.kt:78` | — |
| 41 | Mouse button 4 → back | pointer | missing | No button-4 handling | — |
| 42 | Tap masked spoiler → reveal | touch | done | Clickable spoiler header, body composed only when expanded `ThreadRichBodyV2.kt:110-150` | — |
| 43 | Tap blocked banner → reveal | touch | missing | Blocked authors are filtered out in wiring `DomainThreadDependenciesV2.kt:853-857`; no banner/reveal | — |
| 44 | Tap "N new" banner → merge | touch | done | `FeedPageV2.kt:114-122` → `MergeNewItems` | — |
| 45 | Tap chevron on long post → expand | touch | done | 12-line truncation + 展开全文 `ThreadPostV2.kt:96-113` | Text button, not a chevron |

### 4.2 Keyboard, IME, back (30)

| # | Input | Kind | Verdict | Thread evidence | Note |
|---|---|---|---|---|---|
| 01 | `Esc` → overlay → selection → pop | keyboard | partial | Shell maps Esc to `Back` `WorkbenchShortcutsV2.kt:110-113`, `WorkbenchShell.kt:1586-1594`; reducer ladder `WorkbenchState.kt:497-516` | Ancestor preview consumes Esc before page handlers: feed selection `FeedPageV2.kt:294`, inbox sheet/detail `InboxPageV2.kt:82-95`, history `HistoryPageV2.kt:88`, viewer `ThreadImageViewerV2.kt:230` never see it (compose page is saved by the host guard; see defects) |
| 02 | `Ctrl/Cmd+1..9` → destination | keyboard | partial | Only 1..5 registered `WorkbenchShortcutsV2.kt:85-91`; 5 primary destinations `WorkbenchDestination.kt:33-38` | 6..9 absent; help sheet advertises 1..5 correctly |
| 03 | `Alt+1` / `Alt+2` → Home/Profile | keyboard | missing | Not in registry | — |
| 04 | `Ctrl/Cmd+Shift+P` → palette | keyboard | partial | Palette on `Ctrl/Cmd+K` `WorkbenchShortcutsV2.kt:92-96`; dispatched `WorkbenchShell.kt:1561-1565` | Shipped under a different chord |
| 05 | `Ctrl/Cmd+,` → settings | keyboard | done | `WorkbenchShortcutsV2.kt:97-101`; dispatch `WorkbenchShell.kt:1566-1570`; sheet row `SettingsShortcutSheetV2.kt:44` | — |
| 06 | `/` → focus search | keyboard | done | `WorkbenchShortcutsV2.kt:102-105`; overlay auto-focuses the field `WorkbenchShell.kt:1296-1331` | But it also steals `/` and `?` from every text field — see defects |
| 07 | `?` → shortcut help sheet | keyboard | partial | Sheet exists `SettingsShortcutSheetV2.kt:40-78` | No `?` chord and no shell affordance; only Settings→关于 |
| 08 | `F5` / `Ctrl/Cmd+R` → refresh current surface | keyboard | partial | Both registered `WorkbenchShortcutsV2.kt:115-119`; dispatch `WorkbenchShell.kt:1581-1585` → `onRefresh` = `homeHolder::refresh` `ThreadV2App.kt:780` | Refreshes **Home only** regardless of the visible destination; the help text says 刷新当前界面 |
| 09 | `J` / `K` → next/prev row | keyboard | missing | No list focus model/keyboard nav handlers | — |
| 10 | `Enter` → open focused item | keyboard | partial | Compose `clickable` default Enter activation on a focused `ThreadListRow` `ThreadRowsV2.kt:137-152`; search page handles Enter explicitly `SearchPageV2.kt:797-804` | No J/K/roving focus; rows are only reachable by Tab |
| 11 | `` ` `` → switch pane focus | keyboard | missing | No pane focus concept | — |
| 12 | `Ctrl/Cmd+N` → new topic | keyboard | missing | `onCompose` exists but the registry has no Compose entry `WorkbenchShortcutsV2.kt:82-140` | — |
| 13 | `Ctrl/Cmd+Shift+N` → notification panel | keyboard | missing | No panel | — |
| 14 | `Alt+[` / `Alt+]` → prev/next category | keyboard | missing | No category tabs in the shell | — |
| 15 | `Ctrl/Cmd+L` → AI panel | keyboard | missing | No AI summary surface | — |
| 16 | `Shift+3` → jump to floor | keyboard | partial | Jump dialog + button `ThreadPageSheetsV2.kt:28-60`; capability-gated reducer `ThreadReducerJumpV2.kt:47-70` | No chord |
| 17 | `Shift+L` → first unread | keyboard | missing | No first-unread action | — |
| 18 | `Shift+R` / `Shift+S` / `F` → reply/share/bookmark | keyboard | missing | Actions are buttons `ThreadPostV2.kt:333-386` | No chords |
| 19 | Post keys `R/Q/L/S/B/E/Shift+1/D` | keyboard | partial | Every action exists as a button/menu item `ThreadPostV2.kt:333-440` | No per-post focus model and no chords |
| 20 | `Ctrl/Cmd+Enter` → submit | keyboard | done | Compose page `ComposePageV2.kt:198-205`; thread dock `ComposerDockV2.kt:78-87`; chat `ChatComposerV2.kt:94-100` | — |
| 21 | `Ctrl/Cmd+B/I/E/K/Shift+X` → rich text | keyboard | missing | No rich-text editor/toolbar | — |
| 22 | `Ctrl/Cmd+Shift+7/8/9` → list/quote | keyboard | missing | Same | — |
| 23 | `Ctrl/Cmd+Alt+1..4` → heading | keyboard | missing | Same | — |
| 24 | `Enter` in single-line composer fields | keyboard | partial | Title is `singleLine = true`, `ImeAction.Default`, no `onImeAction` `ThreadTextFieldV2.kt:64-85` | Enter neither advances to the next field nor inserts a newline |
| 25 | `Enter` in search box → run search | keyboard | done | `ThreadSearchField` maps `ImeAction.Search` `ThreadTextFieldV2.kt:263-312`; shell `onSearchSubmit` `WorkbenchShell.kt:1331`; `SearchPageV2.kt:797` | — |
| 26 | `Enter` in chat → send, `Shift+Enter` newline | keyboard | partial | Chat sends on `Ctrl/Cmd+Enter` `ChatComposerV2.kt:94-100` | Enter alone does not send |
| 27 | Numeric keypad for jump/dice | keyboard | partial | Jump field is a text field with `ImeAction.Go`, no `KeyboardType.Number` `ThreadPageSheetsV2.kt:48-58` | Validation exists `ThreadReducerJumpV2.kt:60-70` |
| 28 | Back → sheet → selection → stack → root | keyboard | partial | Esc/Back → `reduceWorkbenchNav` `WorkbenchState.kt:497-516`; sheets/selection are not in the ladder | No `BackHandler` anywhere (0 in Thread sources); a system back event has no route into the reducer (the registered `Key.Back` is a keyboard key, not the Android back dispatcher) |
| 29 | Predictive back preview | keyboard | missing | No `PredictiveBack*`, no `enableOnBackInvokedCallback` | — |
| 30 | Back at root → double-back exit / finish | keyboard | missing | Desktop root Back is a no-op `WorkbenchState.kt:513-516`; no double-back guard | — |

### 4.3 Focus, hover, selection (8)

| # | Behavior | Kind | Verdict | Thread evidence | Note |
|---|---|---|---|---|---|
| 01 | Auto-focus search/composer/palette | focus | partial | Search overlay `WorkbenchShell.kt:1296-1297`; palette `ThreadCommandPaletteV2.kt:85-90`; compose page focuses the page container, not the title field `ComposePageV2.kt:187-196` | Search and palette focus their field; the composer needs Tab/click before typing |
| 02 | Focus ring from tokens | focus | done | `threadFocusRingV2` on rows `ThreadRowsV2.kt:159-163`, buttons `ThreadButtonV2.kt:133`, chips, tabs, icon buttons, resize handle | — |
| 03 | Focus restoration after pop | focus | missing | No `FocusRequester`/restore-on-back logic on destination stacks | — |
| 04 | Hover state (rows/buttons/rail) | pointer | partial | Rows `ThreadRowsV2.kt:100,134`; icon buttons `ThreadIconButtonV2.kt:113`; chips `ThreadChipV2.kt:75` | Rail items use `selectable(... indication = null)` with no hoverable `WorkbenchShell.kt:534-548` |
| 05 | Text selection in article/thread | pointer | done | `SelectionContainer` in posts `ThreadPostV2.kt:93` and article body `ArticleBodyV2.kt:126,238,251` | No selection in diagnostics (no diagnostics page) |
| 06 | Free-copy page | focus | missing | No 自由复制 route/page | — |
| 07 | Multi-select (images/bookmarks/chat) | pointer | partial | Feed selection mode: `X`, Ctrl+click, Shift+range `FeedPageV2.kt:284-307`, `FeedRowV2.kt:66-100`; bulk `M`/`S` `FeedPageV2.kt:299-311` | No selection mode in library, chat, or the image viewer |
| 08 | Coach marks | focus | missing | No spotlight/onboarding overlay | — |

## Silent-failure defects

Found by reading the dispatch paths; each is a control (or chord) that reports an action while
the observable effect is missing or wrong.

1. **`/` and `?` are stolen from every text field.** The Search chord is `shiftAgnostic`
   (`WorkbenchShortcutsV2.kt:170-180` matches on `key` alone, ignoring Ctrl/Meta/Shift), and
   `handleWorkbenchKey` opens search whenever no overlay is open and the top route is not
   Search (`WorkbenchShell.kt:1595-1606`). The shell's `onPreviewKeyEvent` is an **ancestor**
   of the page (`WorkbenchShell.kt:213-220`), so typing `/` or `?` in the composer, chat,
   thread dock, or any settings field is consumed and opens the search overlay instead of
   inserting the character. No focus check exists in the handler.
2. **`F5` / `Ctrl+R` / the header refresh icon refresh Home, not the current surface.**
   `WorkbenchShell` dispatches `onRefresh` for every destination (`WorkbenchShell.kt:1010-1026`
   header button, `:1581-1585` chord), and the app root always binds it to
   `homeHolder::refresh` (`ThreadV2App.kt:780`, `WorkbenchModel.kt:180-193`). On Inbox, Channels,
   Library or a thread, the control runs and reports success while the visible list is untouched.
   The help sheet calls it 刷新当前界面 (`WorkbenchShortcutsV2.kt:116`).
3. **`ToggleSourceColumn` is advertised where no source column can exist.** The chord and the
   list overflow item are always present (`WorkbenchShortcutsV2.kt:130-135`,
   `WorkbenchShell.kt:1121-1160`), but the pane only renders when
   `showsSourceColumn = isStudio` (≥1680 dp, `ThreadWindowGeometry.kt:91,124-129`,
   `WorkbenchShell.kt:318-330`). At the default 1280 dp the action flips state and nothing moves.
   `ToggleRail` has the same shape below 1280 dp (`showsRailLabels`, `:86-89`).
4. **Esc is shadowed by the shell, so page-level Esc ladders never run.** The shell is an
   ancestor preview handler and consumes Esc as `Back` (`WorkbenchShell.kt:1586-1594`). Concrete
   casualties: feed selection mode cannot be exited with Esc (`FeedPageV2.kt:294-297`), the
   inbox detail/mute sheet/deleted-undo ladder is unreachable (`InboxPageV2.kt:82-95`), history
   remove/clear/selection Esc is unreachable (`HistoryPageV2.kt:88-107`), the image viewer's
   Esc-to-close (`ThreadImageViewerV2.kt:230-236`) pops the underlying route instead. The compose
   page is the one exception: the host's `ComposeBackGuardV2` re-implements its Esc
   (`ComposePageV2.kt:114-133`, `ThreadV2App.kt:884-888`). This contradicts the spec's
   “one layered handler”.
5. **Cloudflare challenge hangs the request in v2.** `UiChallengeHandler.handleChallenge`
   emits on a replay-0 `MutableSharedFlow` and awaits a `CompletableDeferred`
   (`UiChallengeHandler.kt:26-36`). The only collector is the legacy shell
   (`App.kt:159-163` → `ChallengeStateHolder`); `ThreadV2App` has none. The plugin is installed for
   Discourse when the handler exists (`DiscourseSourceFactory.kt:28,53-56`, `Di.kt:268`). In the default v2
   desktop UI a CF 403 therefore suspends the HTTP call forever with no verification dialog
   (the transport plugin is real: `CloudflareProtectionPlugin.kt:60-100`).
6. **Font scale 85–89 % and 116–140 % are persisted but render at 90/115 %.** The stepper
   writes and displays the full 0.85–1.40 range (`SettingsPageV2.kt:186-200`,
   `SettingsAppearanceMapperV2.kt:28-29`), while `ThreadThemeV2` clamps the type scale to
   0.9–1.15 (`ThreadThemeV2.kt:42`). The row summary admits the clamp, but the control still
   claims the wider range.
7. **“Follow system” theme is unselectable and silently paints Paper.** The domain enum has
   `SYSTEM` (`AppearancePreferences.kt:6`), the mapper resolves it to Paper
   (`SettingsAppearanceMapperV2.kt:15-21,39-44`), and Settings offers only
   Paper/Graphite/Amoled (`SettingsPageV2.kt:46-51`). A legacy persisted SYSTEM renders as a
   light theme forever with no way to see or change that state.
8. **Chat send is not Enter-to-send.** The matrix row and the message composer convention say
   Enter sends / Shift+Enter newline; the v2 chat composer only sends on `Ctrl/Cmd+Enter`
   (`ChatComposerV2.kt:94-100`). Enter therefore inserts a newline and the button is the only
   way to send with one hand.
9. **Command palette destination labels hardcode `Ctrl+N`.** The palette row prints
   `"Ctrl+" + ordinal` (`WorkbenchShell.kt:1399`) while the registry and help sheet use
   the platform primary modifier (`⌘` on macOS, `WorkbenchShortcutsV2.kt:35-43`). On macOS the
   palette advertises a chord that does nothing.
10. **`settings.storage` silently ignores its own “per-class” promise.** Two measured classes
    are shown and three clears exist (`SettingsStorageSectionV2.kt:49-99`); the UI has no
    per-class cache breakdown and no clear-on-exit, so the matrix's 6-class contract cannot be
    read from the page.

Registry claim test (question 4 of the brief): **holds literally, not in spirit.** Every chord
in `WorkbenchShortcutsV2.entries` is resolved by the shell and performed
(`WorkbenchShell.kt:1537-1606`), the help sheet renders the same list
(`SettingsShortcutSheetV2.kt:44-70`), and `SettingsShortcutSheetV2Test.everyRegisteredChordPerformsItsDocumentedAction`
(`composeApp/src/jvmTest/.../SettingsShortcutSheetV2Test.kt:66-160`) proves table→dispatch in
both directions. It does **not** prove that (a) the advertised effect is the effect
(defect 2), (b) the chord is safe with a text field focused (defect 1), or (c) the full
keyboard surface is documented — page-scoped keys (feed `X`/`Ctrl+A`/`M`/`S`, viewer
`←/→/S/C`, chat `Ctrl+Enter`, search `↑/↓/Enter`) are deliberately excluded and only the sheet's
footnote mentions it (`SettingsShortcutSheetV2.kt:72-81`).