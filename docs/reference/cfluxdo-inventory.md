# CFluxDo → Thread Reference Inventory

Auditor: Reference Auditor C. Read-only pass over `/home/jichang/workspace/github/0-saniou/CFluxDo` at the checked-out revision (`pubspec.yaml` version `1.3.4+2026111712`, Flutter `>=3.47.4`, Dart `^3.13.0`). No existing Thread document was used as evidence; every claim below is anchored to CFluxDo source. Thread terminology (`Source`, `SourceCapabilities`, `PostingConnector`, `SourceType.DISCOURSE`) is only used for the absorption mapping in §8.

## 0. Snapshot and method

| Metric | Value | Source |
|---|---|---:|
| Dart files under `lib/` | 956 | `find lib -name '*.dart'` |
| Dart LOC under `lib/` | 333,089 | `wc -l` over `lib/**/*.dart` |
| Page files | 124 | `lib/pages/` |
| Reusable widget files | 341 | `lib/widgets/` |
| Service files | 257 | `lib/services/` |
| Riverpod provider files | 75 | `lib/providers/` |
| `Page`/`Screen`/`Sheet`/`Dialog`/`View` classes | 178 unique names | class-name scan |
| `MaterialPageRoute` call sites | 178 | `grep -c` |
| `showAppBottomSheet` call sites | 63 | `grep -c` |
| `showAppDialog`/`showDialog` call sites | 28 (138 textual references) | `grep -c` |
| Rust `core/doh_proxy` LOC | 21,804 | `src/*.rs` + `src/bin/*.rs` |
| `packages/fluxdo_render` Dart LOC | 48,999 | `packages/fluxdo_render/lib` |
| Discourse endpoint literals in service | 164 unique strings / 200 occurrences | `lib/services/discourse/_*.dart` |
| Distinct `https://` hosts in Dart | 38 | host scan |

Method: directory walk, endpoint extraction from `_dio` call sites, public API signature extraction, route/`Navigator` scan, widget class doc-comment scan, gesture-handler scan, theme-token read, and targeted reads of every subsystem named in the brief. Line numbers are the checked-out revision's lines.

---

## 1. Module graph

### 1.1 Process and shell

| Layer | Entry / anchor | Responsibility | Notes |
|---|---|---|---|
| Bootstrap | `lib/main.dart:204` `FluxdoWidgetsBinding.ensureInitialized()`; `lib/main.dart:568-575` `Catcher2(rootWidget: ProviderScope(...))` | Crash capture, DI root, global services | `lib/main.dart` is 1,843 lines and owns app-wide lifecycle, deep links, startup dialogs, global shortcut handler, memory-pressure hooks. |
| App widget | `lib/main.dart:806` `MainApp` | Theme resolution (`UiStyle`), locale, `MaterialApp`, root overlay stack, desktop keyboard handler, Android window-inset repair | `home: OnboardingGate(child: PreheatGate(child: MainPage()))` (`lib/main.dart:986`). |
| Shell | `lib/main.dart:1018` `MainPage` + `lib/widgets/layout/adaptive_scaffold.dart:30` `AdaptiveScaffold` | Bottom nav ↔ navigation rail, IndexedStack tab persistence, notification side panel, category drawer | Rail shown when `Responsive.showNavigationRail` or VS Code style (`lib/widgets/layout/adaptive_scaffold.dart:60-66`). Bottom bar hidden only during pane projection. |
| Navigation registry | `lib/navigation/nav_entry_registry.dart:27`; `lib/navigation/nav_action_bus.dart:186` | Declarative tabs/panels, stable IDs, reorderable bottom bar | IDs: `home`, `profile`, `bookmarks`, `history`, `drafts`, `notifications`, `messages`, `chat`, `seeking`, `browser`. `home`/`profile` locked. |
| Route model | `MaterialPageRoute` (178 sites); no GoRouter/named-route table | Imperative push + master-detail panes | Only nested navigators: settings detail (`lib/pages/settings_page.dart:139`) and user-card menu (`lib/widgets/user/user_card.dart:257`). |
| Startup | `lib/services/startup/app_startup.dart:14` phases, `:166` `AppStartup`; `lib/widgets/preheat_gate.dart:27`; `lib/widgets/onboarding_gate.dart` | Session verdict, preload, post-login tasks, resume-from-background | `PreheatGate` shows staged status (`lib/widgets/preheat_gate.dart:300`) with "why slow" reasons. |
| Onboarding | `lib/pages/onboarding_page.dart:13` | 5-stage staggered entrance, guest/login/network entries | Deep-link/email login initialized here (`lib/pages/onboarding_page.dart:30-38`). |
| Global services | `lib/services/site_context.dart`, `lib/config/forum_site.dart:3`, `lib/services/migration_service.dart`, `lib/services/data_management/data_backup_service.dart` | Two-site identity (linux.do / idcflare.com), per-site storage keys, migration/backup | `ForumSite` enum encodes base URL, host, CF verification path (`lib/config/forum_site.dart:4-17`). |

### 1.2 State (Riverpod)

All state is Riverpod 3 (`pubspec.yaml:41`), largely `Notifier`/`AsyncNotifier` plus legacy `StateNotifier` in navigation and a few features.

| Cluster | Providers | Responsibility |
|---|---|---|
| Core DI | `lib/providers/core_providers.dart`, `lib/providers/discourse_providers.dart`, `lib/providers/preferences_provider.dart`, `lib/providers/theme_provider.dart`, `lib/providers/locale_provider.dart`, `lib/providers/connectivity_provider.dart` | Session/service singletons, `AppPreferences` (the real settings model, `lib/providers/preferences_provider.dart:95`), theme/locale/network state |
| Topic list | `lib/providers/topic_list/` (`lib/providers/topic_list/filter_provider.dart:7` `TopicListFilter`), `lib/providers/topic_session_provider.dart`, `lib/providers/topic_detail_provider.dart` | Filters `latest/new/unread/unseen/top/hot`, `NewSubset`, sort order, per-tab pagination + tracking state |
| Topic detail | `lib/providers/topic_detail/`, `lib/providers/topic_detail_provider.dart`, `lib/providers/topic_toc_provider.dart`, `lib/providers/topic_search_provider.dart`, `lib/providers/nested_topic_provider.dart`, `lib/providers/nested_reading_provider.dart` | Post stream, view modes, AI panel, TOC, in-topic search, nested tree/read position |
| Master-detail stack | `lib/providers/selected_topic_provider.dart` | Stacked pane state is the single source of truth; width is only a projection |
| Navigation | `lib/navigation/nav_action_bus.dart` | `NavActionEvent` (scroll-to-top/refresh), `NavDestinationRequest`, scroll progress per tab |
| Chat | `lib/providers/chat/` (`lib/providers/chat/chat_channels_provider.dart`, `lib/providers/chat/chat_messages_provider.dart`, `lib/providers/chat/chat_typing_provider.dart`, `lib/providers/chat/chat_notification_alert_provider.dart`) | Channel list/unread, message windows, typing, local notification alerts |
| MessageBus | `lib/providers/message_bus/` (`lib/providers/message_bus/topic_channel_provider.dart`, `lib/providers/message_bus/notification_providers.dart`, `lib/providers/message_bus/session_channel_providers.dart`, `lib/providers/message_bus/pm_tracking_providers.dart`, `lib/providers/message_bus/topic_tracking_providers.dart`) | Topic/reaction/presence channels, `/notification/{id}`, `/notification-alert/{id}`, logout/DND/category channels, PM tracking |
| Bookmarks | `lib/providers/bookmarks_repository.dart`, `lib/providers/bookmark_sync_controller.dart`, `lib/providers/bookmarks_reconciler.dart`, `lib/providers/bookmark_name_suggestions_provider.dart` | Hive-backed snapshot + server reconciliation + name facets |
| Local reading | `lib/providers/read_later_provider.dart`, `lib/providers/web_bookmark_provider.dart`, `lib/providers/web_history_provider.dart`, `lib/providers/export_history_provider.dart` | SharedPreferences/Hive local lists |
| Composer | `lib/providers/draft_store_provider.dart`, `lib/services/local_draft_store.dart`, `lib/services/drafts_signal.dart` | Local + server draft merge, per-account keys |
| Stores | `lib/providers/ld_store_providers.dart`, `lib/providers/cdk_providers.dart`, `lib/providers/ldc_providers.dart` | LD士多, CDK, LDC reward state |
| AI | `lib/providers/ai_translation_provider.dart`, `lib/providers/ai_post_review_provider.dart`, `packages/ai_model_manager` | Model selection, translation/review streams |
| UI prefs | `lib/providers/shortcut_provider.dart`, `lib/providers/pinned_categories_provider.dart`, `lib/providers/sidebar_sections_provider.dart`, `lib/providers/search_settings_provider.dart`, `lib/providers/app_icon_provider.dart`, `lib/providers/render_crash_provider.dart` | Keyboard bindings, pinned categories, custom sidebar, search defaults, icon pack, render fallback |
| Notifications | `lib/providers/notification_list_provider.dart`, `lib/providers/recent_notifications_provider.dart` | Paged notification list + quick-panel recent slice |

### 1.3 Services

`lib/services/` is split by concern, not by page.

| Group | Files | Responsibility |
|---|---|---|
| Discourse API | `lib/services/discourse/discourse_service.dart` + 23 `part` files (`_auth`, `_login`, `_topics`, `_posts`, `_users`, `_search`, `_notifications`, `_uploads`, `_voting`, `_presence`, `_categories`, `_utils`, `_drafts`, `_templates`, `_nested`, `_policy`, `_revisions`, `_onebox`, `_reviewables`, `_assign`, `_chat`, `_sidebar_sections`, `_mini_apps`) | One `DiscourseService` mixin-composed facade; 6,756 LOC |
| Networking | `services/network/` (60 files) | Dio factory/kinds, adapters, interceptors, CF, cookies, DoH, gateway, recovery, health, proxy, rate limit |
| Local gateway | `services/network/doh_proxy/` (13 files) + `core/doh_proxy` | FFI/process lifecycle, certs, status, DNS cache, select state |
| Auth/session | `lib/services/auth_session.dart`, `lib/services/auth_issue_notice_service.dart`, `session/`, `lib/services/user_api_key_service.dart`, `lib/services/user_api_key_login_flow.dart`, `lib/services/login_ready_coordinator.dart`, `lib/services/qr_login_service.dart` | `_t` authority, healing, User API Key OAuth, QR handoff, login finalization |
| CF | `lib/services/cf_challenge_service.dart`, `lib/services/cf_clearance_authority.dart`, `lib/services/cf_clearance_refresh_service.dart`, `lib/services/cf_verification_round.dart`, `lib/services/browser_trust_coordinator.dart`, `lib/services/cf_challenge_logger.dart`, `services/network/cf/` | Challenge detection, one-round locking, WebView verification, clearance ledger, cookie-bound browser trust |
| Accounts | `lib/services/accounts/account_store.dart`, `lib/services/accounts/account_switcher.dart`, `lib/services/accounts/account_verification.dart` | Up to 5 saved accounts/site, cookie snapshot in OS secret store, switch verification |
| Content | `lib/services/discourse_cook_service.dart`, `lib/services/html_parse_service.dart`, `lib/services/topic_excerpt_service.dart`, `lib/services/topic_preview_preloader.dart`, `lib/services/highlighter_service.dart`, `emoji_*`, `sticker_*` | Discourse markdown-it cook via QuickJS, HTML chunking, excerpt/image prewarm, syntax highlight, emoji/sticker catalogs |
| Media | `services/media/`, `services/media_transcoder/`, `lib/services/image_cache_write_queue.dart`, `lib/services/blob_image_cache.dart`, `avif_*`, `lib/services/download_service.dart`, `lib/services/download_request_queue.dart` | Compression/transcode, AVIF, byte-addressed image cache, download queue/priorities |
| Drafts | `lib/services/draft_controller.dart`, `lib/services/local_draft_store.dart`, `lib/services/drafts_signal.dart` | Debounced save, sequence conflict handling, offline cache |
| Stores/OAuth | `ld_store/`, `lib/services/cdk_api_service.dart`, `lib/services/cdk_oauth_service.dart`, `lib/services/ldc_oauth_service.dart`, `lib/services/oauth_flow_helper.dart`, `lib/services/oauth_session_client.dart` | Third-party storefront, CDK, LDC reward |
| AI/Notion | `lib/services/ai_translation_service.dart`, `lib/services/ai_post_review_service.dart`, `services/notion/` | OpenAI-compatible providers, guideline review, Notion block export |
| Platform | `lib/services/local_notification_service.dart`, `lib/services/background/background_notification_service.dart`, `lib/services/windows_webview_environment_service.dart`, `lib/services/linux_webview_render_service.dart`, `lib/services/app_background_service.dart` | Notifications, foreground service, WebView2/WPE environments |
| Diagnostics | `lib/services/app_logger.dart`, `log/`, `lib/services/network_logger.dart`, `lib/services/screen_track.dart`, `lib/utils/frame_jank_monitor.dart`, `lib/services/startup/startup_timeline.dart` | JSONL logs, ring buffers, jank spans, startup timeline |

### 1.4 Packages (workspace)

| Package | Path | Role |
|---|---|---|
| `fluxdo_render` | `packages/fluxdo_render` | Custom post renderer: HTML chunker, paragraph parser, inline flattener, Node model, selection engine, virtualized render, rich editor kernel (`lib/src/editor/`), semantic document codec |
| `common_ui` | `packages/common_ui` | Swipe-dismissible popup menus, glass surfaces, desktop scroll behavior, predictive-back Cupertino transitions |
| `m3e_ui` | `packages/m3e_ui` | Material 3 Expressive: motion tokens, wavy progress, M3E refresh, segmented cards, FAB menu |
| `app_icons` | `packages/app_icons` | Single icon vocabulary (`Symbols` + custom painters) |
| `enhanced_cookie_jar` | `packages/enhanced_cookie_jar` | Richer cookie metadata/persistence |
| `extended_image_lite` | `packages/extended_image_lite` | Gesture zoom/pan, gallery page view, drag-to-dismiss slide page |
| `pangutext` | `packages/pangutext` | CJK/Latin spacing |
| `paper_shaders` | `packages/paper_shaders` | GPU grain-gradient backgrounds |
| `ai_model_manager` | `packages/ai_model_manager` | Provider/model config UI + secure key storage |
| `flutter_inappwebview_linux/windows` | `packages/…` | Desktop WebView backends (WPE / WebView2) |

### 1.5 Rust `core/doh_proxy`

| Module | File | Responsibility |
|---|---|---|
| Public config | `core/doh_proxy/src/lib.rs:151` `ProxyConfig` | 40+ fields: DoH/ECH endpoints, bootstrap IPs, tokens, IPv6 mode, upstream proxy, gateway/MITM switches, routes/atlas/select seeds, cfhub reporting, browser-TLS fingerprint |
| Proxy server | `core/doh_proxy/src/proxy.rs:1-13`, `:406-430` | CONNECT tunnel vs MITM; gateway plain-HTTP reverse proxy; h2 MITM; MITM scope |
| DNS | `core/doh_proxy/src/dns.rs` (4,272 LOC) | DoH resolver, bootstrap, ECH HTTPS records, cache, per-provider quirks |
| ECH/TLS | `core/doh_proxy/src/ech.rs`, `core/doh_proxy/src/tls_crypto.rs`, `core/doh_proxy/src/browser_tls.rs` | ECH ClientHello, retry_configs key rotation, WebView ClientHello replication |
| Selector | `core/doh_proxy/src/select.rs` (5,432 LOC) | Candidate gathering, racing, sticky winner, ECH key pool, atlas, custom nodes, cfhub reports |
| Edge pin | `core/doh_proxy/src/edge_pin.rs` | Pins covered hosts to winner IP/family; failure thresholds |
| Probe | `core/doh_proxy/src/probe.rs:343-395` | TCP → TLS1.3+ECH (inner SNI `linux.do`) → `GET /cdn-cgi/trace`; pass only if `h=linux.do` |
| CF net table | `core/doh_proxy/src/cfnet.rs:20-51` | Cloudflare IPv4/IPv6 CIDRs, skip `104.16.0.0/15`, weighted random sampling |
| Upstream pool | `core/doh_proxy/src/upstream_pool.rs`, `core/doh_proxy/src/upstream.rs` | h1/h2 lanes, SOCKS5/Shadowsocks/HTTP upstream, replay |
| FFI | `core/doh_proxy/src/ffi.rs` | `doh_proxy_start_with_config_json`, lookup, status, select state, accel update, cert leaf, etc. |
| Desktop bin | `core/doh_proxy/src/main.rs`, `presets/*.json` | Standalone proxy; Chrome 149 / WebView 133 TLS presets |

### 1.6 Android / desktop platform layer

| Platform | Evidence | Behavior |
|---|---|---|
| Android manifest | `android/app/src/main/AndroidManifest.xml:1-190` | Notifications, camera (QR), record audio, install APK, foreground data-sync service, Credential Manager origin, deep links for `/t/`, `/u/`, `/session/email-login/`, `fluxdo://`, `discourse://`, icon aliases, HCPP, FileProvider, `SiteRestartActivity` |
| Android native | `android/app/src/main/kotlin/com/github/lingyan000/fluxdo/` | `MainActivity`, `FairMemoryReceiver`, `PublicFileChannel`, `InteractiveKeyboardChannel`, `MediaTranscodeChannel`, `RenderCrashDetector`, `SiteRestartActivity`, `ConversationShortcutChannel` |
| Windows | `windows/`, `packages/flutter_inappwebview_windows`, `docs/desktop/linux-design.md` §3b | WebView2 environment, device-CA SPKI trust, window after first frame |
| Linux | `linux/runner/my_application.cc`, `packages/flutter_inappwebview_linux`, `docs/desktop/linux-design.md` | GTK window, WPE WebKit, no https hijack, per-host leaf pinning |
| Desktop chrome | `lib/widgets/layout/vscode_*`, `lib/widgets/layout/master_detail_layout.dart`, `lib/widgets/layout/pane_filmstrip.dart` | Activity bar, status bar, terminal reply pane, resizable panes, filmstrip |

---

## 2. Network / API inventory

### 2.1 Transport stack

