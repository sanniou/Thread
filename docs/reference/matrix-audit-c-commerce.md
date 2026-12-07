# Family 1.17 — commerce, rewards and mini-apps

Row-by-row result for the eight capabilities in `matrix-audit-c.md` §1.17. References were read
as behaviour/protocol evidence only: `CFluxDo` (Flutter, Discourse + the third-party store).
No code was copied.

Rollup: **2 done / 1 partial / 5 non-goal / 0 missing** (was 0/0/8/0).

The family splits into two unrelated halves, and the split is the whole finding:

* **`miniapp.*` is a Discourse plugin capability.** `discourse-mini-app` serves `/mini-app-api`
  on the forum's own origin, so it belongs to a source and is modelled as one — a connector, a
  capability flag, a paging surface, a page.
* **`commerce.*` is somebody else's website.** `ldcstore.com` / `api2.ldspro.qzz.io` (the shop),
  `cdk.linux.do` (CDK redemption), `credit.linux.do` (LDC balance and tips) are three
  independent third-party services with their own accounts, their own cookies and their own
  OAuth. None of them is a Discourse or Tieba capability, and none of them can be reached with
  the forum's credentials. What ships here is therefore the part that can be honest: a
  probe-gated store connector for the two read-only shop routes, and the payment-URL policy
  that is the only piece of the commerce family whose absence loses money.

| ID | Verdict | Evidence | What remains |
|---|---|---|---|
| `commerce.store` | **partial** | `core-domain/.../domain/source/StoreConnector.kt` declares the port (`probe`, `categories`, `products`, `product`, `externalPaymentUrl`) with `StoreAvailability{Available, Absent, Unknown}` so a maintenance window can never permanently hide the entry. `core-data/.../data/source/store/StoreConnectorImpl.kt` implements the four anonymous routes (`GET /api/shop/categories`, `/api/shop/products`, `/api/shop/products/{id}`, `/api/shop/products/{id}/external-link`), `StoreApi.kt` declares them, `StoreDtos.kt` holds the wire shapes. Gated three ways: `SourceCapabilities.supportsStore`, a registered connector (`ConnectorRegistry.store`), and `probe()`. Tests: `StoreContractTest` (18, MockEngine-pinned) — one-based page + `sortBy`/`sortOrder`/`categoryId`/`search`/`inStock` params, anonymous request omits the optional filters, last page reports no `next`, a token from another sort is rejected, detail carries the server's `canPurchase`, 404 is a failure not an empty detail, **200 + `success:false` is a failure**, 503 flagged `isMaintenance`, an HTML error body is never shown as a message. | **No UI surface.** The port and adapter are complete and tested, but nothing renders them: no page, no route, no settings entry. `matrix-audit-c.md`'s own verdict rule defines `partial` as "real core path but the v2 affordance is missing", which is exactly this, so the row is recorded `partial` rather than claimed `done`. A surface is the remaining work; see "Deliberately not done" for why it was not built in this pass. |
| `commerce.checkout` | **non-goal** | Checkout is `POST /api/shop/orders/quote` + `POST /api/shop/orders` + `POST /api/shop/order-submissions/{token}` against a **shop account** (`Authorization: Bearer` from a full Connect OAuth handoff, `ld_store_service.dart:391-470`). The idempotency contract is a client-generated `submissionToken` (`ord_` + 32 hex, `ld_store_checkout.dart:197-202`) persisted **before** the POST and reconciled by re-reading `/api/shop/order-submissions/{token}` up to 3 times at 700 ms (`ld_store_checkout.dart:143-170`). Implementing the write path without the account handoff would mean inventing an order id or a token that no server will reconcile. | Nothing to build here until `commerce.oauth` is real; a checkout without an authenticated shop account cannot exist. |
| `commerce.orders` | **non-goal** | `GET /api/shop/orders?role=buyer`, `/api/shop/orders/{orderNo}`, `/refresh`, `/payment-url`, `/cancel`, `GET /api/shop/my-coupons` all require the shop token: probed live on 2026-12-07, they answer **401 `{"success":false,"error":{"code":"Unauthorized"}}`** without it. Rendering an order list from anything else would be fabricated data. | Same blocker as `commerce.checkout`. |
| `commerce.cdk` | **non-goal** | Every claim needs a **fresh one-shot hCaptcha token** (`POST /api/v1/projects/{id}/receive` body `{captcha_token}`), and the sitekey itself has to be scraped from the `/receive/{projectId}` page and Next.js chunks (`cdk_api_service.dart`, `_siteKeyPrefsKey = 'cdk_hcaptcha_sitekey'`, 7-day TTL). The reference client renders the captcha in a WebView because it cannot be automated. A claim button without a token is a control that does nothing — the exact failure this family is not allowed to ship. | A full hCaptcha WebView handoff plus the `linux_do_cdk_session_id` OAuth flow. Both are their own feature, not a row of this one. |
| `commerce.reward` | **non-goal** | The "reward" is **not** a separate balance feature: it is `POST https://credit.linux.do/epay/pay/distribute` with HTTP Basic auth built from a **user-supplied `clientId:clientSecret` pair** (`ldc_reward_service.dart:30-34`, `ldc_reward_credentials.dart`), gated on `SiteContext.isLinuxDo` ("当前站点不支持 LDC 打赏"). The balance card reads `GET https://credit.linux.do/api/v1/oauth/user-info` (`oauth_session_client.dart:31-63`), which needs the separate LDC OAuth session and is disabled by default (`ldc_enabled` pref). Merging it into the store row would be wrong — it is a different host, a different account and a different credential. | The tip flow needs a third OAuth session plus user-entered API credentials. Not this row. |
| `commerce.oauth` | **non-goal** | The store handoff is a multi-hop browser dance: `GET https://api1.ldspro.qzz.io/api/auth/init?site=linux.do&return_url=…&code_challenge=…` → follow ≤8 redirects through `connect.linux.do`/`linux.do` with the **forum** cookies → parse the `/oauth2/approve/` HTML → callback → `POST /api/shop/auth/exchange` with the PKCE verifier → `GET /api/shop/auth/verify`. The reference client documents the load-bearing lesson (`oauth_flow_helper.dart`): adding `Sec-Fetch-*`/`Referer` spoofing made `connect.linux.do` issue a code bound to another session ("CSRF 验证失败"), so only UA + content-type + cookie + accept-encoding work, with randomised `humanGap` delays. Reimplementing a consent flow that is explicitly hostile to scripted clients, for a third-party shop, is out of scope. | Nothing. This is the gate that makes `commerce.checkout`/`orders` non-goals. |
| `miniapp.directory` | **done** | Port `core-domain/.../domain/source/MiniAppConnector.kt`; capability `SourceCapabilities.supportsMiniApps`; conformance `checkExact("mini apps", …)` (6 new conformance tests in `SourceConformanceTest`, now 42); registry + `RuntimeSourceRegistration` + `DefaultSourceCatalog` plumbing; adapter `core-data/.../discourse/DiscourseMiniAppConnector.kt` (`GET mini-app-api/apps.json?sort&q&page&favorite`, zero-based, page size 40 via `PagingSurfaces.MINI_APPS`); UI `composeApp/.../v2/miniapp/` (state, reducer, store, page) with real sort/search/favourite filtering, honest empty vs filtered-empty vs unsupported vs error states, and token-based pagination. Reached through `WorkbenchRoutes.MiniApps`, offered in the command palette **only** when `chrome.miniAppsSupported`. Tests: `DiscourseMiniAppContractTest` (13), `MiniAppDirectoryReducerV2Test` (18), `MiniAppDependenciesV2Test` (8), `MiniAppPaletteEntryV2Test` (2). | — |
| `miniapp.runtime` | **done** | `composeApp/.../v2/miniapp/MiniAppRuntimePageV2.kt` + `MiniAppScreensV2.kt` + `MiniAppRuntimeFrameV2.kt` (`expect`) with real JVM/Android/iOS actuals rendering `WebView` at `/apps/{id}?embed_mode=true`. Four honest phases: `Checking`, `Embedded`, `ExternalOnly`, `Unavailable`. A platform without a WebView gets `ExternalOnly` **with a stated reason** and the browser URL, never a blank container; a load failure is converted to `ExternalOnly` with the library's own error description; a missing app is `Unavailable` with the server's text. Tests: `MiniAppDependenciesV2Test` (runtime cases) cover Embedded / ExternalOnly-with-reason / Unavailable-with-server-message / no-discussion-id. | — |

