# Thread 2.0 absorption status

This file is the working ledger for absorbing TiebaLite, lightdao and CFluxDo.
Inventory lives in `tiebalite-inventory.md`, `lightdao-inventory.md`,
`cfluxdo-inventory.md`, `feature-matrix.md` and `thread-ui-audit.md`.
It is intentionally blunt: a row is only "done" when the real connector,
repository or platform API is wired, not when a preview exists.

Last verified: 2026-12-04, full JVM suite 2705 tests green. Thread 2.0 is the default desktop UI; `--legacy-ui` runs the old shell.

## Done (real data or real platform capability)

| Area | State |
|---|---|
| Design system | `core-ui/v2`: tokens, primitives, patterns, Paper/Graphite/AMOLED, density, motion, window geometry |
| Shell | five destinations, rail / bottom bar, three-pane split, source switcher, command palette, search overlay, shortcuts |
| Desktop window | the real v2 window restores size, position and maximized state from `~/.thread/desktop-window-v2.json` (versioned dp document, next to the database). The restored placement is clamped against the monitors AWT reports at launch (`GraphicsEnvironment`, never a hardcoded display size): a disconnected monitor re-centers the window on the nearest visible screen, an oversized window is fitted to the target panel, and a missing/corrupt/unknown-version file keeps the 1280x820 centered default. Saved on close and debounced (400 ms) on resize/move — not per frame. Verified on a live launch: the restored bounds are what AWT reports back, and a maximized placement sets `_NET_WM_STATE_MAXIMIZED_VERT/HORZ` on the window |
| Navigation persistence | real per-destination nav persistence in `~/.thread/desktop-nav-v2.json`: selected destination, every destination's route stack, selected source, and the per-width-class splitter width (the drag and double-click reset now survive a restart), plus rail/source-column visibility. Versioned narrow codec; decoding is total — corrupt or unknown-version state falls back to Home with default stacks, a route with a missing required argument or an unknown name ends the restorable prefix, a stack that does not begin at its destination root is replaced by that root, and the nested stack depth is capped. Search/palette overlays and queries, the composer route, forward stacks, list selection and scroll anchors are never restored. A restored source id that is no longer in the catalog is re-pointed at a real source instead of rendering a page for an unknown one |
| Home | real history continuation, unread per source, activity, discoveries |
| Channels | real channel tree, source scope, cursor-paged topics, open thread |
| Channel detail | real forum profile sheet, Tieba forum follow/unfollow with unfollow confirm, topic-hub entry from the channel page |
| Topic hub | real `TopicHubConnector` page: header, related forums, aggregated threads, loading/error/empty/unsupported, open thread/forum |
| Feed | real aggregate feed; source scope; filters/sorts derived from each source's declared `FeedCapabilities` (aggregate scope uses the intersection and labels restricted chips); partial-source failures kept as a compact banner with per-source names, details and retry-only-failed; all-failed keeps the error pane |
| Thread | real topic read, posts, nested replies, composer dock, floor rail, report picker; body text rendered by the shared `BodyMarkupV2` parser (cooked HTML + Markdown), not raw tags |
| Post actions | like/unlike, bookmark, delete, report through connectors |
| Library | real bookmarks, type filters, remove |
| Inbox | real bounded inbox, filters, read/all-read, delete/undo |
| Settings | real appearance preferences, AMOLED persistence, live font scale, reader width/line-height, DoH diagnostics against the selected provider, image CDN and HTTP/SOCKS5 proxy configuration, engine resolution diagnostics (real last provider + latency) |
| Compose | real channels, title/body validation, `createThread`, success navigation; rendered preview (same `BodyMarkupV2`/`ThreadRichBodyV2` as reading, no submit), capability-gated poll builder serialized as Discourse `[poll]` raw, real attachment upload progress (Discourse Ktor `onUpload` bytes, Tieba chunk bytes) with honest indeterminate fallback and submit disabled while uploading |
| Article | real reader article, read/bookmark, related, parsed body, hero image |
| Search | grouped search through connectors, source scope, tabs, recents, suggestions |
| Account | real account list, switch, sign out, Manual/API/WebView login host |
| Profile | real profile, stats, topics/activity tabs, follow/unfollow, local block, copy id, self edit/avatar upload, badges + site badge catalog, follower/following lists, invite links |
| Media | reusable v2 full-screen viewer with a **viewer-wide original/thumbnail mode** (starts on the original; a page whose item has no thumbnail keeps its original), plus real save / copy-image / open-original actions. Save fetches the **original** URL (never the thumbnail) with the app's Ktor client — so the selected DoH chain and HTTP/SOCKS5 proxy apply — and writes it through the desktop `FileDialog` save path (`UserDataFileService.exportBytes`); copy decodes the image and puts the bitmap on the JVM clipboard; every attempt ends in a visible `已保存到 …` / `保存失败：…` pill, and a host without a save path hides the action instead of no-oping. Viewer page, fidelity and save status live in `MediaViewerReducerV2` (pure, tested). Media in post/article bodies and connector attachments is classified by MIME/extension (`MediaTypeDetectorV2`) and extracted from cooked HTML/Markdown (`MediaUrlExtractorV2`): images stay in the grid, video renders a `<video controls>` element inside the existing JCEF web view **only after the reader presses play**, voice/audio renders an `<audio controls>` row. HLS/DASH manifests, a target with no wired player, and every element `error` (URL or codec) swap the player for an explicit `在浏览器中打开` action — no fake player, no autoplay with sound |
| Reader | real subscriptions; database-filtered article paging (source / All-Unread-Bookmarked / title-content search, repository totals and per-source counts, stable offsets, retry); refresh scheduler wired at the v2 app root with real running/due/refreshing/last-run/failure state, manual due refresh, and per-source auto-refresh toggle + interval persisted through `FeedSource`; OPML/JSON transfer; article open; JSON/HTML selector editor. Article paging is filtered against the local article cache — feeds are fetched by refresh jobs, so there is no per-request server-side article query |
| Chat / PM | real channel list, message window, send/edit/delete/react, threads/pins/members/search, PM folders/compose. Chat attachments are a real connector capability: `ChatConnector.uploadAttachment` posts `POST uploads.json` with `upload_type=chat` (Ktor `onUpload` bytes through `DiscourseStreamingUploader`; the Ktorfit fallback reports no bytes and the chip stays indeterminate), the composer picks → uploads → shows the chip → sends the server `upload_ids`, editing keeps a message's existing uploads, and a failed upload keeps the chip with the send disabled. Typing/presence uses the core presence plugin (`POST /presence/update` present/leave, `GET /presence/get`) on `/chat-reply/{channelId}[/thread/{threadId}]`: a 5 s poll while the page is open and real usernames only, no animation; both controls are hidden for sources that do not advertise the capability. PM participants are read from `details.allowed_users` and changed with `POST /t/{id}/invite.json` (`user`) and `PUT /t/{id}/remove-allowed-user.json` (`username`) from the reader header sheet with a confirmation step; the action is hidden for sources without participant management |
| Network | `SettingsNetworkPolicyStore` (`core-data`) mirrors the persisted keys into the `NetworkPolicyProvider` the clients read per request: OkHttp `Dns` resolves through the selected DoH chain (`JsonDohResolver` TTL cache, provider-order failover, platform-resolver fallback, 5 s cap), and `ProxySelector` applies the HTTP/SOCKS5 proxy — both live without an app restart and off by default. Settings shows the resolver's real last provider/latency; the diagnostic still queries the provider directly. Image CDN rewrites every absolute http(s) v2 image through the selected base (`/cdn-cgi/image/format=auto/...`), off leaves URLs untouched. JVM/Android only in practice: Darwin (NSURLSession) and the browser engine own DNS/proxy, stated in the UI. ECH is not configurable with the current Ktor 3.6.2 / OkHttp 4.12.0 — verified (no ECH API in either); the page says so and exposes no switch |