`DiscourseDio.create()` (`lib/services/network/discourse_dio.dart:124`) builds every client with one of six explicit kinds (`lib/services/network/discourse_dio.dart:33-120`):

| Kind | Scheduled | Freeze during CF | Recovery | CF recovery | Network log | Used by |
|---|---:|---:|---:|---:|---:|---|
| `api` | yes | yes | yes | yes | yes | Main forum API |
| `longPoll` | no | no | yes | yes | yes | MessageBus (`/message-bus/.../poll`) |
| `download` | no | no | yes | no | yes | File downloads |
| `media` | no | no | no | no | no | Images/avatars/emoji/stickers |
| `probe` | no | no | no | no | yes | Connectivity checks |
| `external` | no | no | yes | no | yes | LD士多 etc. |

Interceptors in order (`lib/services/network/discourse_dio.dart:151-260`): cross-site guard → `SessionGuardInterceptor` → `RequestSchedulerInterceptor` (3 concurrent / 6 per 3 s by default, `lib/services/network/request_scheduler_config.dart:6-15`) → `RecoveryCoordinator` (session heal → BAD CSRF refresh/replay → 429 wait → transient retry) → `AppCookieManager` → redirect handling → `CfChallengeInterceptor` → error → network log.

Headers (`lib/services/network/interceptors/request_header_interceptor.dart:26-140`):
- `User-Agent`: sanitized real WebView UA (`lib/constants.dart:56-395`); desktop WebView2/WPE UA; Android removes `wv` and `Version/4.0`.
- `Accept-Language`: Chromium-compatible expansion from system locales (`lib/constants.dart:242-290`).
- `sec-ch-ua*`: low-entropy triple only when real Android WebView UA is known (`lib/constants.dart:335-351`).
- `X-CSRF-Token`: fetched from `GET /session/csrf` before non-GET if missing; write is cancelled if unavailable (`lib/services/network/interceptors/request_header_interceptor.dart:48-105`); BAD CSRF clears token (`lib/services/network/cookie/csrf_token_service.dart:96-110`).
- `Origin`/`Referer`/`Sec-Fetch-Dest|Mode|Site` only for XHR, Origin omitted on GET/HEAD (`lib/services/network/interceptors/request_header_interceptor.dart:108-135`).
- `Discourse-Present: true` when user is active (`lib/services/network/interceptors/request_header_interceptor.dart:122-140`).

Redirect policy: `followRedirects: false`, manual `RedirectInterceptor` so cookies are not written to redirect targets; CDN short URLs / upload URLs resolved separately.

### 2.2 Auth, session, cookies, CF

| Concern | Implementation | Evidence |
|---|---|---|
| Session cookies | `_t` and `_forum_session`; host-only normalization; `_t` expiry repair | `lib/services/network/cookie/cookie_jar_service.dart:38-90`, `:713-765` |
| Other cookies | `cf_clearance`, `_cfuvid`, `auth.session-token` (Connect), `h_captcha_temp_id`; per-account cookie snapshot | `lib/services/network/cookie/cookie_jar_service.dart:62-88`; `lib/services/accounts/account_store.dart:110-138` |
| Cookie deletion guard | 2xx + `discourse-logged-out` blocks; 2xx silent `_t` deletion deferred to probe; 4xx applies | `lib/services/network/cookie/app_cookie_manager.dart:36-70` |
| `_t` authority | Server probe decides between jar/WebView variants; sweep then nuclear reset | `lib/services/session/session_token_authority.dart`, `lib/services/network/recovery/session_heal_policy.dart:98-110` |
| Login (WebView) | JS performs `POST /session.json`, cookies synced then `finalizeNativeLoginSuccess` | `lib/pages/webview_login_page.dart:310-1001`; `lib/services/discourse/_login.dart:180-274` |
| Native login (legacy) | `POST /hcaptcha/create.json` then `POST /session.json`, TOTP `second_factor_token` | `lib/services/discourse/_login.dart:15-110` |
| Browser OAuth / User API Key | `GET /user-api-key/new` in system browser → `discourse://auth_redirect?payload=…&oneTimePassword=…`; RSA-OAEP payload; `POST /user-api-key`; silent `POST /user-api-key/otp`; `POST /user-api-key/revoke` | `lib/services/user_api_key_service.dart:21-645`; `lib/services/user_api_key_login_flow.dart:16-84` |
| QR login | Encodes API key + OTP + username + expiry into QR; scanning redeems OTP and revokes shared key | `lib/services/qr_login_service.dart:27-330`; `lib/pages/qr_login_scan_page.dart:19`; `lib/widgets/auth/qr_login_sheet.dart:47` |
| Account switching | ≤5 accounts/site; display metadata + cookies in OS secret store; probe after switch | `lib/services/accounts/account_store.dart:76-170`; `lib/services/accounts/account_switcher.dart:152-443` |
| Logout | `DELETE /session/{username}`; optional API call; preserve `cf_clearance` | `lib/services/discourse/_auth.dart:1440-1560`; `lib/services/network/cookie/cookie_jar_service.dart:808-815` |
| CF detection | Single classifier: `cf-mitigated: challenge` any status; else 403/429/503 + HTML + `cf_chl_opt` / `challenge-platform` / "Just a moment" | `lib/services/network/cf/cf_challenge_classifier.dart:25-100` |
| CF recovery | 1 stale-value replay → 2 register in-place hit → 3 swap WebView value → 4 one verification round → 5 compatibility-mode replay → 6 cool down host | `lib/services/network/cf/cf_challenge_recovery.dart:110-395` |
| Verification UI | In-app WebView, Turnstile, draggable floating pill, manual/auto modes, one round at a time | `lib/services/cf_challenge_service.dart:51-120`; `lib/services/cf_verification_round.dart`; `lib/widgets/draggable_floating_pill.dart` |
| Clearance ledger | Per-host in-place value, effectiveness, cooldown | `lib/services/cf_clearance_authority.dart`; `lib/services/cf_clearance_refresh_service.dart` |
| Compatibility mode | Route main-host API through WebView HTTP adapter (true Chrome TLS); excludes CDN subdomains and `/message-bus/`; persistent or session-only | `lib/services/network/webview/webview_adapter_settings_service.dart:12-110`; `lib/services/network/adapters/platform_adapter.dart` |
| Browser trust | Headless WebView session bootstrap and cookie push | `lib/services/browser_trust_coordinator.dart`; `lib/services/network/cookie/webview_cookie_priming.dart`, `lib/services/network/cookie/webview_cookie_push.dart` |
| Session verdict | Native preload vs WebView preload path, source enum | `lib/services/startup/app_startup.dart:35-75`; `lib/services/discourse/session_check_verdict.dart` |
| Session probe | `GET /session/current.json` (cache-busting `_`), `skipAuthCheck`/`skipCsrf`; validates jar/WebView cookie candidates and current user | `_auth.dart:372-420`, `:521-545`, `:1265`; verdict classifier `lib/services/discourse/session_check_verdict.dart` |

### 2.3 Discourse API endpoints

All paths are relative to `AppConstants.baseUrl` (`https://linux.do` or `https://idcflare.com`, `lib/config/forum_site.dart:4-17`). Caller = public service method; implementation is the cited part file.

#### Site, categories, tags, sidebar

| Method + path | Purpose | Key params / body | Caller |
|---|---|---|---|
| `GET /site.json` | Categories, tag groups, site settings, limits | — | `getCategories`, `getSiteTagGroups`, `canTagTopics`, limit getters (`lib/services/discourse/_categories.dart:6-140`) |
| `GET /c/{slug}.json` | Category by slug (without `/l/{filter}`) | — | `getCategoryTopics` (`lib/services/discourse/_topics.dart:281`) |
| `GET /tags.json` | All tags | — | `getTags` (`lib/services/discourse/_categories.dart:19`) |
| `POST /category/{id}/notifications` | Category notification level | `notification_level` | `setCategoryNotificationLevel` (`lib/services/discourse/_categories.dart:142`) |
| `GET/PUT /tag/{tag}/notifications.json` | Tag notification level | `notification_level` | `get/setTagNotificationLevel` (`lib/services/discourse/_categories.dart:151-175`) |
| `GET /sidebar_sections.json` | Custom sidebar sections | `background` | `getSidebarSections` (`lib/services/discourse/_sidebar_sections.dart:10`) |
| `POST/PUT/DELETE /sidebar_sections[/{id}].json` | Create/update/delete custom section | `title`, `links[]`, removed links | `create/update/deleteSidebarSection` (`lib/services/discourse/_sidebar_sections.dart:29-90`) |

#### Topic lists

| Method + path | Purpose | Key params | Caller |
|---|---|---|---|
| `GET /latest.json` | Latest feed / batch by IDs | `page`, `order`, `ascending`, `topic_ids` | `getLatestTopics`, `getTopicsByIds` (`lib/services/discourse/_topics.dart:7-45`) |
| `GET /new.json` | New topics | `page`, `order`, `ascending`, `subset=topics\|replies` | `getNewTopics` (`lib/services/discourse/_topics.dart:120`) |
| `GET /unread.json`, `/unseen.json` | Unread / unseen | `page`, `order`, `ascending` | `lib/services/discourse/_topics.dart:137-167` |
| `GET /hot.json`, `/top.json` | Hot / top | `page`, `period` on filtered top | `lib/services/discourse/_topics.dart:169-278` |
| `GET /c/{slug}/{id}/l/{filter}.json` | Category feed | `page`, `period`, `order`, `ascending`, `tags[]`, `subset` | `getFilteredTopics` (`lib/services/discourse/_topics.dart:46-118`) |
| `GET /c/{parent}/{slug}/{id}/l/{filter}.json` | Subcategory feed | same | same |
| `GET /tag/{tag}/l/{filter}.json` | Tag feed | `tags[]`, `match_all_tags=true` | same |
| `GET /{filter}.json` | Generic filter | `page` | same |
| `PUT /topics/reset-new.json` | Dismiss new | `category_id` | `dismissNewTopics` (`lib/services/discourse/_topics.dart:367`) |
| `PUT /topics/bulk.json` | Dismiss unread | `topic_ids`, `operation` | `dismissUnreadTopics` (`lib/services/discourse/_topics.dart:387`) |

#### Topic detail and topic actions

| Method + path | Purpose | Key params / body | Caller |
|---|---|---|---|
| `GET /t/{id}.json` | Full topic, post stream, details, polls, suggested | `post_number`, `track_visit`, `filter`, `username_filters`, `filter_top_level_replies` | `getTopicDetail` (`lib/services/discourse/_topics.dart:186`) |
| `GET /t/{slug}.json` | Resolve by slug | `post_number`, `track_visit` | `getTopicDetailBySlug` (`lib/services/discourse/_topics.dart:220`) |
| `GET /t/{id}/posts.json` | Post window by IDs / position | `post_ids[]`, `post_number`, `asc`, `include_suggested` | `getPosts`, `getPostsByNumber` (`lib/services/discourse/_topics.dart:246-270`) |
| `GET /posts/by_number/{topicId}/{postNumber}.json` | Single post by floor | — | `getPostByNumber` (`lib/services/discourse/_posts.dart:137`), first-post cooked (`lib/services/discourse/_topics.dart:670`) |
| `POST /posts.json` | Create topic / reply / PM | `title`, `raw`, `category`, `tags[]`, `archetype`, `draft_key`, `featured_link`, `create_as_post_voting`, `topic_id`, `reply_to_post_number`, `target_recipients` | `createTopic` (`lib/services/discourse/_topics.dart:289`), `createReply` (`lib/services/discourse/_posts.dart:11`), `createPrivateMessage` (`lib/services/discourse/_utils.dart:54`) |
| `PUT /t/-/{id}.json` | Edit title/category/tags | `title`, `category_id`, `tags[]` | `updateTopic` (`lib/services/discourse/_topics.dart:510`) |
| `DELETE /t/{id}/timings.json?last=1` | Mark topic unread | `all` | `markTopicUnread` (`lib/services/discourse/_topics.dart:405`) |
| `POST /t/{id}/notifications` | Subscribe level | `notification_level` | `setTopicNotificationLevel` (`lib/services/discourse/_topics.dart:412`) |
| `POST /t/{id}/invite.json`, `/invite-group.json` | Add PM participant | `user_email`/`group_name` | `lib/services/discourse/_topics.dart:454-490` |
| `PUT /t/{id}/remove-allowed-user.json`, `/remove-allowed-group.json` | Remove PM participant | `username` / `group_name` | `lib/services/discourse/_topics.dart:421-452` |
| `PUT /t/{id}/archive-message.json`, `/move-to-inbox.json` | PM archive toggle | — | `lib/services/discourse/_topics.dart:492-508` |
| `GET /n/topic/{id}.json`, `/context/{post}.json`, `/children/{post}.json` | Nested/tree replies | `sort=old`, `page`, `depth`, `track_visit` | `lib/services/discourse/_nested.dart:6-63` |
| `GET /discourse-ai/summaries/topic/{id}`, `/summarization/t/{id}` | AI topic summary | stream | `lib/services/discourse/_topics.dart` (summary watchers) |
| `GET /discourse_templates`, `POST /discourse_templates/{id}/use` | Topic templates | — | `lib/services/discourse/_templates.dart:6-33` |

#### Posts, reactions, solutions, boosts
| Method + path | Purpose | Key body | Caller |
|---|---|---|---|
| `GET /posts/{id}.json` | Post detail + raw/cooked | — | `getPost`, `getPostRaw` (`lib/services/discourse/_posts.dart:151-168`) |
| `PUT /posts/{id}.json` | Edit post | `post[raw]`, `edit_reason` | `updatePost` (`lib/services/discourse/_posts.dart:170`) |
| `DELETE /posts/{id}.json`, `PUT /posts/{id}/recover.json` | Delete / restore | — | `lib/services/discourse/_posts.dart:401-418` |
| `GET /posts/{id}/cooked.json` | Re-cook HTML | — | `getPostCooked` (`lib/services/discourse/_posts.dart:431`) |
| `GET /posts/{id}/replies`, `/reply-ids.json`, `/reply-history` | Reply tree / history | `after` | `lib/services/discourse/_posts.dart:121-145`; `post_replies_sheet` |
| `POST /post_actions` | Like (`post_action_type_id=2`) or flag | `id`, `post_action_type_id`, `message` | `likePost`, `flagPost` (`lib/services/discourse/_posts.dart:75-103`, `:316`) |
| `DELETE /post_actions/{postId}` | Unlike | — | `unlikePost` (`lib/services/discourse/_posts.dart:88`) |
| `GET /post_action_types.json` | Flag reasons | — | `lib/services/discourse/_posts.dart:339` |
| `PUT /discourse-reactions/posts/{id}/custom-reactions/{reaction}/toggle.json` | Toggle reaction | path reaction | `toggleReaction` (`lib/services/discourse/_posts.dart`) |
| `GET /discourse-reactions/posts/{id}/reactions-users.json` | Reaction users | `reaction_id` | `lib/services/discourse/_posts.dart` |
| `POST /solution/accept`, `/solution/unaccept`, `/solution/shared_issue` | Solved plugin | `post_id`, `topic_id` | `lib/services/discourse/_posts.dart:358-399` |
| `POST /discourse-boosts/posts/{id}/boosts` | Create boost | `raw` | `createBoost` (`lib/services/discourse/_posts.dart:467`) |
| `GET/DELETE /discourse-boosts/boosts/{id}` | Fetch/delete boost | — | `lib/services/discourse/_posts.dart:477-486` |
| `POST /discourse-boosts/boosts/{id}/flags` | Report boost | `flag_type_id`, `message` | `lib/services/discourse/_posts.dart:488` |
| `GET /discourse-boosts/users/{username}/boosts-given.json` | User boosts | `before_boost_id` | `lib/services/discourse/_users.dart:207` |
| `POST /clicks/track` | Outbound click analytics | `url`, `post_id` | `lib/services/discourse/_posts.dart` |
| `GET /onebox`, `/inline-onebox` | Link preview HTML | `url` | `lib/services/discourse/_onebox.dart:9-76` |

#### Bookmarks, read state, drafts
| Method + path | Purpose | Key body | Caller |
|---|---|---|---|
| `POST /bookmarks.json` | Bookmark topic/post/chat message | `bookmarkable_id`, `bookmarkable_type=Topic\|Post\|ChatMessage`, `name`, `reminder_at`, `auto_delete_preference` | `bookmarkTopic` (`lib/services/discourse/_posts.dart:200`), `bookmarkPost` (`:233`), `bookmarkChatMessage` (`lib/services/discourse/_chat.dart:482`) |
| `PUT /bookmarks/{id}.json` | Update name/reminder | `name`, `reminder_at`, `auto_delete_preference` | `updateBookmark` (`lib/services/discourse/_posts.dart:266`) |
| `PUT /bookmarks/bulk.json` | Clear reminders | `bookmark_ids[]`, `operation:{type:clear_reminder}` | `lib/services/discourse/_posts.dart:291` |
| `DELETE /bookmarks/{id}.json` | Delete | — | `lib/services/discourse/_posts.dart:307` |
| `GET /bookmarks.json` | Paged bookmark topics | `page` | `getBookmarks` (`lib/services/discourse/_categories.dart:177`) |
| `GET /u/{username}/bookmarks.json` | User bookmark topics | `page`, `limit` | `getUserBookmarks` (`lib/services/discourse/_users.dart:344`) |
| `GET /read.json` | Browsing history | `page` | `getBrowsingHistory` (`lib/services/discourse/_users.dart:335`) |
| `POST /drafts.json`, `GET /drafts.json`, `GET/DELETE /drafts/{key}.json` | Server drafts | `draft_key`, `data`, `sequence` | `lib/services/discourse/_drafts.dart:13-103` |