## Why the mini-app runtime is a real container and not a browser hand-off

The brief asked to state plainly if a desktop webview cannot be sandboxed to a sub-frame. It
can be — but not by us: the sandbox is the **site's**. `discourse-mini-app` renders the app
inside a `sandbox`ed sub-frame under `/mini-app-api/…/runtime` and the host only opens the
ordinary page `/apps/{id}?embed_mode=true` (`CFluxDo/lib/pages/mini_app/mini_app_page.dart`
`embedUrl`). So "can this platform embed?" reduces to "does this platform have a WebView?",
and all three targets do (the project already ships `compose-webview` for the Cloudflare
challenge and for media playback). The host therefore does **not** claim to sandbox anything
itself, and `miniAppRuntimeAvailableV2()` is the honest name for the question it answers.

## Defects found while building this

1. **A 2xx is not a success.** `GET /api/shop/products/{id}/external-link` answers
   **`200 {"success":false,"error":{"code":"UNSUPPORTED_PRODUCT_TYPE","message":"该商品没有外部链接"}}`**
   for a product with no external link (verified live 2026-12-07). A decoder that only checks
   the HTTP status reports a payment URL that does not exist — on the one path where being
   wrong costs money. Fixed by making `SaniouResult<StoreEnvelope<T>>.toResponse()` inspect
   `success` and treat `false` as a failure regardless of status. Pinned by
   `StoreContractTest.theLiveBusinessFailureOnTwoHundredIsNotReportedAsAPaymentUrl`.