## In progress / not yet wired

| Area | Gap |
|---|---|
| Thread | server post windows, poll voting, reaction palette, boost/solution/vote plugins |
| Library | article bookmark sync with Reader state, note/link detail, undo remove |
| Inbox | paging beyond bounded 50, notification detail, per-source mute UI |
| Profile | secondary activity tabs, trust-level requirements |
| Profile extras | trust-level promotion requirements (Discourse public API does not expose them; only the current level is shown), secondary activity tabs |
| Channel follow | Tieba like/unlike is wired; Discourse category/tag "follow" is a notification level (`POST /category/{id}/notifications`), not a follow graph, so it is tracked as `forum.notifyLevel` (P2) and not advertised as forum follow |
| Chat / PM | AI summaries: the Discourse AI plugin route (`/discourse-ai/summarization/channels/{id}`) is not gated by any site capability flag, so the reader shows no summary action rather than a button that may 404 |
| Desktop | source column is still a fixed 260dp (spec §3.2 calls it resizable 220–300): it has no drag handle and no persisted width. Only the list/reading splitter is resizable and persisted |
| Platform | Android/iOS UI verification, screenshot/golden gates |
| Media (mobile) | Inline video/audio and save/copy are desktop-only: `rememberPlatformMediaPlaybackV2` / `rememberPlatformMediaFileServiceV2` return null on Android and iOS by design, so those targets show the external-open action and hide save/copy. An Android WebView player and a MediaStore/photo-library save are not built or verified. Desktop playback codecs are unverified in this environment: the CEF runtime is not downloaded here, so the element path is exercised only through its HTML contract and the fake-port tests — if Chromium lacks H.264/AAC the element reports it and the slot falls back to external open. `mkv`/`avi`/`flv` are classified as video but no Chromium build plays them in-page |

## Priority order for the next slices

1. Chat AI summaries (plugin-gated); Android/iOS inline player + save path.
2. Android/iOS verification, screenshot gates, studio source column resize.
3. Composer follow-ups: connectors without measurable upload bytes (NMB), multi-attachment, drafts conflict UX.
4. Reader follow-ups: the legacy shell's background-refresh bridge / inbox notification bootstrap is not started by the v2 entry point yet (the reader scheduler itself is).

### Composer follow-ups (honest gaps)

- Upload progress is real only where the transport measures bytes: Discourse streams `uploads.json` through Ktor `onUpload`; Tieba reports cumulative chunk bytes. NMB and any connector without `ProgressAwarePostingConnector` stay on the indeterminate "上传中" state by design.
- Poll creation is Discourse-only (`supportsPollCreation`); Tieba/NMB must not show the builder. Discourse poll voting/reading remains a separate gap (see the Thread row).
- Preview covers title, markup body, attachment and poll. Inline images typed into Markdown are owned by the media slot and are not rendered inside the text body (same rule as the reading surface).