#### Notifications, PM, users, badges, invites
| Method + path | Purpose | Key params | Caller |
|---|---|---|---|
| `GET /notifications` | Notification list / recent | `page`, `limit`, `recent` | `getNotifications`, `getRecentNotifications` (`lib/services/discourse/_notifications.dart:10-40`) |
| `PUT /notifications/mark-read` | Mark one/all | `id` or `{}` | `lib/services/discourse/_notifications.dart:42-50` |
| `GET /topics/private-messages/{username}.json` | PM inbox | `page` | `lib/services/discourse/_users.dart:296` |
| `GET /topics/private-messages-sent/{username}.json` | PM sent | `page` | `lib/services/discourse/_users.dart:309` |
| `GET /topics/private-messages-archive/{username}.json` | PM archive | `page` | `lib/services/discourse/_users.dart:322` |
| `GET /u/{username}.json`, `/card.json`, `/summary.json` | Profile, card, summary | `include_post_count_for` | `lib/services/discourse/_users.dart:47-165` |
| `GET /topics/created-by/{username}.json` | Topics created by a user | `page` | `getUserCreatedTopics` (`lib/services/discourse/_users.dart:383-395`) |
| `GET /user_actions.json` | Activity stream | `username`, `filter`, `offset` | `lib/services/discourse/_users.dart:167` |
| `GET /discourse-reactions/posts/reactions.json` | Reactions given | `before_reaction_user_id` | `lib/services/discourse/_users.dart:189` |
| `GET /topics/voted-by/{username}.json` | Voted topics | `page` | `lib/services/discourse/_users.dart:223` |
| `GET /solution/by_user.json` | Solved answers | `username`, `offset` | `lib/services/discourse/_users.dart:235` |
| `GET/PUT/DELETE /u/{u}/follow/...`, `/follow/{u}` | Follow graph | — | `lib/services/discourse/_users.dart:247-279` |
| `PUT /u/{u}/notification_level.json` | User notification level | `level`, `expiring_at` | `lib/services/discourse/_users.dart:281` |
| `GET /u/{u}/invited/pending` | Pending invites | — | `lib/services/discourse/_users.dart:431` |
| `POST /invites` | Create invite link | `max_redemptions_allowed`, `expires_at`, `description`, `email` | `lib/services/discourse/_users.dart:488` |
| `GET /user-badges/{username}.json`, `/badges/{id}.json`, `/user_badges.json` | Badges / grantees | `badge_id`, `username` | `lib/services/discourse/_users.dart:397-429` |

#### Search and mentions
| Method + path | Purpose | Key params | Caller |
|---|---|---|---|
| `GET /search.json` | Full-text search | `q`, `page`, `type_filter` | `search` (`lib/services/discourse/_search.dart:9`) |
| `GET /discourse-ai/embeddings/semantic-search` | Semantic search | `q` | `semanticSearch` (`lib/services/discourse/_search.dart:27`) |
| `GET/DELETE /u/recent-searches.json` | Recent searches | — | `lib/services/discourse/_search.dart:36-53` |
| `GET /tags/filter/search` | Tag autocomplete | `q`, `category_id`, `selected_tags[]`, `limit`, `filterForInput` | `searchTags` (`lib/services/discourse/_search.dart:55`) |
| `GET /u/search/users` | Mention/recipient search | `term`, `topic_id`, `category_id`, include groups | `searchUsers` (`lib/services/discourse/_search.dart:92`) |
| `GET /hashtags/search.json` | `#` autocomplete | `term` | `searchHashtags` (`lib/services/discourse/_search.dart:142`) |
| `GET /composer/mentions` | Validate mentions | `names[]` | `checkMentions` (`lib/services/discourse/_search.dart:166`) |

#### Chat (Discourse Chat plugin)
| Method + path | Purpose | Key params/body | Caller |
|---|---|---|---|
| `GET /chat/api/me/channels` | Public + DM channels, unread, bus positions | — | `getMyChatChannels` (`lib/services/discourse/_chat.dart:10`) |
| `GET /chat/api/channels/{id}` | Channel detail/capabilities | — | `getChatChannel` (`:25`) |
| `GET /chat/api/channels` | Browse channels | `filter`, `offset`, `limit` | `browseChatChannels` (`:188`) |
| `POST /chat/api/direct-message-channels` | Create/reuse DM or group | `target_usernames[]`, `name`, `upsert` | `createDirectMessageChannel` (`:41`) |
| `GET /chat/api/channels/{id}/messages` | Message window | `direction`, `target_message_id`, `fetch_from_last_read`, `page_size` | `getChatMessages` (`:70`) |
| `POST /chat/{id}` | Send message | `message`, `staged_id`, `in_reply_to_id`, `thread_id`, `upload_ids[]` | `sendChatMessage` (`:100`) |
| `PUT /chat/api/channels/{id}/messages/{mid}` | Edit | `message`, `upload_ids[]` | `editChatMessage` (`:388`) |
| `DELETE /chat/api/channels/{id}/messages` | Bulk delete | `message_ids[]` | `deleteChatMessages` (`:263`) |
| `DELETE/PUT /chat/api/channels/{id}/messages/{mid}[/restore]` | Delete/restore one | — | `lib/services/discourse/_chat.dart:408-426` |
| `POST /chat/api/channels/{id}/messages/{mid}/flags` | Flag message | `flag_type_id`, `message` | `:223` |
| `PUT /chat/{id}/react/{mid}` | Toggle reaction | `emoji` | `:501` |
| `POST /chat/api/channels/{id}/threads` | Create thread | `original_message_id` | `:170` |
| `GET /chat/api/channels/{id}/threads/{tid}/messages` | Thread messages | same window params | `:129` |
| `PUT /chat/api/channels/{id}/threads/{tid}/read` | Thread read | — | `:157` |
| `POST /chat/{id}/quote` | Quote messages | `message_ids[]` | `:243` |
| `GET /chat/api/channels/{id}/pins`, `POST/DELETE .../messages/{mid}/pin`, `PUT .../pins/read` | Pins | — | `:428-480` |
| `PUT /chat/api/channels/{id}/read` | Channel read | — | `:522` |
| `GET/POST/DELETE /chat/api/channels/{id}/memberships...` | Join/star/members | `starred`, `usernames[]`, `user_id` | `:214-580` |
| `PUT /chat/api/channels/{id}` | Rename/threading | `title`, `threading_enabled` | `:597` |
| `PUT /chat/api/channels/{id}/notifications-settings/me` | Mute/level | `muted`, `notification_level` | `:344` |
| `PUT /chat/api/channels/{id}/drafts`, `/threads/{tid}/drafts` | Chat drafts | `data` | `saveChatDraft` (`:367`) |
| `GET /chat/api/search` | Chat search | `query`, `channel_id`, `offset`, `limit` | `searchChatMessages` (`:275`) |
| `POST /discourse-ai/summarization/channels/{id}` | AI summary | `since_hours` | `summarizeChatChannel` (`:320`) |

#### Uploads, polls, voting, presence, moderation, mini-apps
| Method + path | Purpose | Key body/params | Caller |
|---|---|---|---|
| `POST /uploads.json` | Multipart upload | `upload_type=composer`, `synchronous=true`, `file`, `client_id` | `uploadFile` (`lib/services/discourse/_uploads.dart:270`) |
| `POST /uploads/lookup-urls` | Resolve `upload://` short URLs | `short_urls[]` | `lookupUrls` (`lib/services/discourse/_uploads.dart:506`) |
| `POST /uploads/create-multipart.json`, `/batch-presign-multipart-parts.json`, `/complete-multipart.json`, `/abort-multipart.json` | S3 multipart upload | file name/size, part numbers, ETags | `S3MultipartUpload._post` (`lib/services/uploads/s3_multipart_upload.dart:55-228`) |
| `PUT/DELETE /polls/vote` | Poll vote/unvote | `post_id`, `poll_name`, `options[]` | `votePoll`, `removeVote` (`lib/services/discourse/_voting.dart:6-58`) |
| `POST /voting/vote`, `/voting/unvote`, `GET /voting/who` | Topic voting plugin | `topic_id` | `lib/services/discourse/_voting.dart:61-109` |
| `POST/DELETE /post_voting/vote`, `GET /post_voting/voters`, `GET/POST /post_voting/comments`, `POST/DELETE /post_voting/vote/comment` | Q&A post voting | `post_id`, `direction`, `last_comment_id`, `raw`, `comment_id` | `lib/services/discourse/_voting.dart:111-228` |
| `POST /topics/timings` | Read timings | `timings[topic_id][post_number]=ms` | `topicsTimings` (`lib/services/discourse/_presence.dart:6`) |
| `GET /presence/get`, `POST /presence/update`, `POST /discourse-presence/reply/{topicId}` | Who's reading / typing | `topic_id`, `post_number`, `typing` | `lib/services/discourse/_presence.dart:48-100` |
| `PUT /policy/accept`, `/policy/unaccept`, `GET /policy/accepted`, `/policy/not-accepted` | Post policy plugin | `post_id` | `lib/services/discourse/_policy.dart:9-79` |
| `PUT /assign/assign`, `/assign/unassign`, `GET /assign/suggestions` | Topic assignment | `target_id`, `target_type`, `username`, `group_name`, `note`, `status`, `should_notify` | `lib/services/discourse/_assign.dart:8-67` |
| `GET /posts/{username}/pending.json` | Own pending posts | — | `getMyPendingPosts` (`lib/services/discourse/_reviewables.dart:24`) |
| `DELETE /review/{id}` | Withdraw pending | — | `lib/services/discourse/_reviewables.dart:43` |
| `GET /posts/{id}/revisions/{rev}.json`, `/latest.json`; `PUT .../hide`, `/show`, `/revert`; `DELETE /revisions/permanently_delete` | Edit history | — | `lib/services/discourse/_revisions.dart:14-80` |
| `GET/POST /mini-app-api/apps.json`, `/mini-app-api/{channel}/{appId}/info` | Mini-app directory/detail | channel, app UUID | `lib/services/discourse/_mini_apps.dart:6-44` |
| `GET /emojis.json` | Emoji catalog | — | `lib/services/discourse/_utils.dart:19` |
| `GET /site.json` `enabled_reactions` | Reaction palette | — | `lib/services/discourse/_utils.dart:43` |

### 2.4 Non-Discourse services and hosts

| Service / host | Purpose | Auth | Evidence |
|---|---|---|---|
| `https://connect.linux.do/oauth2/authorize|approve|token` | LINUX DO Connect OAuth for CDK / LDC / LD士多 / cfhub / accel | Forum `_t` cookies + `auth.session-token` | `lib/services/network/doh/connect_bound_token.dart:291-485`; `lib/services/cdk_oauth_service.dart`; `lib/services/ldc_oauth_service.dart`; `lib/services/ld_store/ld_store_service.dart:365-611` |
| `https://credit.linux.do` | LDC balance/home; `POST /epay/pay/distribute` for tips; payment UI | Basic `clientId:clientSecret` for distribute | `lib/modules/ldc_reward/services/ldc_reward_service.dart:14-50`; `lib/services/ldc_oauth_service.dart:17` |
| `https://cdk.linux.do` | CDK dashboard; `/api/v1/projects/received`, `/projects/{id}`, `/pending-payment`, `/receive`; OAuth `/api/v1/oauth/*` | OAuth session cookie; `X-Requested-With: XMLHttpRequest` for writes; hCaptcha token per receive | `lib/services/cdk_api_service.dart:28-180`; `lib/services/cdk_oauth_service.dart:16-140` |
| `https://ldcstore.com` + `api1/api2/api.ldspro.qzz.io` | LD士多 storefront; `/api/shop/*` catalog, quote, orders, coupons, attention, messages; `/api/shop/auth/exchange|verify`; `/api/auth/init` | OAuth handoff JWT | `lib/services/ld_store/ld_store_service.dart:89-611`; `lib/services/ld_store/ld_store_shop_service.dart:66-311` |
| `https://atlas.1molchuan.top/v1/routes` | Community Cloudflare route table (atlas pool) | none / ECH fetch | `lib/services/network/doh/network_settings_service.dart:260-264`; Rust `select.rs:2326+` |
| `https://cfhub6.1molchuan.top/api/v1/probe/report` + `/api/v1/app/connect/start|token|revoke` | Crowdsourced measurement reporting + probe token | Connect-bound `cfp_…` bearer | `lib/services/network/doh/cfhub_api.dart:7-38`; `lib/services/network/doh/cfhub_probe_auth_service.dart` |
| `https://edge.1molchuan.top/linuxdo` | Fallback accelerated DoH server | Optional accel token | `lib/services/network/doh/network_settings_service.dart:1661` |
| `<subdomain>.wq.1molchuan.top/dns-query` | Per-device accelerated DoH subdomain | Bearer token | `lib/services/network/doh/network_settings_service.dart:1665-1723` |
| `https://ldstatic.com` (`cdn`, `cdn3`, `ping`, `linuxdo-uploads.s3`) | Static assets, MessageBus, S3 direct uploads; treated as MITM/ECH scope | none | `lib/services/network/doh_proxy/proxy_leaf_trust.dart:24-53`; `lib/services/network/doh/network_settings_service.dart:262` |
| `cdn.linux.do`, `cdn3.linux.do`, `ping.linux.do`, `linuxdo-uploads.s3.linux.do` | Legacy equivalents, preallowed | none | `lib/services/network/doh_proxy/proxy_leaf_trust.dart:37-47` |
| `https://api.notion.com/v1/` | Notion token validation / page + database creation | Integration token | `lib/services/notion/notion_client.dart:29`; `lib/pages/notion_settings_page.dart:16` |
| `https://mermaid.ink/img/...`, `https://kroki.io/mermaid/...` | Mermaid rendering fallback | none | `mermaid` render callbacks |
| `https://js.hcaptcha.com/1/api.js`, `https://challenges.cloudflare.com/turnstile/v0/api.js` | hCaptcha / Turnstile | site keys | `lib/pages/webview_login_page.dart`, `lib/services/cf_challenge_service.dart` |
| `https://cdn.jsdelivr.net/gh/1molchuan/CFluxDo@main/assets/fonts/recommended_fonts.json` | Recommended font manifest | none | `lib/services/recommended_font_service.dart` |
| `https://www.youtube.com/embed/...`, `img.youtube.com`, `player.vimeo.com`, `www.tiktok.com/embed` | Onebox/video embeds | none | onebox builders |
| `https://play.google.com/store/apps/details?id=…` | Mini-app “open in Play” | none | `lib/pages/mini_app/mini_app_page.dart:278` |
| `https://github.com/1molchuan/CFluxDo` | Releases / update check | none | `lib/services/update_service.dart`; `lib/pages/about_page.dart` |

### 2.5 DoH / ECH / local gateway

Default DoH servers and bootstrap IPs (`lib/services/network/doh/network_settings_service.dart:1730-1785`):

| Name | URL | Bootstrap IPs |
|---|---|---|
| DNSPod | `https://doh.pub/dns-query` | `1.12.12.12`, `120.53.53.53` |
| Tencent DNS | `https://dns.pub/dns-query` | `119.29.29.29`, `119.28.28.28` |
| Cloudflare | `https://cloudflare-dns.com/dns-query` | `1.1.1.1`, `1.0.0.1`, `2606:4700:4700::1111`, `...::1001` |
| Canadian Shield | `https://private.canadianshield.cira.ca/dns-query` | — |
| AliDNS | `https://dns.alidns.com/dns-query` | `223.5.5.5`, `223.6.6.6`, `2400:3200::1`, `2400:3200:baba::1` |
| Quad9 | `https://dns.quad9.net/dns-query` | `9.9.9.9`, `149.112.112.112`, `2620:fe::fe`, `2620:fe::9` |
| Google | `https://dns.google/dns-query` | `8.8.8.8`, `8.8.4.4`, `2001:4860:4860::8888`, `...::8844` |

Local selection (Rust `core/doh_proxy/src/select.rs`):
- Modes: `off` | `local_atlas` (default) | `atlas_only` (`core/doh_proxy/src/select.rs:144-167`; Dart `CfSelectMode`, `lib/services/network/doh/network_settings_service.dart:39-40`).
- Candidate sources: sticky winner, atlas table (≤10 IPs), 9 vendor Cloudflare domains via public DoH (`core/doh_proxy/src/select.rs:104-115`), 4 community domains (`core/doh_proxy/src/select.rs:116`), weighted random CF CIDR samples (12 v4 / 4–8 v6), up to 8 custom nodes. Total ≤32 candidates.
- Race: 8 concurrent probes, 4 s total budget, 400 ms grace after first pass, max 4 passes; pass = ECH handshake with inner SNI `linux.do` + `GET /cdn-cgi/trace` whose `h=` equals `linux.do` (`core/doh_proxy/src/probe.rs:343-395`, `core/doh_proxy/src/select.rs:99`).
- Winner is pinned for all covered hosts (`linux.do` + `ldstatic.com` + atlas/cfhub) and one address family; ECH key pool ≤3, max age 48 h; auto re-race on network change, winner failures, or manual; min 60 s between races, ≤4 auto races/hour.
- Public bootstrap DoH: DNSPod `.12/.53`, AliDNS `.5/.6`, 360 `101.226.4.6`, Cloudflare `1.1.1.1/1.0.0.1`, Google `8.8.8.8/8.8.4.4`, Quad9, all by IP literal (`core/doh_proxy/src/select.rs:119-133`).
- Custom nodes: normalized IP or domain; Cloudflare CIDR required; domain resolved via public DoH with poisoning check; fastest working custom node wins over pool; demoted for 1 h when killed by real traffic (`core/doh_proxy/src/select.rs:65-72`; `lib/services/network/doh/custom_node_input.dart`; `lib/pages/network_settings_page/custom_nodes_page.dart:93`).

Gateway modes (`lib/services/network/doh/network_settings_service.dart:334-370`):
1. **Gateway mode**: DoH on + gateway switch + Rust proxy running. Dart rewrites API requests to `http://127.0.0.1:{port}` with `Host` header; Rust forwards TLS+ECH.
2. **Fingerprint-only gateway**: Android, DoH off, no upstream proxy, `browserTls` on. Uses system DNS, no ECH/selection, but still MITMs WebView and native requests with the sampled WebView fingerprint.
3. **MITM mode**: WebView CONNECT is intercepted for `mitm_hosts` (`linux.do`, `idcflare.com`, `ldstatic.com`), other hosts tunneled; per-device CA; Linux/Windows pin the exact leaf.
4. **Upstream proxy**: HTTP / SOCKS5 / Shadowsocks; when valid, local selection is suppressed.
5. **Compatibility mode**: WebView HTTP adapter for main host (not CDN, not `/message-bus/`); persistent or session-only.

Fallback order: local selection → accelerated DoH → system DNS. `ProxyConfig` fields in `core/doh_proxy/src/lib.rs:151-271`; Dart start parameters in `lib/services/network/doh_proxy/doh_proxy_service.dart:72-180`.