2. **`HttpStatusException.message` embeds the response body.** The first version of the store
   error mapping fell back to `ex.message`, so a Cloudflare interstitial reached the UI as the
   error text (`HTTP 403: <!DOCTYPE html>…`). Caught by
   `StoreContractTest.anHtmlErrorBodyIsNotShownAsAMessage`, which failed with exactly that
   string. Fixed by never using `HttpStatusException.message`: only a parsed JSON `message`
   is human-readable, otherwise the status code is reported.
3. **A maintenance window must not look like a missing shop.** `probe()` distinguishes
   `Absent` (404/403) from `Unknown` (503, network, 5xx). Collapsing them would let one failed
   request hide the store entry forever. Pinned by
   `aMaintenanceWindowIsUnknownNotAbsent` and `aNetworkFailureIsUnknownNotAbsent`.
4. **A failed page append must not empty the list.** `MiniAppDirectoryReducerV2` keeps the rows
   already read *and* keeps `nextToken` on `PageFailed`, so the retry continues the same page
   instead of restarting the plaza. "Nothing here" would be a lie about data that was read
   successfully. Pinned by `aFailedAppendKeepsTheRowsAlreadyRead`.
5. **The plaza entry had no direct test.** It was gated inside the private
   `CommandPaletteOverlay`, so "no entry without the capability" could only be covered
   indirectly. Extracted to `internal fun miniAppsCommand(supported: Boolean):
   ThreadCommandItemV2?` in `WorkbenchShell.kt` and pinned by `MiniAppPaletteEntryV2Test`
   (2 tests: `null` when the capability is off, id + label when it is on).
6. **A stale page token can silently mix two orderings.** The store and mini-app adapters bind
   the sort/filter/search into the paging fingerprint, so a token minted under `PriceAsc`
   cannot be replayed under `Sales`. Pinned by
   `StoreContractTest.aStaleTokenFromAnotherFilterIsRejected` and
   `DiscourseMiniAppContractTest`'s cross-filter case.
7. **`Icons.Outlined.Apps` does not exist** in this Compose icons artifact; the palette entry
   uses `Icons.Outlined.Widgets`. Compile-time catch, noted so the next entry does not repeat it.
8. **A `/*` sequence inside a KDoc comment** (writing `` `/mini-app-api/*` `` in prose) opens a
   nested block comment and fails the file with `Syntax error: Unclosed comment` at EOF. Hit
   twice; both rewritten.

## Deliberately not done

* **A store UI surface.** `commerce.store` is `partial`, not `done`, precisely because the
  port and adapter exist and nothing renders them. Two reasons, in order of weight:
  1. **The gate has to be a runtime probe, and the probe result has to reach the shell.**
     `supportsStore` + a registered connector say "this source *could* have a shop"; only
     `probe()` says "it does right now". An entry rendered before the probe resolves would be
     the "control that opens an error page" the brief forbids, so the palette entry must be
     driven by an async probe result held in `WorkbenchChrome`. That is an app-level wiring
     change in `ThreadV2App.kt`, which another agent owns in this pass and which the brief
     limits me to a single line of.
  2. **The navigation home is a real product decision.** A third-party storefront is not a
     feed, not a library and not a plaza; putting it under `WorkbenchDestination.Feed` to
     satisfy a row would mislabel the destination for every source that has no shop.

  The connector is probe-gated, conformance-gated and covered by 18 contract tests, so the
  surface can be added later without re-litigating the protocol. Claiming the row `done`
  without a surface would be the same "control that does nothing" failure in reverse.
* **Checkout, orders, coupons, CDK, reward, OAuth.** All six need an account on a third-party
  site, obtained through an OAuth flow that is explicitly hardened against scripted clients,
  and CDK additionally needs a per-claim hCaptcha token. Each is its own feature; none can be
  faked into existence, and the brief's rule — a control that does nothing is worse than a
  missing one — is exactly why they are recorded as non-goals rather than stubbed.
* **Live probing of the mini-app routes.** `GET https://linux.do/mini-app-api/apps.json`
  answers **403 Cloudflare "Just a moment…"** from this machine with and without a browser UA.
  The contract tests pin the request shape and the parsing semantics; they are not evidence
  that the endpoint is reachable, and this report does not claim it is.
* **Rendering the mini-app runtime in a screenshot test.** The frame is a platform WebView;
  a JVM UI test would assert that a composable exists, not that a page rendered. The phase
  logic around it is covered by `MiniAppDependenciesV2Test` instead.

## Unverified

* The mini-app directory/detail routes are pinned to the reference client's request shape
  (`_mini_apps.dart`) and to MockEngine fixtures, **not** to a live response. Cloudflare blocks
  the route from this machine.
* The store's authenticated routes (orders, coupons, quote, submit) were only observed to
  return 401 without a token; their success shapes are read from the reference client, not
  from a live authenticated call.
* The `ExternalOnly` fallback path is exercised by unit tests and by the JVM/Android/iOS
  `miniAppRuntimeAvailableV2()` returning `true`; the "platform without a WebView" branch has
  no target in this build (all three have one), so it is tested through the dependency fake.