Media path: `GatewayMediaSource.rewrite` rewrites HTTPS media to `http://127.0.0.1:port` + `Host` so ExoPlayer/mpv also uses winner IP + ECH (`lib/services/network/gateway_media_source.dart:10-75`). Images use `DioHttpClient`’s main-domain Dio with cookies vs CDN Dio without cookies (`lib/services/dio_http_client.dart:24-72`).

### 2.6 MessageBus, presence, typing, chat realtime

- Long poll: `POST /message-bus/{clientId}/poll` (`lib/services/message_bus_service.dart:367`), with `dlp=t` and channel positions. Poll interval from site settings `polling_interval`; background interval from `background_polling_interval` (`lib/services/message_bus_service.dart:118-130`). 25 s server long-poll timeout.
- Channels:
  - `/notification/{userId}`, `/notification-alert/{userId}` (`lib/providers/message_bus/notification_providers.dart:133`, `:275`).
  - `/topic/{topicId}`, `/topic/{topicId}/reactions`, `/presence/...` (`lib/providers/message_bus/topic_channel_provider.dart:27-28`).
  - `/chat/new-channel`, `/chat/channel-edits`, `/chat/user-tracking-state/{userId}`, `/chat/{channelId}/new-messages` (`lib/providers/chat/chat_channels_provider.dart:223-282`).
  - `/chat/notification-alert/{userId}` (`lib/providers/chat/chat_notification_alert_provider.dart:39`).
  - `/chat-reply/{channelId}` typing (`lib/providers/chat/chat_typing_provider.dart:31`).
  - logout, do-not-disturb, category changes (`lib/providers/message_bus/session_channel_providers.dart`).
  - PM tracking via `pmTrackingProvider` (`lib/providers/message_bus/pm_tracking_providers.dart`).
- Presence: `POST /presence/update`, `GET /presence/get`, `/discourse-presence/reply/{topicId}`; typing indicator uses `users/typing` and `reply` channels (`lib/services/discourse/_presence.dart`; `lib/pages/topic_detail_page/widgets/typing_indicator.dart`).
- No WebSocket/SSE; chat and notifications are MessageBus long poll only.

### 2.7 Uploads and media

- Two upload paths (`lib/services/discourse/_uploads.dart:270-380`): S3 multipart when `UploadSettings.shouldUseMultipart` and site supports it, else `POST /uploads.json` multipart.
- Multipart: create → batch presign → PUT parts with ETag → complete; abort on failure (`lib/services/uploads/s3_multipart_upload.dart`).
- Retry is caller-owned because `FormData` is single-use (`lib/services/discourse/_uploads.dart:276-292`); recovery layer refuses FormData replay.
- Limits: attachments checked against `max_attachment_size_kb` before upload (`lib/services/uploads/media_upload_limits.dart:4-18`); images not pre-checked; audio/video renamed `.xz` to bypass extension whitelist and inserted as `<audio>`/`<video>` (`lib/widgets/markdown_editor/editor_tools.dart:70-90`; `lib/services/discourse/_uploads.dart:469`).
- Markdown generation: `![alt|WxH](short_url)`, `![name|video](...)`, `![name|audio](...)`, `[file|attachment](...) (size)` (`lib/services/discourse/_uploads.dart:98-130`).
- Chat uploads use `upload_ids[]`, not short URLs (`lib/services/discourse/_chat.dart:100-120`).
- Voice: record AAC-LC (`record` package), upload, insert `[wrap=voice]` (`lib/widgets/markdown_editor/markdown_toolbar.dart:1141-1165`).
- Images: `BlobImageCache` MD5-addressed, 21-slot download queues split avatar/content/sticker (`lib/services/dio_http_client.dart:88-120`); AVIF fast bridge; animated GIF/APNG/WebP native decoder.

---

## 3. Pages / routes inventory

There is no declarative route table. Every screen is a `MaterialPageRoute` (178 sites). Tabs live in an `IndexedStack` keyed by stable nav ID, so scroll state survives tab switches (`lib/main.dart:1781-1800`). Wide layouts use `MasterDetailLayout` with a persistent stack provider; narrow layouts either push a full page or project the detail pane over the list (`lib/widgets/layout/master_detail_layout.dart:46-120`).

### 3.1 Root tabs / workspaces

| Screen | Entry | Purpose / layout | States / variants |
|---|---|---|---|
| `TopicsScreen` `lib/pages/topics_screen.dart:29` | `home` | Home workspace. Wide: `MasterDetailLayout` with feed/search left, topic filmstrip right. Narrow: feed or projected detail. | Embedded search, category/tag filter, stacked pane, empty detail. |
| `TopicsPage` `lib/pages/topics_page.dart:698` | inside home | Feed with collapsible header, category tabs, tag chips, filter menu, FAB, pull-to-refresh, new-topic banner, scroll-to-top. | Loading skeleton, offline strip, empty/error, keyword-filter hint, update banner, `fabRefreshMode`. |
| `ProfilePage` `lib/pages/profile_page.dart:67` | `profile` | “Mine”: header, stats card, balance cards, community/ tools sections, account switch, login CTA. | Logged-out, loading, error, edit stats, QR show-code. |
| `BookmarksPage` `lib/pages/bookmarks_page.dart:45` | `bookmarks` | Bookmark workspace: bookmark tab + multiple topic tabs on wide; synced Hive cache; name facets. | Empty, search, sync spinner, tab overflow menu. |
| `BrowsingHistoryPage` `lib/pages/browsing_history_page.dart:27` | `history` | Server `/read.json` history, searchable, master-detail on wide. | Empty/search-empty, skeleton. |
| `DraftsPage` `lib/pages/drafts_page.dart:70` | `drafts` | Local + server drafts, type badges (new topic/PM/reply), resume, delete. | Empty, select-topic hint, skeleton. |
| `PrivateMessagesPage` `lib/pages/private_messages_page.dart:48` | `messages` | 3 tabs: Inbox / Sent / Archive; new PM; master-detail. | Empty per tab, login-gated. |
| `ChatListPage` `lib/pages/chat/chat_list_page.dart:38` | `chat` | 2 tabs: Channels / Direct; channel tiles with unread/mention/mute/star; new chat, browse, search. | Empty, skeleton, long-press channel sheet. |
| `SeekingPage` `lib/pages/seeking_page.dart:27` | `seeking` | “追觅”: monitor chosen users’ posts/replies/likes/reactions/boosts; pace 10/30/60 s; sync follows. | Empty, rate-limited, disabled, per-user chips. |
| `MyBrowserPage` `lib/pages/my_browser_page.dart:22` | `browser` | Built-in browser home: address bar, bookmarks, history, downloads. | Empty lists. |
| `NotificationsPage` `lib/pages/notifications_page.dart:20` | pushed / “view all” | Full notification history, grouped by day in Mojian, mark-all-read. | Empty, error, skeleton. |
| Notification quick panel | `NavEntryIds.notifications` panel; `lib/widgets/notification/notification_quick_panel.dart:26` | Desktop right-side panel / mobile modal sheet; recent notifications, view all. | Empty, error, drag handle. |

### 3.2 Topic and user screens

| Screen | Entry | Purpose / layout | States / variants |
|---|---|---|---|
| `TopicDetailPage` `lib/pages/topic_detail_page/topic_detail_page.dart:123` | feed, notification, deep link, pane | Post stream, header, TOC, progress gestures, AI, nested view, search-in-topic, composer. Desktop can auto-switch to master-detail (`:1060-1158`). | Skeleton, error, jump-loading skeleton, filtered/hot/author/top-level, nested, VS Code reader, Mojian bar/timeline, PM, deleted/removed PM. |
| `TopicDetailHeader` `lib/pages/topic_detail_page/widgets/topic_detail_header.dart:33` | detail | Title, category/tags, participants, stats, vote button, notification level, bookmark, solved banner. | Compact/expanded, VS Code info, PM recipients. |
| `TopicBottomBar` `lib/pages/topic_detail_page/widgets/topic_bottom_bar.dart:12` | detail | Filter chip, share menu, open browser, scroll-top. | Filtered state, VS Code jump dialog. |
| `MojianReaderBar` / `MojianTimeline` `lib/pages/topic_detail_page/widgets/mojian_reader_chrome.dart:39`, `:265` | detail (Mojian) | Bottom reading bar on narrow; right-side floor timeline on wide. | Bar vs timeline by measured width (`:30-35`). |
| `TopicTocPanel` / `TopicTocFab` `lib/pages/topic_detail_page/widgets/topic_toc_panel.dart` | detail | DiscoTOC tree; side panel wide, FAB narrow. | Visible only at first post (`lib/pages/topic_detail_page/topic_detail_page.dart:2530-2545`). |
| `NestedPostList` `lib/pages/topic_detail_page/widgets/nested_post_list.dart` | detail nested mode | Tree replies with collapse, depth lines, per-post gutter avatar. | Resume position, sort old/new. |
| `AiChatPage` `lib/pages/topic_detail_page/widgets/ai_chat_page.dart:38` | detail AI panel / bottom sheet | Chat with topic context, model picker, session history, share image, insert to reply. | Guide, empty, streaming, error. |
| `UserProfilePage` `lib/pages/user_profile_page.dart:74` | avatar/mention/search | Banner, avatar, bio, stats, follow, message/chat, moderation status, 9 tabs (Summary/Activity/Topics/Replies/Likes/Reactions/Boosts/Votes/Solved). | Wide two-pane (`UserProfileWideLayout`, `lib/utils/responsive.dart:42`), narrow tabs; suspended/silenced banners. |
| `MyTopicsPage` `lib/pages/my_topics_page.dart:27` | profile / own content | Own created topics, master-detail + search (`SearchInType.created`). | Empty/search-empty, skeleton, load-more. |
| `SearchPage` `lib/pages/search_page.dart:60` | global search | Recent searches, advanced filters, topic/user/tag results, semantic toggle, long-press preview. | Prompt, empty, loading, error, filtered. |
| `BadgePage` `lib/pages/badge_page.dart:26` | badge chip / profile | Badge info + grantees. | Empty grantees. |
| `MyBadgesPage` `lib/pages/my_badges_page.dart:20` | profile | Earned badges grid + counts. | Empty, skeleton. |
| `FollowListPage` `lib/pages/follow_list_page.dart:16` | profile/user | Following / followers list. | Empty. |
| `CategoryTopicsPage` `lib/pages/category_topics_page.dart:37` | category chip/menu | Standalone category feed with create-topic FAB. | Empty/error. |
| `TagTopicsPage` `lib/pages/tag_topics_page.dart:33` | tag chip | Standalone tag feed. | Empty/error. |
| `EditTopicPage` `lib/pages/edit_topic_page.dart:51` | topic more menu | Edit title/category/tags. | Saving/validation. |
| `TrustLevelRequirementsPage` `lib/pages/trust_level_requirements_page.dart:17` | profile | TL requirements, rings/bars/quotas/vetoes. | Loading/fallback. |
| `ProfileStatsEditPage` `lib/pages/profile_stats_edit_page.dart:16` | profile | Choose stats shown on own profile card. | Drag/reorder. |

### 3.3 Composer and content creation

| Screen / sheet | Entry | Purpose | States |
|---|---|---|---|
| `CreateTopicPage` `lib/pages/create_topic_page.dart:57` | FAB / category page | Title, category, tags, template, rich/source editor, uploads, poll, preview, draft restore, submit. | Draft restore/discard, template modified, validation, pending review, uploading. |
| `EditTopicPage` `lib/pages/edit_topic_page.dart:51` | topic menu | Topic metadata edit. | — |
| `ReplySheet` `lib/widgets/post/reply_sheet.dart:195` | reply buttons | Inline/bottom-sheet reply composer with quote, upload, poll, preview, draft. | Editing, uploading, submitting, error, discard. |
| `PollBuilderDialog` `lib/widgets/markdown_editor/poll_builder_dialog.dart:178` | toolbar poll | Build `[poll]` BBCode: type, options, min/max, results, chart, close. | Validation. |
| `ImageUploadDialog` `lib/widgets/markdown_editor/image_upload_dialog.dart:61` | image pick | Crop/compress/format/quality/insert size. | Multi-image. |
| `LinkInsertDialog` `lib/widgets/markdown_editor/link_insert_dialog.dart:17` | toolbar link | URL normalization + in-site topic search autocomplete. | — |
| `VoiceRecorderSheet` `lib/widgets/markdown_editor/voice_recorder_sheet.dart:45` | media → voice | AAC recording, waveform, duration. | Recording/permission. |
| `StickerMarketSheet` `lib/widgets/markdown_editor/sticker_market_sheet.dart` | sticker panel | Browse/add/remove sticker packs, paged. | Loading/empty/error. |
| `TemplateInsertDialog` `lib/widgets/markdown_editor/template_insert_dialog.dart:11` | toolbar template | Insert `discourse_templates`. | Empty. |
| `ComposerQuickPanel` `lib/widgets/markdown_editor/composer_quick_panel.dart` | `Ctrl+Shift+P` | Searchable command palette of editor tools. | — |

### 3.4 Chat screens

| Screen | Entry | Purpose | States |
|---|---|---|---|
| `ChatChannelPage` `lib/pages/chat/channel/chat_channel_page.dart:80` | channel list | Message list, composer, thread panel, typing, pins, search, summarize, multi-select delete, jump-to-bottom. | Loading, empty, error, editing, reply, thread, selection, pinned. |
| `ChatChannelInfoPage` `lib/pages/chat/chat_channel_info_page.dart:24` | channel menu | Members, leave, mute, threading, notification level, rename, upgrade to group. | — |
| `ChatChannelMembersPage` `lib/pages/chat/chat_channel_members_page.dart:20` | info | Member list, add/remove, follow/mute. | — |
| `ChatBrowseChannelsPage` `lib/pages/chat/chat_browse_channels_page.dart:18` | chat list | Browse public channels with search/join. | Empty. |
| `ChatSearchPage` `lib/pages/chat/chat_search_page.dart:19` | chat list / channel | Global or in-channel message search. | Prompt/empty. |
| `NewChatSheet` `lib/pages/chat/new_chat_sheet.dart` | FAB | Multi-user picker → DM/group. | Search, selected chips. |
| `ChatFlagSheet` `lib/pages/chat/chat_flag_sheet.dart:29` | message menu | Flag reason + note. | — |

### 3.5 Auth, onboarding, browser

| Screen | Entry | Purpose | States |
|---|---|---|---|
| `OnboardingPage` `lib/pages/onboarding_page.dart:13` | first launch | Brand animation, login/guest/network. | 5 staggered sections. |
| `LoginPage` `lib/pages/login_page.dart:45` | profile/onboarding | Login options: embedded WebView, scan QR, system browser authorize, hint. | Loading, saved password, cancel. |
| `WebViewLoginPage` `lib/pages/webview_login_page.dart:35` | login | Full WebView login with JS session flow, paste email, saved password, success detection, CF handling. | Progress, success, manual refresh, clear-saved dialog. |
| `QrLoginScanPage` `lib/pages/qr_login_scan_page.dart:19` | login | Camera scan / gallery decode (zxing2 fallback). | Camera error, gallery-only. |
| QR display sheet `lib/widgets/auth/qr_login_sheet.dart:47` | profile | Show API-key/OTP QR, countdown, refresh, security warning. | Generating, ready, scanned, expired. |
| `WebViewPage` `lib/pages/webview_page.dart:31` | links / browser | In-app browser with address bar, back/forward, refresh, bookmark, copy, external open. | Loading, error. |
| `MyBrowserPage` `lib/pages/my_browser_page.dart:22` | browser tab | Home + web bookmarks/history/downloads. | Empty. |
| `AppLinkConfirm` / `ExternalLinkConfirm` sheets | link taps | Risk-tiered external link confirmation, app-link handoff, blocked-link explanation. | normal/risky/dangerous/blocked. |

### 3.6 Settings and diagnostics

| Screen | Entry | Purpose / sections |
|---|---|---|
| `SettingsPage` `lib/pages/settings_page.dart:28` | profile | Searchable settings hub, master-detail on wide. Sections: Appearance, Reading, Network, Preferences, Bottom nav, Data management, Notion, Shortcuts, About (`lib/pages/settings_page.dart:358-412`). |
| `AppearancePage` `lib/pages/appearance_page.dart:7` + defs | settings | Language, UI style, VS Code body, theme mode, surface/neutral/black/transparent, background, accent, app icon, font, emoji style, display refresh, card style, M3E, glass, dialog blur. |
| `ReadingSettingsPage` `lib/pages/reading_settings_page.dart:7` | settings/detail | Content font scale, Pangu spacing, boost danmaku, suggested topics, long-press preview, hide bars on scroll, auto updates, link handling, signatures, bookmark open mode, AI swipe, progress gestures, nested defaults. |
| `PreferencesPage` `lib/pages/preferences_page.dart:7` | settings | Basic, content filter, interaction, editor, AI, advanced, crypto. |
| `NetworkSettingsPage` `lib/pages/network_settings_page/network_settings_page.dart:8` | settings | Connection status, DoH/accel, CF select, IP family, HTTP proxy, VPN auto toggle, compat mode, rate limit, logs, Eruda, advanced. |
| `NetworkAdvancedSettingsPage` `lib/pages/network_settings_page/network_advanced_settings_page.dart:8` | network | Gateway/MITM, h2, browser TLS, server IP, DoH servers, DNS cache, custom nodes, rate limit. |
| `DohDetailSettingsPage` `lib/pages/network_settings_page/doh_detail_settings_page.dart:21` | network | DoH servers, ECH server, speed test, DNS records sheet, custom server add/edit. |
| `CustomNodesPage` `lib/pages/network_settings_page/custom_nodes_page.dart:93` | network | ≤8 custom CF nodes, status (testing/ok/in use/failed/not CF/no family/demoted), add dialog. |
| `DataManagementPage` `lib/pages/data_management_page.dart:25` | settings | Cache breakdown (content/emoji/avatar/sticker/external/other), AI chat data, cookie cache, export/import backup, clear-on-exit. |
| `FontSettingsPage` `lib/pages/font_settings_page.dart:27` | appearance | Preview, system/MiSans/imported/installed/recommended fonts, serif titles toggle. |
| `BottomNavSettingsPage` `lib/pages/bottom_nav_settings_page.dart:40` | settings | Reorder bottom bar, labelless/floating, single/double tap actions, glass. |
| `ShortcutSettingsPage` `lib/pages/shortcut_settings_page.dart:10` | settings | Record/replace/clear bindings by category. |
| `TopicCardStyleSettingsPage` `lib/pages/topic_card_style_settings_page.dart:23` | appearance | Author/tags/replies/likes/views, avatar layout, title size, animated avatars, excerpt/images, collapsed lines. |
| `ProgressGestureMenuSettingsPage` `lib/pages/topic_detail_page/widgets/progress_gesture_menu_settings_page.dart:13` | reading | Choose radial-menu actions (6 default, 21 available). |
| `SidebarSectionEditPage` `lib/pages/sidebar_section_edit_page.dart:20` | category drawer | Create/edit sidebar section, reorder links, category picker. |
| `NotionSettingsPage` `lib/pages/notion_settings_page.dart:16` | settings | Token, database, template DB, test, auto-sync scope. |
| `AboutPage` `lib/pages/about_page.dart:21` | settings | Version, check update, GitHub proxy, licenses, developer mode, source, logs, perf diagnostics, feedback. |
| `AppLogsPage` `lib/pages/app_logs_page.dart:89` | about/network | Filter, search, copy device info/all, save/share/clear logs, send feedback. |
| `PerfDiagnosticsPage` `lib/pages/perf_diagnostics_page.dart:18` | about | Jank records, scene events, overlay toggle, export. |

### 3.7 Store / CDK / media / misc

| Screen | Entry | Purpose | States |
|---|---|---|---|
| `MetaversePage` `lib/pages/metaverse_page.dart:23` | profile | Service hub: LDC and CDK cards, LD士多 card, coming soon. | Disabled/enabled, loading user. |
| `LdStoreHomePage` `lib/pages/ld_store/ld_store_home_page.dart:24` | metaverse | Catalog, search, categories, sort, stock filter, product grid. | Auth-required, empty, error, paging. |
| `LdStoreProductPage` `lib/pages/ld_store/ld_store_product_page.dart:27` | store | Product detail, seller, trust, limits, description, buy/external. | Sold out, auth required, test mode. |
| `LdStoreCheckoutSheet` `lib/pages/ld_store/ld_store_checkout_sheet.dart:27` | product | Quantity, coupon, quote, submit, payment handoff. | Quote changing, submitting, uncertain, rejected. |
| `LdStoreOrdersPage` / `OrderPage` / `CouponsPage` | store | Order list/detail/coupons. | Empty, paging, status. |
| `CdkHomePage` `lib/pages/cdk/cdk_home_page.dart:25` | metaverse | Received CDK history, search, user header, open dashboard. | Auth gate, empty, paging. |
| `CdkProjectPage` `lib/pages/cdk/cdk_project_page.dart:26` | link / CDK list | Project detail, receive (hCaptcha), pending payment. | Auth, captcha, received, expired. |
| `ImageViewerPage` `lib/pages/image_viewer_page.dart:33` | image tap | Hero gallery, zoom/pan, swipe pages, drag dismiss, save/copy/share, long-press menu. | Single/gallery, loading, failed. |
| `MermaidViewerPage` `lib/pages/mermaid_viewer_page.dart:25` | mermaid | Render via mermaid.ink/kroki, zoom. | Error fallback. |
| `MiniAppDirectoryPage` `lib/pages/mini_app/mini_app_directory_page.dart:21` | profile / `/apps` | Mini-app plaza: favorites, search, sort (hot/latest/rating/used). | Empty, error, paging. |
| `MiniAppPage` `lib/pages/mini_app/mini_app_page.dart:111` | mini-app link | WebView mini-app, install prompt, refresh, menu, discussion, copy/open. | WebView outdated, load error. |
| `DownloadListPage` `lib/pages/download_list_page.dart:27` | browser | Downloads with progress/priority/clear. | Empty. |
| `ExportHistoryPage` `lib/pages/export_history_page.dart:27` | profile | Topic export/Notion sync records. | Empty. |
| `InviteLinksPage` `lib/pages/invite_links_page.dart:55` | profile | Create/list invite links with redemptions/expiry. | Empty. |
| `PendingPostsPage` `lib/pages/pending_posts_page.dart:30` | profile/post submit | Own pending posts; withdraw/withdraw-and-edit. | Empty. |

### 3.8 Dialogs and sheets (major)

| Component | File:line | Caller / purpose | Inputs |
|---|---|---|---|
| `BookmarkEditSheet` | `lib/widgets/bookmark/bookmark_edit_sheet.dart:32` | Post/topic bookmark, bookmark list edit | name + suggestions, reminder presets/custom, delete |
| `TopicPreviewDialog` | `lib/widgets/topic/topic_preview_dialog.dart:43` | Long-press/right-click topic card; morphing peek | topic, preview actions, first-post preload |
| `PostReactionUsersSheet` | `lib/widgets/post/post_item/widgets/post_reaction_users_sheet.dart:19` | Reaction count tap | post id, initial reaction |
| `PostFlagSheet` | `lib/widgets/post/post_item/widgets/post_flag_sheet.dart:13` | Post more → report | flag types + message |
| `PostRepliesSheet` | `lib/widgets/post/post_replies_sheet.dart:42` | Reply count (filtered mode) | post, topic |
| `PostVotingVotersSheet` | `lib/widgets/post/post_item/widgets/post_voting_control.dart:154` | Q&A vote count | post id |
| `PostVotingCommentSheet` | `lib/widgets/post/post_item/post_voting_comment_sheet.dart:31` | Q&A comments | post id |
| `PostRevisionView` | `lib/widgets/post/post_revision/revision_view.dart:32` | Edit indicator | post id/revision |
| `AssignSheet` | `lib/widgets/topic/assign_sheet.dart:133` | Topic more → assign | user/group, note, status |
| `TopicTimelineSheet` | `lib/widgets/topic/topic_progress.dart:103` | Progress pill tap | stream, current index |
| `CategorySelectionSheet` | `lib/widgets/common/category_selection_sheet.dart:11` | Composer category | categories |
| `TagSelectionSheet` | `lib/widgets/common/tag_selection_sheet.dart:12` | Feed/composer tags | tag groups, selected |
| `CategoryTabManagerSheet` | `lib/widgets/topic/category_tab_manager_sheet.dart:147` | Home tab manager | pinned tabs |
| `MojianCategorySheet` | `lib/widgets/topic/mojian_category_sheet.dart:75` | Mojian category picker | categories/sidebar sections |
| `ExportSheet` | `lib/widgets/share/export_sheet.dart:29` | Topic more → export | Markdown/HTML/Notion, scope |
| `ShareImagePreview` | `lib/widgets/share/share_image_preview.dart` | Share as image | theme, post range |
| `AccountSwitcherSheet` | `lib/widgets/accounts/account_switcher_sheet.dart:32` | Profile header / switch account | saved accounts, add/remove |
| `NotificationLevelButton` sheet | `lib/widgets/common/notification_level_button.dart:77` | Category/tag/topic subscribe | levels |
| `StickerPicker` / market | `lib/widgets/markdown_editor/sticker_picker.dart`, `lib/widgets/markdown_editor/sticker_market_sheet.dart` | Emoji panel | packs, search |
| `EmojiSearchSheet` | `lib/widgets/markdown_editor/emoji_picker.dart:213` | Emoji panel search | query |
| `VoiceRecorderSheet` | `lib/widgets/markdown_editor/voice_recorder_sheet.dart:45` | Composer media → voice | duration, waveform |
| `PollBuilderDialog` | `lib/widgets/markdown_editor/poll_builder_dialog.dart:178` | Toolbar poll | poll spec |
| `CalloutEditDialog` | `lib/widgets/markdown_editor/rich_composer/callout_edit_dialog.dart:62` | Rich editor callout | type/title |
| `LocalDateEditDialog` | `lib/widgets/markdown_editor/rich_composer/local_date_edit_dialog.dart:22` | Rich editor local date | date/time/timezone |
| `CryptoEncryptSheet` / `DecryptSheet` | `lib/widgets/crypto/crypto_encrypt_sheet.dart`, `lib/widgets/crypto/crypto_decrypt_sheet.dart` | `[encrypt]` block / selection decrypt | algorithm, password |
| `AiModelSelectSheet` | `lib/widgets/ai/ai_model_select_sheet.dart:21` | AI panel | providers/models |
| `AiBottomToolsSheet` | `lib/widgets/ai/ai_bottom_tools_sheet.dart:20` | AI composer tools | actions |
| `AiQuickPromptsSheet` | `lib/widgets/ai/ai_quick_prompts_sheet.dart:23` | AI panel | presets |
| `AiTranslationSheet` | `lib/widgets/ai/ai_translation_sheet.dart:21` | Post more → translate | cooked HTML, model |
| `LdStoreCheckoutSheet` | `lib/pages/ld_store/ld_store_checkout_sheet.dart:27` | Store buy | qty, coupon, quote |
| `LdStoreAuthDialog` | `lib/pages/ld_store/ld_store_common.dart:81` | Store auth | connect flow |
| `CfSelectPrivacyDialog` | `lib/pages/network_settings_page/widgets/cf_select_privacy_dialog.dart:16` | First launch / privacy | enable/keep off |
| `IosCertInstallSheet` | `lib/pages/network_settings_page/widgets/ios_cert_install_dialog.dart:28` | DoH cert install | download/install/trust |
| `DnsRecordsSheet` | `lib/pages/network_settings_page/doh_detail_settings_page.dart:982` | DNS cache records | search/group |
| `CustomNodesAddDialog` | `lib/pages/network_settings_page/custom_nodes_page.dart:360` | Add custom node | IP/domain |
| `ShortcutHelpDialog` | `lib/widgets/shortcut_help_overlay.dart:15` | `?` | grouped bindings |
| `SpotlightOverlay` | `lib/widgets/common/spotlight_overlay.dart` | First-use coach marks | target key/message |
| `LoadingDialog` | `lib/widgets/common/loading_dialog.dart` | Blocking progress | message |
| `ErrorDetailsSheet` | `lib/widgets/common/error_view.dart:210` | Error view details | error/stack |

---

## 4. Components / buttons

### 4.1 Shell and navigation

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `AdaptiveScaffold` | `lib/widgets/layout/adaptive_scaffold.dart:30` | — | Bottom nav (<600 dp) or rail; `extendBody`; drawer + notification overlay in Stack; VS Code activity bar. |
| `AdaptiveNavigationRail` | `lib/widgets/layout/adaptive_navigation.dart:35` | destination icon/label | Selected pill, top/bottom groups, category shortcuts, add-category button. |
| `_AnimatedBottomNav` | `lib/widgets/layout/adaptive_scaffold.dart:324` | icon + label | Labelless/floating variants; tap selected tab dispatches scroll-top/refresh; double-tap configured in settings. |
| `NotificationIconButton` | `lib/widgets/common/notification_icon_button.dart` | bell | Unread badge; opens quick panel. |
| `SiteSwitchButton` | `lib/widgets/layout/site_switch_button.dart` | site logo | Icon / extended / capsule; restarts engine for other site. |
| `MojianBrand` | `lib/widgets/layout/mojian_brand.dart` | 「c」seal + CFluxDo | Wide rail brand. |
| `CategoryShortcuts` | `lib/widgets/layout/category_shortcuts.dart` | category icons | Pinned category shortcuts in rail. |
| `ControlledCategoryDrawer` | `lib/widgets/topic/category_drawer.dart:66` | ☰ / edge swipe | Categories, tags, sidebar sections, pinned manage, search, order up/down. |
| `SidebarNotificationPanel` | `lib/widgets/notification/notification_quick_panel.dart:112` | — | Desktop right overlay, mobile modal; drag handle, “view all”. |
| `HostBottomBarAvoider` | `lib/widgets/layout/host_bottom_bar_avoider.dart` | — | Keeps FABs above host bottom bar. |

### 4.2 Topic list and cards

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `TopicsFab` | `lib/widgets/topics/topics_fab.dart:18` | `+`, refresh, drafts | Morphing FAB; refresh mode on scroll-up; menu with create/drafts. |
| `TopicFilterMenuButton` | `lib/widgets/topic/topic_filter_menu.dart:29` | filter name + ▾ | Aggregates filter mode (latest/new/unread/unseen/top/hot), new subset, sort + asc, dismiss, tag selection. Counts from tracking state. |
| `SortAndTagsBar` | `lib/widgets/topic/sort_and_tags_bar.dart` | sort + tags | Callback-only bar. |
| `TopicCard` / `PaintedTopicCard` | `lib/widgets/topic/topic_card.dart:128`, `lib/widgets/topic/painted_topic_card.dart:33` | category dot, title, tags, excerpt, avatars, replies/likes/views, time | Pinned/read/unread states; middle-click opens pane; long-press preview; right-click desktop; animated category/vote badges. |
| `VscodeTopicRow` | `lib/widgets/topic/vscode_topic_row.dart:12` | file icon, title, pin/lock, unread dot | Explorer-style row, 22 px indent + guide line. |
| `TopicExpandableExcerpt` | `lib/widgets/topic/topic_expandable_excerpt.dart` | text + images | “查看更多”; optional first-post fetch. |
| `TopicBadges` | `lib/widgets/common/topic_badges.dart:31` | tag/category chips, lock icon | Removable variants. |
| `TopicListSkeleton` | `lib/widgets/topic/topic_list_skeleton.dart` | — | Shimmer list. |
| `KeywordFilterHintBar` | `lib/widgets/topic/keyword_filter_hint_bar.dart` | hidden count | Opens keyword/blocklist manager. |
| `TopicListUpdateBanner` | `lib/widgets/topic/topic_list_update_banner.dart` | “N new” | Prefetches and merges new topics. |
| `SearchCapsule` | `lib/widgets/common/search_capsule.dart` | search icon + hint | Morphs header into 40×40 icon. |

### 4.3 Topic detail, posts, reading chrome

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `TopicDetailOverlay` | `lib/pages/topic_detail_page/widgets/topic_detail_overlay.dart` | reply FAB, bottom bar, progress pill, reader bar/timeline | Single overlay for classic/Mojian/VS Code. |
| `TopicBottomBar` | `lib/pages/topic_detail_page/widgets/topic_bottom_bar.dart:12` | filter, share, browser, top | Dockable; filter chip label changes. |
| `MojianReaderBar` | `lib/pages/topic_detail_page/widgets/mojian_reader_chrome.dart:39` | “写回复…”, floor `n/N`, like, bookmark, thin progress line | 56 dp + safe area. |
| `MojianTimeline` | `lib/pages/topic_detail_page/widgets/mojian_reader_chrome.dart:265` | date/floor ticks | Right-side timeline, tap to jump, collapse/expand. |
| `TopicProgress` / `TopicTimelineSheet` | `lib/widgets/topic/topic_progress.dart:103` | floor capsule / timeline | Tap opens sheet; swipe/long-press gestures. |
| `PostHeader` | `lib/widgets/post/post_item/widgets/post_header.dart` | avatar, username, title/flair, time, edits, granted badge, anniversary, whisper | Avatar tap opens user card; long-press radial actions in nested view. |
| `PostActionBar` | `lib/widgets/post/post_item/widgets/post_action_bar.dart:26` | replies, like/reaction, bookmark, share, more | Reaction button long-press opens picker with drag selection; desktop hover 300 ms. |
| `PostFooterSection` | `lib/widgets/post/post_item/widgets/post_footer_section/post_footer_section.dart` | like, reply, bookmark, share, more | Optimistic reaction toggle; bookmark write-through + Notion sync; reply inline/sheet. |
| `PostReactionPicker` | `lib/widgets/post/post_item/widgets/post_reaction_picker.dart` | reaction emoji grid | Touch drag / desktop hover; returns selected reaction. |
| `PostSolutionBanner` | `lib/widgets/post/post_item/widgets/post_solution_banner.dart` | “已解决 N 解决方案” | Expand/collapse accepted answers; jump. |
| `PostSolutionStamp` | `lib/widgets/post/post_item/widgets/post_stamp_painter.dart` | 已解决/未解决 stamp | Watermark overlay. |
| `PostVotingControl` | `lib/widgets/post/post_item/widgets/post_voting_control.dart` | ▲/▼ + score | Q&A vote, voters sheet, comments. |
| `BoostBubble` / `BoostDanmaku` | `lib/widgets/post/post_boost/boost_bubble.dart:11`, `lib/widgets/post/post_boost/boost_danmaku.dart:29` | avatar stack, text | Boost bubbles; optional danmaku overlay on first post. |
| `PostLinks` | `lib/widgets/post/post_links.dart` | “引用此帖的链接” | Collapsible inbound links. |
| `PostSignatureBlock` | `lib/widgets/post/post_signature_block.dart` | signature HTML | Gated by site setting + local toggle + non-empty. |
| `WhisperIndicator` | `lib/widgets/post/whisper_indicator.dart` | eye-off | Staff-only post marker. |
| `EditsIndicator` | `lib/widgets/post/post_revision/edits_indicator.dart` | pencil + count | Opens revision view. |
| `TopicTocPanel` / `TopicTocFab` | `lib/pages/topic_detail_page/widgets/topic_toc_panel.dart` | TOC icon, headings | Side panel or FAB; DiscoTOC only at first post. |
| `TopicMoreTopics` | `lib/pages/topic_detail_page/widgets/topic_more_topics.dart` | suggested topics | Horizontal/vertical list. |
| `TopicVoteButton` | `lib/pages/topic_detail_page/widgets/topic_vote_button.dart:13` | ▲ vote / ✓ voted | Topic voting plugin; voters. |
| `TopicNotificationButton` | `lib/widgets/topic/topic_notification_button.dart` | bell levels | Level sheet. |
| `AssignSheet` | `lib/widgets/topic/assign_sheet.dart:133` | person-add | Assign user/group, note, status. |
| `TypingIndicator` | `lib/pages/topic_detail_page/widgets/typing_indicator.dart` | “X 正在输入…” | Presence-driven. |

### 4.4 Composer

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `MarkdownToolbar` | `lib/widgets/markdown_editor/markdown_toolbar.dart:58` | image, attachment, media, heading, bold, italic, strike, lists, link, quote, callout, template, inline code, code block, insert block, spoiler, encrypt, poll, TOC, image grid | Anchored/expanded grid/desktop workbench; upload count badge; poll/voice special flows. |
| `EditorTool` registry | `lib/widgets/markdown_editor/editor_tools.dart:39-240` | 20 tools | Single source for toolbar, grid, quick panel, shortcuts. |
| `ComposerWorkbench` | `lib/widgets/markdown_editor/composer_workbench.dart` | tools row + controls | Tool island expands upward, keeps shell. |
| `ComposerDesktopWorkbench` | `lib/widgets/markdown_editor/composer_desktop_workbench.dart` | two-column tools | Wide desktop; narrow collapses to one bar. |
| `ComposerSubmitButton` | `lib/widgets/markdown_editor/composer_submit_button.dart` | circular send | Launches immediately; submit state. |
| `ComposerModeButton` | `lib/widgets/markdown_editor/composer_view_mode_switcher.dart` | rich/source | Switches editor kernel with no coexistence. |
| `ComposerPreviewButton` | same | eye | 1:1 Discourse cook preview. |
| `ContentActionsButton` | `lib/widgets/markdown_editor/content_actions_button.dart` | undo/redo, cut/copy/paste | Source mode actions. |
| `CursorSwipeControl` | `lib/widgets/markdown_editor/cursor_swipe_control.dart` | arrow pad | Swipe cursor; vertical move. |
| `UploadTaskPanel` | `lib/widgets/markdown_editor/uploads/upload_task_panel.dart` | per-file progress, cancel, retry | Insertion anchor; tasks reorder. |
| `EmojiStickerPanel` | `lib/widgets/markdown_editor/emoji_sticker_panel.dart` | emoji / stickers tabs | Swipe between panels. |
| `ComposerQuickPanel` | `lib/widgets/markdown_editor/composer_quick_panel.dart` | searchable commands | `Ctrl/Cmd+Shift+P`. |
| `ComposerToolsPanel` | `lib/widgets/markdown_editor/composer_tools_panel.dart` | grid of all tools | Pull-down to expand, pull-up to dismiss. |
| `ComposerTablePanel` | `lib/widgets/markdown_editor/composer_table_panel.dart` | rows/cols | Keeps input focus. |
| `ComposerHeaderActions` | `lib/widgets/markdown_editor/composer_header_actions.dart` | close, draft, submit | Shared create/edit/reply. |
| `ComposerDraftStatus` | `lib/widgets/markdown_editor/composer_draft_status.dart` | “saved/unsaved” | Menu entry; follows save result. |
| `LinkInsertDialog` | `lib/widgets/markdown_editor/link_insert_dialog.dart:17` | URL + title | Site search autocomplete; protocol normalization. |
| `PollBuilderDialog` | `lib/widgets/markdown_editor/poll_builder_dialog.dart:178` | type/options/limits | Emits BBCode. |
| `StickerPicker` / market | `lib/widgets/markdown_editor/sticker_picker.dart`, `lib/widgets/markdown_editor/sticker_market_sheet.dart` | packs | Add/remove, paged. |

### 4.5 Chat

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `ChatChannelPage` app bar | `lib/pages/chat/channel/chat_channel_page.dart:1224-1285` | close selection, search, summarize, refresh, more | Thread title, typing, member count. |
| `_ChatComposer` | `lib/pages/chat/channel/_chat_composer.dart:11` | reply/edit banner, emoji, attach, send/check | Staged upload; Enter send; intent; templates; time insert; camera/gallery/file. |
| `_MessageBubble` | `lib/pages/chat/channel/_message_bubble.dart` | avatar, name, time, edited, reactions, thread row, failed row | Long-press mobile menu, right-click desktop, hover bar; jumbo emoji; reply ref. |
| `ChatMessageMenu` | `lib/pages/chat/channel/chat_message_menu.dart` | reply, copy link, bookmark, copy, select, edit, pin/unpin, flag, delete/restore | Reaction bar with add. |
| `ChatChannelInfoPage` | `lib/pages/chat/chat_channel_info_page.dart:24` | members, category, retention, mute, threading, notification level, leave | Rename group, upgrade to group. |
| `NewChatSheet` | `lib/pages/chat/new_chat_sheet.dart` | user picker | Multi-select; DM/group. |
| `ChatSearchPage` | `lib/pages/chat/chat_search_page.dart:19` | search field | Global/in-channel. |
| `ChatFlagSheet` | `lib/pages/chat/chat_flag_sheet.dart:29` | flag reason | — |

### 4.6 Notifications, PM, bookmarks, reading lists

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `NotificationItem` | `lib/widgets/notification/notification_item.dart:27` | type icon + actor + text + time | Tap routes by type; unread dot; mark read. |
| `NotificationQuickPanel` | `lib/widgets/notification/notification_quick_panel.dart:26` | bell, mark-all-read, view all | Desktop slide-in / mobile sheet. |
| `BookmarkEditSheet` | `lib/widgets/bookmark/bookmark_edit_sheet.dart:32` | name, reminder, delete | Name autocomplete from existing facets. |
| `BookmarkEditSheetLauncher` | `lib/widgets/bookmark/bookmark_edit_sheet_launcher.dart` | — | Shared topic/post launch + trace logging. |
| `BookmarksWorkspaceTabBar` | `lib/widgets/bookmark/bookmarks_workspace_tab_bar.dart:9` | bookmark tab + topic tabs | Close, switch, search. |
| `BookmarksListContent` | `lib/widgets/bookmark/bookmarks_list_content.dart` | bookmark cards, reminder band | Name filter, expired reminder styling. |
| `ReadLaterBubble` | `lib/widgets/read_later/read_later_bubble.dart:10` | layers icon + count | Draggable, edge-snap, tap opens overlay. |
| `ReadLaterOverlay` | `lib/widgets/read_later/read_later_overlay.dart:23` | title, cards, remove, progress pill | Blurred full-screen, horizontal cards, staggered entrance. |
| `PrivateMessagesPage` tabs | `lib/pages/private_messages_page.dart:169-175` | Inbox/Sent/Archive | New PM; master-detail. |
| `PmRecipientField` | `lib/widgets/post/pm_recipient_field.dart` | recipient chips | Users + messageable groups. |

### 4.7 Search, profile, badges

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `SearchPage` | `lib/pages/search_page.dart:60` | search field, filter, sort | Recent searches, advanced filters, user results, AI semantic toggle, preview on long-press. |
| `SearchFilterPanel` | `lib/widgets/search/search_filter_panel.dart:21` | category, tags, status, date range | Bottom sheet; active filter chips. |
| `SearchPostCard` | `lib/widgets/search/search_post_card.dart` | title, blurb, avatar, stats | Highlighted query; prewarm; long-press preview. |
| `UserCard` | `lib/widgets/user/user_card.dart:458` | avatar, name, bio, stats, actions | Docked/floating card; follow, message, chat, ignore/mute, filter. |
| `AvatarActionMenu` | `lib/widgets/user/avatar_action_menu.dart:71` | profile, PM, mention, filter, copy | Long-press/right-click avatar. |
| `CommunityScoreTile` | `lib/widgets/community_score_tile.dart` | gamification score | Opens leaderboard. |
| `ProfileStatsCard` | `lib/widgets/profile_stats_card.dart` | configurable stats | Drag-edit page. |
| `BadgeUIUtils` / badge page | `lib/widgets/badge/badge_ui_utils.dart:7`, `lib/pages/badge_page.dart:26` | badge icon/name/grantees | — |

### 4.8 Settings and network widgets

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `SettingsGroupPage` | `lib/widgets/settings/settings_group_page.dart:15` | section headers + segmented cards | Data-driven; highlight/scroll to ID. |
| `MojianMenuRow` | `lib/widgets/common/mojian_menu_row.dart:9` | line icon + title + value + chevron | Flat settings rows. |
| `MojianSectionLabel` | `lib/widgets/common/mojian_section_label.dart:7` | spaced serif label | Section header. |
| `MojianLedgerCard` | `lib/widgets/common/mojian_ledger_card.dart:11` | seal icon + caption + value | Balance cards. |
| `ConnectionStatusCard` | `lib/pages/network_settings_page/widgets/connection_status_card.dart:90` | status dot + title + details + retry | Racing/verifying/accel off/VPN paused/start failed. |
| `DohSettingsCard` | `lib/pages/network_settings_page/widgets/doh_settings_card.dart:25` | switch, server, port, restart | Accel toggle + proxy status. |
| `CfSelectCard` | `lib/pages/network_settings_page/widgets/cf_select_card.dart:22` | mode segmented, share switch, custom nodes | Local atlas / atlas only. |
| `IpFamilyCard` | `lib/pages/network_settings_page/widgets/ip_family_card.dart:11` | auto/v6/v4 | — |
| `HttpProxyCard` | `lib/pages/network_settings_page/widgets/http_proxy_card.dart:12` | protocol, server, auth, test | HTTP/SOCKS5/SS. |
| `CompatModeCard` | `lib/pages/network_settings_page/widgets/compat_mode_card.dart:85` | WebView adapter switch | Session compat hint. |
| `RateLimitCard` | `lib/pages/network_settings_page/widgets/rate_limit_card.dart:13` | presets, concurrent, per-window, window | Reset. |
| `VpnAutoToggleCard` | `lib/pages/network_settings_page/widgets/vpn_auto_toggle_card.dart:11` | detection mode, probe result, recheck | Suppresses accel while VPN. |
| `ErudaCard` | `lib/pages/network_settings_page/widgets/eruda_card.dart:13` | devtools toggle | Reload hint. |
| `CustomNodesPage` | `lib/pages/network_settings_page/custom_nodes_page.dart:93` | node rows + status chips | Add/edit/delete, ≤8. |
| `DnsRecordsSheet` | `lib/pages/network_settings_page/doh_detail_settings_page.dart:982` | grouped records | Copy, ECH/sticky chips. |

### 4.9 Store, CDK, rewards, mini-apps

| Component | File | Labels / icons | Behavior |
|---|---|---|---|
| `LdStoreCard` | `lib/widgets/ld_store_card.dart` | storefront | Public stats or authorized todo counts (pending pay/receive/unread/coupons). |
| `LdcBalanceCard` | `lib/widgets/ldc_balance_card.dart` | LDC balance | Enable/authorize. |
| `CdkBalanceCard` | `lib/widgets/cdk_balance_card.dart` | CDK balance | Enable/authorize. |
| `LdShopProductCard` | `lib/pages/ld_store/ld_store_home_page.dart:513` | image, price, sold, stock | Opens product. |
| `CdkSurfaceCard` / `CdkContentBox` | `lib/pages/cdk/cdk_widgets.dart:19`, `:53` | — | CDK visual surfaces. |
| `CdkSessionGate` | `lib/pages/cdk/cdk_widgets.dart:127` | login CTA | OAuth gate. |
| `LdcRewardSheet` | `lib/modules/ldc_reward/widgets/ldc_reward_sheet.dart:42` | quick amounts, custom, note | Confirm + distribute. |
| `MiniAppIcon` | `lib/pages/mini_app/mini_app_icon.dart` | app icon | Fallback. |
| `Metaverse` cards | `lib/pages/metaverse_page.dart:285-460` | LDC / CDK / store / soon | Enable, open. |

---

## 5. Gestures / interactions

### 5.1 Touch and pointer

| Gesture | Where | Effect | Evidence |
|---|---|---|---|
| Tap topic card | Feed | Open topic in pane or full page; middle-click opens pane | `lib/pages/topics_page.dart:3459-3505`; `lib/widgets/topic/topic_card.dart:32`, `:140-165` |
| Long-press topic card / right-click | Feed, bookmarks, search | Morphing `TopicPreviewDialog` with actions (open, bookmark, read later, share, etc.) | `lib/widgets/topic/topic_item_builder.dart:107-116`; `lib/widgets/topic/topic_preview_dialog.dart:43` |
| Long-press post like | Post footer | Reaction picker opens; drag to highlight; release selects; 200 ms threshold | `lib/widgets/post/post_item/widgets/post_action_bar.dart:194-230`; `lib/widgets/post/post_item/widgets/post_reaction_picker.dart` |
| Desktop hover like | Post footer | 300 ms hover opens reaction picker; click selects | `lib/widgets/post/post_item/widgets/post_action_bar.dart:232-243` |
| Long-press progress pill | Topic detail | Radial half-circle menu, 200 ms; drag to select, dead zone cancels; press ring fills | `lib/pages/topic_detail_page/widgets/topic_progress_gestures.dart:26-160`; `lib/widgets/common/radial_long_press_menu.dart:709-807` |
| Swipe progress pill ←/→/↑ | Topic detail | Configurable actions (21 choices; default open timeline/scroll top/reply/bookmark/share/AI) | `lib/pages/topic_detail_page/widgets/topic_progress_gestures.dart`; `lib/pages/topic_detail_page/widgets/progress_gesture_action_meta.dart:9-100`; `lib/providers/preferences_provider.dart:52-91` |
| Long-press avatar (nested gutter) | Nested replies | Radial user actions | `lib/widgets/nested/nested_post_gutter.dart`; `lib/widgets/common/radial_long_press_menu.dart` |
| Long-press chat message | Chat | Mobile action overlay (reaction bar + menu) | `lib/pages/chat/channel/_message_bubble.dart:652-667` |
| Right-click chat message | Desktop | Context menu at pointer | `lib/pages/chat/channel/_message_bubble.dart:666-668` |
| Hover chat row | Desktop | Hover action bar | `lib/pages/chat/channel/_message_bubble.dart:803-900` |
| Pull-to-refresh | Feed, notifications, chat, bookmarks, history, drafts, etc. (41 `onRefresh` call sites) | Refresh list; desktop refresh shortcut triggers same animation | `lib/pages/topics_page.dart:3668`; `lib/widgets/desktop_refresh_indicator.dart:17-20` |
| Swipe right from left edge | Any non-fullscreen page | iOS-style back; configurable “full-screen swipe back” anywhere except horizontal scrollers/platform views | `lib/widgets/common/fullscreen_swipe_back.dart:41-80`; `lib/providers/preferences_provider.dart:162-166` |
| Horizontal swipe feed at first tab | Feed | Drags category drawer open frame-by-frame | `lib/pages/topics_page.dart:579-676`; `lib/widgets/topic/category_drawer.dart:37-66` |
| Drag pane divider | Wide layouts | Resize master/detail, 240 px min, ratio clamp | `lib/widgets/layout/draggable_divider.dart:24-40`; `lib/widgets/layout/master_detail_layout.dart:46-90` |
| Drag read-later bubble | Anywhere | Move + edge snap | `lib/widgets/read_later/read_later_bubble.dart:94-100`; `lib/widgets/floating_widget_mixin.dart` |
| Swipe image viewer down/up | Image viewer | Drag-to-dismiss with scale/opacity; tap toggles chrome | `lib/pages/image_viewer_page.dart:996-1010`; `packages/extended_image_lite/lib/src/gesture/slide_page.dart:11` |
| Double-tap image | Image viewer | Zoom in/out at point | `lib/pages/image_viewer_page.dart:1033`, `:1182`, `:1276` |
| Pinch/drag image | Image viewer | Zoom/pan with bounds | `extended_image_lite` gesture surface |
| Swipe gallery | Image viewer | Previous/next image | `lib/pages/image_viewer_page.dart:1210-1230` |
| Long-press image | Post content / viewer | Context menu: zoom, copy image, copy link, save, share, quote, copy all, close | `lib/widgets/common/image_context_menu.dart:23-190` |
| Double-tap video | Video player | Play/pause (no side-zone seek) | `lib/widgets/media_player/controls/media_gesture_layer.dart:14-25`, `:269-285` |
| Horizontal drag video | Video player | Seek; drag to top 1/8 cancels | `lib/widgets/media_player/controls/media_gesture_layer.dart:28-190` |
| Vertical drag video | Video player | Volume (right) / brightness (left) with HUD | `lib/widgets/media_player/controls/media_gesture_layer.dart:295-299`; `lib/widgets/media_player/controls/volume_brightness_indicator.dart` |
| Long-press video | Video player | 2× speed while held | `lib/widgets/media_player/controls/media_gesture_layer.dart:253-264` |
| Mouse wheel over video | Desktop | Volume | `lib/widgets/media_player/controls/media_gesture_layer.dart` |
| Long-press toolbar tool with menu | Composer | Opens submenu (heading, media, callout, insert block) | `lib/widgets/markdown_editor/markdown_toolbar.dart:1280-1330` |
| Drag composer tools panel | Composer | Pull down to expand / up to dismiss, with physics handoff | `lib/widgets/markdown_editor/composer_tools_panel.dart:31-120` |
| Drag cursor pad | Composer | Move cursor by grapheme; vertical move | `lib/widgets/markdown_editor/cursor_swipe_control.dart` |
| Swipe emoji/sticker panel | Composer | Switch tabs | `lib/widgets/markdown_editor/emoji_sticker_panel.dart` |
| Drag bottom-nav items | Bottom nav settings | Reorder with haptics | `lib/pages/bottom_nav_settings_page.dart:348-380` |
| Drag sidebar links | Sidebar section editor | Reorder; save once | `lib/pages/sidebar_section_edit_page.dart:320-330`, `:451-457` |
| Swipe popup menus | All custom menus | Swipe to dismiss | `packages/common_ui/lib/src/dismissible_popup_menu.dart`; `SwipeDismissiblePopupMenuButton` |
| Double-tap selected bottom tab | Shell | Configurable: none / scroll top / refresh | `lib/navigation/nav_action_bus.dart:20-33`; `lib/settings/definitions/bottom_nav_defs.dart:66-90` |
| Single tap selected bottom tab | Shell | Configurable: scroll top / refresh / none | same |
| Middle-click topic | Desktop | Open in detail pane | `lib/widgets/topic/topic_card.dart:32`, `:140-165` |
| Mouse side button (button 4) | Desktop | `maybePop` | `lib/main.dart:945-950` |

### 5.2 Keyboard / IME

| Input | Scope | Action | Evidence |
|---|---|---|---|
| `Alt+←` (mac `Cmd+[`) | Global | Back | `lib/models/shortcut_binding.dart:268-280` |
| `/` | Global | Search | `:283` |
| `Ctrl/Cmd+,` | Global | Settings | `:288` |
| `Esc` | Layered | Close overlay → pane → route fallback | `lib/widgets/esc_fallback_observer.dart`; `lib/widgets/keyboard_shortcut_handler.dart:119-206` |
| `F5` / `Cmd+R` | Global | Refresh | `lib/models/shortcut_binding.dart:302` |
| `?` | Global | Shortcut help | `:309` |
| `J` / `K` | List/detail | Next/previous item or post | `:315-323` |
| `Enter` | List/detail | Open item | `:325` |
| `` ` `` | Wide | Switch pane focus | `:330` |
| `Ctrl/Cmd+Shift+N` | Global | Notification panel | `:335` |
| `Alt+1` / `Alt+2` | Global | Home / Profile tab | `:342-350` |
| `Ctrl/Cmd+N` | Global | New topic | `:352` |
| `Alt+[` / `Alt+]` | Feed | Previous/next category tab | `:359-367` |
| `Ctrl/Cmd+L` | Detail | Toggle AI panel | `:369` |
| `Shift+3` | Topic | Jump to floor | `:378` |
| `Shift+L` | Topic | First unread | `:386` |
| `Shift+R` / `Shift+S` / `F` | Topic | Reply / share / bookmark | `:391-401` |
| `R` / `Q` / `L` / `S` / `B` / `E` / `Shift+1` / `D` | Post | Reply / quote / like / share / bookmark / edit / flag / delete | `:408-446` |
| `Ctrl/Cmd+B`, `I`, `E`, `K`, `Shift+X` | Composer | Bold, italic, inline code, link, strike | `lib/widgets/markdown_editor/composer_shortcuts.dart:85-125` |
| `Ctrl/Cmd+Shift+7/8/9` | Composer | Numbered list, bullet list, quote | `:126-150` |
| `Ctrl/Cmd+Alt+1..4` | Composer | Heading 1–4 | `:151-170` |
| `Ctrl/Cmd+Shift+P` | Composer | Quick panel | `lib/widgets/markdown_editor/composer_shortcuts.dart:66-72` |
| `Ctrl/Cmd+Enter` | Composer | Submit | `lib/widgets/markdown_editor/composer_shortcuts.dart:75-80` |
| `Enter` | Chat composer | Send (Shift+Enter newline) | `lib/pages/chat/channel/_chat_composer.dart:1032` send intent |
| `Ctrl/Cmd+Enter` | Reply sheet | Submit | `lib/widgets/post/reply_sheet.dart` |
| Any key | Global | Marks user activity/presence | `lib/main.dart:1500-1510` |

IME specifics: `KeyboardFocusGuard` suppresses keyboard re-open when an overlay closes (`lib/main.dart:867`); chat uses a `SendIntent`/`Shortcuts` layer so Enter works with IME composition; composer rich editor owns its IME client (`packages/fluxdo_render/lib/src/editor/input/editor_ime_client.dart`); `android/app/src/main/kotlin/com/github/lingyan000/fluxdo/InteractiveKeyboardChannel.kt` exposes keyboard height on Android.

### 5.3 Back / navigation semantics

1. Android predictive back: root uses `PopScope`; first back shows “press again to exit” unless `exitOnSingleBack` (`lib/main.dart:1718-1760`).
2. Category drawer consumes back via `LocalHistoryEntry`; notification panel and pane projection consume before root (`lib/main.dart:1740-1755`).
3. Master-detail: `isStacked ? pop() : clear()` is the standard back contract (`lib/widgets/layout/master_detail_layout.dart:28-38`).
4. Narrow projection: detail is full-width over list, no synthetic route; back pops the pane stack (`lib/widgets/layout/pane_projection_back_scope.dart:30-40`; `lib/widgets/layout/pane_filmstrip.dart:11-60`).
5. ESC fallback: full-screen routes register automatically; nested settings navigator registers its own (`lib/pages/settings_page.dart:137-147`); shortcut-opened routes use `pushAppRoute`.

---

## 6. Theme / design

### 6.1 UI styles

`enum UiStyle { mojian, claude, classic, vscode }` (`lib/theme/mojian_theme.dart:13`). Selection is persisted in `ThemeState.uiStyle`; VS Code only offered on Windows (`appearance_defs.dart:2557+`).

| Style | Palette | Typography | Surfaces / components | Evidence |
|---|---|---|---|---|
| 墨笺 (default) | Paper `#F6F2EA`, paper2 `#EEE8DC`, paper3 `#FBF8F2`; ink `#1D1B18`, body `#2E2A25`, ink3 `#68615A`, ink4 `#A9A195`, rule `#E3DBCD`; dark paper `#12161C`; AMOLED `#000000` | Titles `MojianSerif` (宋体) w600/w700, letter-spacing 0.2; body 15/14 scale, line-height 1.72, `inkBody` | 0 elevation, 1 px rules, 10 px cards, stadium buttons; quote = 2 px accent bar no fill; flat segmented cards | `lib/theme/mojian_theme.dart:44-190`, `:330-360`, `:405-520` |
| 墨笺 accents | 朱砂 `#B23A26/#E3735A`; 黛青 `#2C5A78/#84B2D3`; 松烟 `#3B6A4E/#87BE9C`; 赭石 `#875B22/#DCAA66` | Dynamic accent from wallpaper: hue kept, saturation ≤0.62, contrast ≥4.5 against paper | Accent only for links/selected/unread/progress; buttons use ink | `lib/theme/mojian_theme.dart:16-35`, `:363-400` |
| Claude | Warm parchment `#FAF8F5`, surfaces `#F3EFEA/#EAE3D9/#DFD7CA`, text `#262320/#5E564F/#8C827A`, border `#E5DDD0`, terracotta `#DA7756`; dark warm charcoal `#181614`, accent `#E07A5F` | Global font, AppBar 19 w600, body line-height 1.6 | 12 px cards, 1 px borders, terracotta primary buttons | `lib/theme/claude_theme.dart:16-116`, `:330-380` |
| 经典 | Material 3 `fromSeed` with palette/neutral/black/transparent variants; dynamic color; optional transparent background layer | System font, body line-height 1.5 | M3 defaults, 12 px cards, 20 px popup menus | `lib/main.dart:806-860`; `lib/theme/theme_resolver.dart`; `lib/theme/app_palettes.dart` |
| VS Code (Windows) | Light: bg `#FFFFFF`, sidebar `#F8F8F8`, fg `#3B3B3B`, accent `#005FB8`, selection `#ADD6FF`; dark: `#1F1F1F`, `#181818`, `#CCCCCC`, `#0078D4`, `#264F78` | UI 11–14 px; body compact 13 px or programming mode with line numbers; code `Consolas` | Activity bar, status bar, editor title bar, terminal panel, source-style post body | `lib/theme/vscode_theme.dart:10-82`, `:280-330`; `lib/widgets/topic/vscode_topic_row.dart:12` |

### 6.2 Layout, spacing, surfaces

| Token / rule | Value | Evidence |
|---|---|---|
| Breakpoints | mobile < 600, tablet < 1200, desktop ≥ 1200 | `lib/utils/responsive.dart:5-15` |
| Max reading width | 800 | `lib/utils/responsive.dart:15`; `lib/widgets/layout/constrained_content.dart` |
| Master pane | 380 (440 wide), min detail 400 (480 wide) | `lib/utils/responsive.dart:24-38` |
| Min pane absolute | 240 | `lib/widgets/layout/master_detail_layout.dart:64` |
| Rail width | 72, extended 180, VS Code activity bar fixed | `lib/widgets/layout/adaptive_scaffold.dart:68-75` |
| Bottom bar | `extendBody: true`, translates off-screen rather than relayout | `lib/widgets/layout/adaptive_scaffold.dart:96-110` |
| Card radii | Mojian 10, Claude 12, classic 12, VS Code 0 | theme files |
| Divider | 1 px, rule color, space 1 | theme files |
| Mojian reader | bar 56 dp; timeline column 112 + 36 gap; timeline only when reading width ≥ 800 + 2×(36+112+16) = 1128 | `lib/pages/topic_detail_page/widgets/mojian_reader_chrome.dart:20-35` |
| TOC auto-expand | ≥ 800 + 2×(240+12+16) = 1336 | `lib/pages/topic_detail_page/topic_detail_page.dart:2510-2520` |
| Settings parallel | master 380, min detail 480, ratio 0.28–0.48, preferred 0.34 | `lib/pages/settings_page.dart:30-35`, `:145-155` |
| Topic card title | 15 sp default, 13–18 slider | `lib/models/topic_card_style.dart:19-60` |
| Content font scale | user multiplier on body | `lib/providers/preferences_provider.dart:107`; `lib/settings/definitions/reading_defs.dart:25` |

### 6.3 Depth, motion, background

- Page transitions are Cupertino slide (pure translate + edge shadow) on all platforms to avoid full-page `saveLayer` under Impeller; Android uses `PredictiveBackCupertinoPageTransitionsBuilder` (`lib/main.dart:623-660`). “Full-screen swipe back” wraps the same builder with a page-wide detector (`lib/widgets/common/fullscreen_swipe_back.dart:44-78`).
- M3E is enabled only for classic (and kept as a disabled `M3eFlags` extension for others, `lib/main.dart:700-740`). Pressed buttons morph stadium → 8 px over 180 ms; selected icon buttons → 12 px (`lib/main.dart:662-700`).
- Glass: `GlassSurface` with `GlassRecipe` per density; optional per-theme; bottom nav floating glass; dialog blur (`lib/widgets/common/app_glass_settings.dart`; `packages/common_ui/lib/src/glass_surface.dart`).
- Transparent/neutral/AMOLED: classic supports transparent background layer + neutral surfaces + pure black; Mojian/Claude support AMOLED but not transparency (`lib/settings/definitions/appearance_defs.dart:263-320`; `lib/main.dart:700-770`).
- Paper shader: `GrainGradient` corners shader + three radial glows, colors from color scheme; used by download dialog and ambient backgrounds (`lib/widgets/common/grain_gradient_background.dart:8-80`; `packages/paper_shaders`).
- Mojian page furniture: paper background, hairline rules, serif section labels, ledger cards, seal brand, no colored icon tiles (`lib/widgets/common/mojian_ledger_card.dart:11`; `lib/widgets/common/mojian_menu_row.dart:9`; `lib/widgets/common/mojian_section_label.dart:7`).
- Desktop chrome: VS Code activity bar, editor title bar showing topic identity, status bar with site/#topic/language/“Windows”, terminal panel sharing height with reader, draggable divider, filmstrip pane transitions (`lib/widgets/layout/vscode_workbench_chrome.dart:18-220`; `lib/widgets/layout/vscode_terminal_panel.dart:9-40`; `lib/widgets/layout/pane_filmstrip.dart:62-140`).

### 6.4 Icons and imagery

- One icon package: Material Symbols Rounded via `app_icons`; filled state is `Icon(..., fill: 1)` rather than a different glyph (`packages/app_icons/lib/app_icons.dart:1-20`; `lib/main.dart:615-625`).
- Avatars: `SmartAvatar` with blob/MD5 cache; animated avatars use native decoder; glow rules for linux.do groups/users (`lib/widgets/common/smart_avatar.dart`; `lib/config/sites/linuxdo.dart:8-22`).
- Topic cards: optional painted single-`RenderObject` card (`PaintedTopicCard`) with prewarmed paragraph layouts; widget fallback for custom cards (`lib/widgets/topic/topic_card_layout.dart`; `lib/widgets/topic/topic_card_prewarmer.dart`).
- Post rendering: `fluxdo_render` node model + custom selection, not `flutter_widget_from_html`; Discourse cook bundle runs locally via QuickJS for 1:1 preview (`docs/render_refactor_plan.md`; `lib/services/discourse_cook_service.dart`; `packages/fluxdo_render/lib/src`).

---

## 7. Feature matrix

Legend: ✅ full native UI; ◐ partial / read-only / plugin-dependent; ○ shell only.

| Area | Feature | Status | Evidence / notes |
|---|---|---|---|
| Feed | Latest / New (all/topics/replies) / Unread / Unseen / Top / Hot | ✅ | `TopicListFilter` (`lib/providers/topic_list/filter_provider.dart:7-21`); counts from tracking state |
| Feed | Category + multi-tag filters, sort/ascending, dismiss | ✅ | `getFilteredTopics`; `TopicFilterMenuButton` |
| Feed | Pinned category tabs, reorder, category drawer, sidebar sections | ✅ | `lib/providers/pinned_categories_provider.dart`; `lib/widgets/topic/category_drawer.dart`; `lib/services/discourse/_sidebar_sections.dart` |
| Feed | Local keyword/user blocklist, hint bar | ✅ | `lib/utils/topic_keyword_filter.dart`; `lib/utils/blocked_user_filter.dart` |
| Feed | New-topic banner, background prefetch, auto-load, scroll-to-top, FAB refresh | ✅ | `lib/widgets/topic/topic_list_update_banner.dart`; `lib/widgets/topic/topic_list_updates_mixin.dart`; `lib/pages/topics_page.dart:3355-3450` |
| Topic detail | Post stream, floors, jump, read timings, unread tracking | ✅ | `getTopicDetail`, `topicsTimings` |
| Topic detail | Filters: hot / author / other user / top-level / activity / nested | ✅ | `lib/pages/topic_detail_page/actions/_filter_actions.dart`; `topic_more_menu_actions` |
| Topic detail | Nested tree view + resume position | ✅ | `/n/topic/*`; `lib/providers/nested_reading_provider.dart` |
| Topic detail | TOC (DiscoTOC), timeline sheet, progress gestures | ✅ | `lib/pages/topic_detail_page/widgets/topic_toc_panel.dart`; `lib/widgets/topic/topic_progress.dart`; `lib/pages/topic_detail_page/widgets/topic_progress_gestures.dart` |
| Topic detail | Bookmarks + reminders, read later, notification levels, share link/image, export, open browser, mark unread | ✅ | `lib/pages/topic_detail_page/topic_more_menu_actions.dart`; `lib/providers/read_later_provider.dart` |
| Topic detail | Polls (regular/multiple/number, chart bar/pie) | ✅ | `lib/widgets/content/discourse_html_content/builders/poll_builder.dart`; `/polls/vote` |
| Topic detail | Topic voting plugin | ✅ | `/voting/*`; `TopicVoteButton` |
| Topic detail | Q&A post voting + comments | ✅ | `/post_voting/*`; `lib/widgets/post/post_item/widgets/post_voting_control.dart` |
| Topic detail | Solved/accepted answer + shared issue | ✅ | `/solution/*`; `PostSolutionBanner` |
| Topic detail | Reactions (custom emoji), reaction users | ✅ | `discourse-reactions`; `PostReactionPicker` |
| Topic detail | Boosts + danmaku + boost flag | ✅ | `discourse-boosts/*`; `lib/widgets/post/post_boost/boost_danmaku.dart` |
| Topic detail | Topic assignment | ◐ | `/assign/*`; shown only when `assign_enabled` + `can_assign` |
| Topic detail | Post revisions / diff / revert / hide | ✅ | `lib/services/discourse/_revisions.dart`; `lib/widgets/post/post_revision/revision_view.dart` |
| Topic detail | Flag/report post/boost/chat | ✅ | `/post_actions`, boost flags, chat flags |
| Composer | Markdown source editor + toolbar | ✅ | `lib/widgets/markdown_editor/markdown_editor.dart`; `lib/widgets/markdown_editor/editor_tools.dart` |
| Composer | Rich semantic composer (WYSIWYG) | ✅ | `lib/widgets/markdown_editor/rich_composer/rich_composer_editor.dart`; `fluxdo_render/editor` |
| Composer | 1:1 Discourse cook preview | ✅ | `lib/widgets/markdown_editor/markdown_renderer.dart`; QuickJS cook bundle |
| Composer | Image upload, crop/compress/format, grid/carousel | ✅ | `lib/widgets/markdown_editor/image_upload_dialog.dart`; `lib/widgets/markdown_editor/image_compression_strategy.dart`; `insertBlock` |
| Composer | Attachments, S3 multipart, retry, progress | ✅ | `lib/services/discourse/_uploads.dart`; `lib/services/uploads/s3_multipart_upload.dart`; `lib/widgets/markdown_editor/uploads/upload_task_panel.dart` |
| Composer | Audio/video upload, voice message | ✅ | `.xz` rename path; `lib/widgets/markdown_editor/voice_recorder_sheet.dart` |
| Composer | Polls, tables, callouts, details, spoiler, math, TOC, encrypt, local date, template | ✅ | `lib/widgets/markdown_editor/editor_tools.dart`; `lib/widgets/markdown_editor/poll_builder_dialog.dart`; `lib/widgets/markdown_editor/rich_composer/callout_edit_dialog.dart` |
| Composer | @mention and #hashtag autocomplete | ✅ | `lib/widgets/mention/mention_autocomplete.dart`; `lib/widgets/hashtag/hashtag_autocomplete.dart`; `/composer/mentions`, `/hashtags/search.json` |
| Composer | Drafts (local + server, sequence conflict, restore) | ✅ | `lib/services/draft_controller.dart`; `lib/services/local_draft_store.dart`; `lib/services/discourse/_drafts.dart` |
| Composer | Min-length plugins (warden, reply-cost, character-counts) | ✅ (site plugins) | `lib/plugins/*`; `lib/services/composer_min_length_resolver.dart` |
| Chat | Channel list, DMs, groups, unread/mentions, star/mute | ✅ | `/chat/api/me/channels`; `lib/providers/chat/chat_channels_provider.dart` |
| Chat | Message send/edit/delete/restore, uploads, reactions, reply, threads, pins, search, summarize | ✅ | `lib/services/discourse/_chat.dart`; `lib/pages/chat/channel/chat_message_menu.dart` |
| Chat | Typing indicator, presence, notification alerts, drafts | ✅ | `/chat-reply/*`; `lib/providers/chat/chat_typing_provider.dart`; `saveChatDraft` |
| Chat | Browse/join public channels | ✅ | `lib/pages/chat/chat_browse_channels_page.dart` |
| Notifications | List, quick panel, unread badge, mark read/all, deep route by type | ✅ | 45 known notification types (46 enum values incl unknown) (`lib/models/notification.dart:21-67`) |
| Notifications | Local system notifications + background polling + foreground service | ✅ (Android) | `lib/services/local_notification_service.dart`; `lib/services/background/background_notification_service.dart`; manifest |
| Notifications | PM realtime tracking, DND, logout channel | ✅ | `lib/providers/message_bus/pm_tracking_providers.dart`; `lib/providers/message_bus/session_channel_providers.dart` |
| Bookmarks | Topic/post/chat bookmarks, names, reminders, facets, Hive cache + reconcile, Notion auto-sync | ✅ | `lib/providers/bookmarks_repository.dart`; `lib/storage/bookmark_cache_dao.dart`; `lib/services/notion/notion_bookmark_auto_sync.dart` |
| Read later | Local 10-item floating bubble + full-screen overlay + resume | ✅ | `lib/providers/read_later_provider.dart:13-90`; `lib/widgets/read_later/read_later_overlay.dart` |
| Search | Full-text topics/posts, users, tags, recent, advanced filters, in-topic search, user-content search | ✅ | `lib/pages/search_page.dart`; `lib/services/discourse/_search.dart`; `lib/widgets/search/topic_search_view.dart` |
| Search | AI semantic search | ◐ | `/discourse-ai/embeddings/semantic-search`; shown when plugin available |
| User/profile | Profile, card, summary, 9 activity tabs, follow, PM/chat, mute/ignore, stats edit | ✅ | `lib/pages/user_profile_page.dart`; `lib/services/discourse/_users.dart` |
| User/profile | Trust-level requirements, badges, invite links, pending posts | ✅ | corresponding pages |
| Settings | Appearance, reading, interaction, editor, AI, crypto, network, data, shortcuts, bottom nav | ✅ | `lib/settings/definitions/*`; `lib/providers/preferences_provider.dart:95-330` |
| Network | DoH/ECH, local gateway, local selection, atlas, custom nodes, IPv6 mode, upstream proxy, VPN auto-toggle, compat mode, rate limit, DNS cache, logs | ✅ | §2.5; `network_settings_page/*` |
| Accounts | Up to 5 saved accounts/site, secure cookie snapshots, switch + verify, needs-login flag | ✅ | `lib/services/accounts/account_store.dart:76-170`; `lib/services/accounts/account_switcher.dart` |
| Auth | WebView login, browser User-API-Key OAuth, QR handoff, hCaptcha/TOTP, email link | ✅ | §2.2 |
| Store/CDK | LD士多 catalog/cart-ish checkout/orders/coupons; CDK history/project/receive; LDC tips | ✅ | §2.4; `ld_store/*`; `cdk/*`; `ldc_reward/*` |
| Moderation | Own pending posts withdraw; flag content; staff-only content hidden by capability | ◐ | No full review queue; `lib/services/discourse/_reviewables.dart` only “my pending” |
| Plugins | Solved, reactions, boosts, post voting, assign, follow, chat, AI, presence, templates, policy, mini-apps, nested, local-date, signatures, cakeday | ✅/◐ | Plugin-dependent; UI degrades when fields absent |
| Mini-apps | Directory, detail, WebView runtime, favorites, ratings, install prompt | ✅ | `/mini-app-api/*`; `mini_app/*` |
| AI | Translation, guideline post review, topic/chat summary, semantic search, topic chat | ✅ | `lib/services/ai_translation_service.dart`; `lib/services/ai_post_review_service.dart`; `discourse-ai/*` |
| Notion | Token/db setup, template DB, topic/post export, bookmark auto-sync | ✅ | `services/notion/*`; `lib/pages/notion_settings_page.dart` |
| Crypto | `[encrypt]` blocks: encrypt/decrypt sheets, algorithm picker, key cache | ✅ | `services/crypto/*`; `crypto_*_sheet.dart` |
| Browser | In-app WebView, address bar, bookmarks/history/downloads, external handoff | ✅ | `lib/pages/webview_page.dart`; `lib/pages/my_browser_page.dart` |
| Media | Inline video with custom controls/fullscreen/speed/gestures; audio player; image viewer | ✅ (mobile); ◐ desktop | `video_player` has no Windows/Linux backend (`lib/services/media_compat_service.dart:69-70`); desktop degrades |
| Desktop | Master-detail, resizable panes, filmstrip, keyboard shortcuts, VS Code theme, terminal reply | ✅ | §6.2/6.3 |
| Desktop | Tray, background notifications, auto-update install | ○ | Not implemented; design doc D12/D13 |
| Platform | Android share sheet, install APK, QR camera, voice record, foreground service | ✅ | manifest + services |
| Platform | Passkey/WebAuthn | ◐ | Manifest permission only; no explicit UI flow |
| i18n | zh / zh-HK / zh-TW / en | ✅ | `lib/l10n/modules/*.arb`; `slang.yaml` (base `zh`); `slang` 4.14 |

---

## 8. Thread absorption checklist

Thread already ships a Discourse source (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseSource.kt`), `SourceType.DISCOURSE`, `DiscourseSourceFactory`, `DiscoursePostingConnector`, `DiscourseLoginConnector`, and contract tests. The checklist below distinguishes **generic connector work** from **Discourse/Linux.do-specific behavior** and flags what should not be absorbed.

### 8.1 Generic (belongs in Thread core / any connector)

| Capability | CFluxDo reference | Thread target | Notes |
|---|---|---|---|
| Paged topic feed with filter enum | `TopicListFilter` + `getFilteredTopics` | `Source.getChannelTopics` / `getFeedPageByCursor`; `SourceCapabilities.supportsFeedAggregation` | CFluxDo’s `latest/new/unread/unseen/top/hot` maps cleanly to channel/tag params; keep filter names connector-owned. |
| Topic detail + post stream + floor jump | `getTopicDetail`, `getPostsByNumber` | `Source.getTopicDetail` + comment paging | CFluxDo loads windows, not full pages; Thread’s cursor paging can model `post_number`/`post_ids`. |
| Reply tree / nested comments | `/n/topic/*`, `NestedPostList` | `hasSubComments` + `Comment` parent ids | Generic tree contract; do not hard-code `/n/` path. |
| Composer: create topic/reply, drafts, preview | `createTopic`, `createReply`, `lib/services/draft_controller.dart` | `PostingConnector.createThread/createReply`, `PostDraft` | Thread’s `PostDraft` already has title/content/attachment; add multi-attachment + draft key. |
| Upload with progress/retry, S3 multipart | `lib/services/discourse/_uploads.dart`, `lib/services/uploads/s3_multipart_upload.dart` | `PostingConnector` upload capability | Generic “upload asset → short URL/ID” contract; S3 is Discourse-specific transport. |
| Polls, voting, solved, reactions | `lib/services/discourse/_voting.dart`, `lib/services/discourse/_posts.dart` | New optional connectors: `PollConnector`, `ReactionConnector`, `SolutionConnector` | Capability flags, not `SourceCapabilities` booleans only. |
| Bookmarks + reminders | `bookmarkTopic/Post`, `BookmarkEditSheet` | `BookmarkConnector` (Thread has bookmark domain) | Reminder + name are Discourse fields; abstract as metadata. |
| Read-later local list | `lib/providers/read_later_provider.dart` | Reader/bookmark layer | Purely local; absorb as generic “reading queue”. |
| Search topics/comments/users/tags | `lib/services/discourse/_search.dart` | `ForumSearchConnector` (already exists) | Add tag + user search defaults; CFluxDo’s advanced filter maps to query params. |
| Notifications + deep routing | `NotificationType` (45 known values / 46 incl unknown), `NotificationItem` | `Notice`/activity domain | Keep type IDs; map unknown → generic. |
| Chat as separate surface | `/chat/*`, `ChatChannelPage` | `SocialConnector` / new `ChatConnector` | Thread has `SocialConnector`; chat is close to it but needs threads/pins/typing. |
| Accounts + secure cookie snapshots | `AccountStore` (≤5/site), OS secret store | `Account` + credential store | Generic multi-account; 5 is a CFluxDo policy, not protocol. |
| Keyboard shortcut model | `ShortcutAction` + `buildDefaultBindings` | Desktop input layer | Fully generic; CFluxDo’s table is a good spec (`lib/models/shortcut_binding.dart:262-450`). |
| Master-detail / filmstrip / pane projection | `MasterDetailLayout`, `PaneFilmstrip` | `feature-forum` presentation | Generic adaptive layout; CFluxDo’s “stack is truth, width is projection” rule is the key invariant. |
| Theme token layering | `MojianTokens`/`ClaudeTokens`/`VscodeTokens` as `ThemeExtension` | `core-ui` theme | Generic pattern: palette + typography + component recipes, not hard-coded widgets. |
| Cache/reconcile + offline states | bookmarks Hive DAO, draft store, skeleton/error/offline widgets | `core-data` sync | Generic. |

### 8.2 Discourse-specific (belongs in the Discourse connector)

| Behavior | Why connector-specific | CFluxDo evidence |
|---|---|---|
| `_t` / `_forum_session` cookie session + CSRF `/session/csrf` | Discourse’s cookie auth and CSRF contract | `lib/services/network/cookie/csrf_token_service.dart`; `lib/services/network/interceptors/request_header_interceptor.dart` |
| User API Key OAuth (`/user-api-key/new`, `discourse://auth_redirect`, OTP redeem) | DiscourseHub-style auth, RSA payload | `lib/services/user_api_key_service.dart:21-645` |
| Cloudflare challenge classification + clearance ledger | linux.do deployment reality; classifier is generic HTTP but thresholds/markers are CF | `lib/services/network/cf/cf_challenge_classifier.dart`; `lib/services/cf_clearance_authority.dart` |
| Local DoH/ECH gateway + winner pinning | CFluxDo’s network product, not forum protocol | `core/doh_proxy`; `lib/services/network/doh/network_settings_service.dart` |
| `/site.json` category/tag/permission model | Discourse site metadata | `lib/services/discourse/_categories.dart` |
| `/t/{id}.json` + `/t/{id}/posts.json` stream windows | Discourse post stream semantics | `lib/services/discourse/_topics.dart` |
| `/n/topic/*` nested reply extension | Discourse nested-replies plugin | `lib/services/discourse/_nested.dart` |
| `discourse-reactions`, `discourse-boosts`, `discourse-solved`, `discourse-post-voting`, `discourse-assign`, `discourse-follow`, `discourse-chat`, `discourse-ai`, `discourse-presence`, `discourse-templates`, `discourse-policy` | Plugin endpoints and payloads | `lib/services/discourse/_posts.dart`, `lib/services/discourse/_voting.dart`, `lib/services/discourse/_chat.dart`, `lib/services/discourse/_presence.dart`, `lib/services/discourse/_policy.dart`, `lib/services/discourse/_assign.dart`, `lib/services/discourse/_templates.dart` |
| linux.do `warden` / `reply-cost` / `character-counts` composer rules | Site plugin `custom_fields` and `reply_cost` | `lib/plugins/*`; `lib/services/composer_min_length_resolver.dart` |
| Markdown-it cook bundle / `[poll]`, `[details]`, `[encrypt]`, `[wrap=voice]`, local dates, TOC div | Discourse markdown extensions | `lib/services/discourse_cook_service.dart`; `lib/widgets/markdown_editor/editor_tools.dart`; `lib/widgets/content/discourse_html_content/builders/poll_builder.dart` |
| `/uploads.json` + `/uploads/lookup-urls` + S3 multipart | Discourse upload contract | `lib/services/discourse/_uploads.dart`; `lib/services/uploads/s3_multipart_upload.dart` |
| Notification type IDs 1–43/800s/900s | Discourse notification enum | `lib/models/notification.dart:21-67` |
| Trust levels, badges, gamification score, invites | Discourse community model | `lib/services/discourse/_users.dart`; `CommunityScoreTile` |

### 8.3 Do **not** absorb as-is

| Item | Reason | Recommendation |
|---|---|---|
| linux.do / idcflare hard-coded hosts and CF verification paths | Deployment-specific | Keep in `SourceDescriptor.baseUrl` + connector options; no host enum in domain |
| Cloudflare node racing constants (32 candidates, 4 s, 8 concurrent, vendor domain list) | CFluxDo network tuning | If Thread needs it, put behind a `NetworkStrategy` interface; do not leak into source contracts |
| `cfhub` reporting + Connect probe token | CFluxDo community service | Optional plugin/extension, consent-gated |
| LD士多 / CDK / LDC OAuth and payment | Third-party linux.do services | Feature module / external capability, not Discourse core |
| 45 notification type labels + Linux.do-specific text | Locale/site-specific | Generic `NoticeKind` + connector mapping |
| `MojianSerif`, exact paper colors, seal brand | Product identity | Keep as a Thread theme option, not default domain |
| Mini-app WebView runtime / `/mini-app-api` | linux.do extension | Optional `MiniAppConnector`; sandbox/permission model needed |
| Deep-link scheme `fluxdo://` | App identity | Thread scheme + generic `discourse://auth_redirect` handling |
| VS Code “Windows” status label / activity bar copy | Platform joke/branding | Re-theme for Thread desktop |

### 8.4 Proposed capability additions to Thread

Existing `SourceCapabilities` already has: search, topic creation, replies, attachments, user content, login, pagination, sub-comments, up/downvote, PO-only, jump page, poll, hot replies, channel sign, forum rules, user follow, profile edit, search suggestions, forum detail, topic hub, report.

Add (connector-optional, default false):

| Flag / connector | Justification from CFluxDo |
|---|---|
| `supportsChat` + `ChatConnector` (channels, DMs, threads, typing, pins) | Full chat surface in CFluxDo (`lib/services/discourse/_chat.dart`; `lib/pages/chat/channel/chat_channel_page.dart`) |
| `supportsBookmarkReminders` / `BookmarkConnector` | Names, reminders, auto-delete, bulk clear (`lib/services/discourse/_posts.dart:200-310`) |
| `supportsReactions` + `ReactionConnector` | Custom reaction palette + users (`discourse-reactions`) |
| `supportsSolution` + `SolutionConnector` | Accept/unaccept/shared issue (`discourse-solved`) |
| `supportsBoosts` + `BoostConnector` | Boost create/list/flag; danmaku (`discourse-boosts`) |
| `supportsNotifications` + `NotificationConnector` | 45 known types (46 incl unknown), mark read/all, realtime channel (`lib/services/discourse/_notifications.dart`) |
| `supportsDrafts` + `DraftConnector` | Local/server draft merge, sequence (`lib/services/discourse/_drafts.dart`) |
| `supportsUploadProgress` / multipart | S3 multipart + retry contract (`lib/services/uploads/s3_multipart_upload.dart`) |
| `supportsTopicToc` | DiscoTOC reading aid (`lib/pages/topic_detail_page/controllers/topic_toc_controller.dart`) |
| `supportsAssign` | Assignment is moderation-adjacent (`lib/services/discourse/_assign.dart`) |
| `supportsNestedReplies` (beyond `hasSubComments`) | Tree pagination/context (`lib/services/discourse/_nested.dart`) |
| `supportsLiveUpdates` | MessageBus topic/reaction/presence channels (`lib/providers/message_bus/topic_channel_provider.dart`) |
| `supportsReadLater` (local, not source) | Reader-level queue, not a source capability |

### 8.5 Concrete absorption order (suggested)

1. **Connector parity for read paths**: category/tag feeds, topic stream windows, nested replies, search tags/users. Reuse CFluxDo’s window semantics rather than full-page fetch.
2. **Composer parity**: multi-attachment + upload progress + drafts + preview. Thread’s `PostingConnector` currently supports one attachment and 20 MB (`core-data/src/commonMain/kotlin/ai/saniou/thread/data/source/discourse/DiscourseCapabilityConnectors.kt:82-120`); CFluxDo has multipart and richer media.
3. **Interaction parity**: bookmark reminders, reactions, polls, solution, topic voting. Add capability flags so UI degrades cleanly.
4. **Chat as an optional surface**: `ChatConnector` + `SocialConnector` alignment; keep MessageBus transport behind the connector.
5. **Desktop/reading layer**: master-detail + filmstrip + shortcut table + Mojian/Claude/VS Code theme tokens. These are presentation, not protocol.
6. **Network strategy**: do **not** port CFluxDo’s CF/DoH stack into `core-network` blindly. Thread already has `CloudflareProtectionPlugin`; if local gateway is desired, define a `NetworkStrategy` boundary and keep it opt-in.
7. **Site plugins**: warden/reply-cost/character-counts should be connector options or a small rule engine, not domain code.

---

## Appendix A. Coverage notes

- Every page file under `lib/pages/` was enumerated; all 178 unique page/sheet/dialog/view class names were scanned. Screens with only trivial wrappers are grouped in §3.6/§3.7.
- Endpoint inventory covers all 200 `'/'` literals (164 unique) in `lib/services/discourse/_*.dart`. Non-Discourse endpoints were collected from service constants and `https://` literals.
- Gesture inventory is based on actual `GestureDetector`/`RawGestureDetector`/`Listener`/`Dismissible`/`Reorderable*` registrations, not on documentation claims. Some internal private widgets share behavior with a listed public component; those are noted by feature rather than duplicated.
- Theme values are the literals in the theme files, not screenshots. `classic` is seed-derived, so only its structural rules are listed.
- The Rust selector constants and CF CIDRs are the checked-out values; changing upstream `core/doh_proxy` will change §2.5.

## Appendix B. Known gaps / risks found while reading

1. **Desktop media is degraded by design**: `lib/services/media_compat_service.dart:69-70` explicitly says Windows/Linux have no `video_player` backend; the design doc’s media_kit plan is not implemented in `pubspec.yaml`. Do not claim desktop video parity.
2. **Moderation is not a full queue**: only “my pending posts” and flagging are native; no staff review dashboard. The UI hides staff-only actions but does not implement a reviewables queue.
3. **Two sites, one engine**: `DiscourseDio` rejects requests to the other site (`lib/services/network/discourse_dio.dart:160-180`); switching sites restarts the engine (`SiteRestartActivity`). Multi-source Thread must not assume the same singleton-per-app model.
4. **CF verification and cookie sync are tightly coupled**: `_t` authority, WebView priming, clearance ledger, and the local gateway share state. Extracting only the UI without the cookie/session layer will produce “random logout” behavior.
5. **Line numbers are revision-bound**: the repo is a moving target; use the cited paths plus symbol names when rebasing.
