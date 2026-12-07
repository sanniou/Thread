# Matrix audit summary — HEAD `724d7c23` (2026-12-07)

Row-level re-verification of `feature-matrix.md` (written at `a6a787ca`). Three
independent read-only audits, one per family range, each citing current `path:line`
evidence. Reports: `matrix-audit-a.md` (1.1–1.7), `matrix-audit-b.md` (1.8–1.13),
`matrix-audit-c.md` (1.14–1.19 + all gestures).

Verdict rule: **done** = connector → repository → writing adapter → v2 affordance →
real effect; **partial** = real core path but no/narrower v2 affordance, or legacy-only;
**missing** = no production implementation. Test fakes, previews and default
`Result.success(Unit)` lambdas do not count.

## What `done` means here (and what it does not)

`done` is a **wiring** verdict: the connector exists, the repository path exists, the v2
affordance is rendered and its handler reaches that production path. It is **not** a
correctness verdict: the audit did not replay real server payloads through the mappers, so a
`done` row can still render wrong data.

That is not hypothetical. NMB `thread` was `done` while a mapper sentinel (`floor = 1` on every
reply) made the reader filter every reply out as "the OP": a 990-reply topic rendered zero
replies and paged forever (fixed in `3ed62ca3`). The API audit below compared **request
shapes**, not response-field semantics, so it missed the same value.

Read the totals as **"wired %"**, not "works %". A separate correctness pass — replaying a real
payload per source through the mappers and diffing the rendered fields — is the missing
dimension; until it runs, every `done` row that depends on a mapper is `wired, unverified`.

## Capability rows (304)

| Range | Rows | done | partial | missing | non-goal | unverified |
|---|---|---|---|---|---|---|
| 1.1–1.7 | 135 | 127 | 0 | 0 | 8 | 0 |
| 1.8–1.13 | 85 | 81 | 0 | 0 | 4 | 0 |
| 1.14–1.19 | 84 | 67 | 0 | 0 | 17 | 0 |
| **Total** | **304** | **275 (90.5 %)** | **0 (0 %)** | **0 (0 %)** | **29** | **0** |

The 1.8–1.13 row is **post module-completion**; inside 1.14–1.19, six families are
post-completion: 1.14 5/8/12 → **22 done / 0 partial / 0 missing / 3 non-goal** (`matrix-audit-b-settings.md`), 1.15 2/6/9 → 14/0/0 +3
non-goal (`matrix-audit-b-network.md`: measured edge ordering + VPN guard built, gateway a cited non-goal), 1.16 0/0/6 → **6/0/0** (`matrix-audit-c-consent.md`) and
1.18 4/5/3 → **12/0/0** (`matrix-audit-c-desktop.md`) and 1.17 0/0/8 → **3/0/0 + 5 non-goal**
(`matrix-audit-c-commerce.md`: both mini-app rows real, and `commerce.store` now has its v2
surface — directory + detail over the token-paged connector, an entry gated on capability +
connector + a live `probe()`, restorable `store`/`store-product` routes, and a payment action
that validates `credit.linux.do` at open time and says why when it refuses; the five
account-bound commerce rows stay non-goals because each needs a third-party OAuth handoff), and 1.19 0/6/10 → **10 done / 0 partial / 0 missing / 6 non-goal**
(`matrix-audit-c-applevel.md`: deep links, session-gated pending links, clipboard intake, link
policy + risk confirm, in-app browser, notification categories, persisted refresh gate,
resize-stable multi-window state, render-error boundary, frame-time overlay; the six non-goals are
Android launcher/QS/widget/back/edge-to-edge/share-target plumbing). Deltas: 1.8 search 2/7/7 → 16 done, 1.9 library 2/4/6 → 12 done,
1.10 inbox 11/0/0 (+1 non-goal), 1.11 PM/chat 19 done, 1.12 profile 9/2/4 → 13 done
(+2 non-goal), 1.13 safety 2/1/8 → 10 done (+1 non-goal). Evidence per family in
`matrix-audit-b-search.md`, `matrix-audit-b-library.md`, `matrix-audit-b-inbox.md`,
`matrix-audit-b-chat.md`, `matrix-audit-b-profile.md`, `matrix-audit-b-safety.md`;
`matrix-audit-b.md` folds them into its rollup.

Six families are **complete**: **1.8 Search 16/16**, **1.9 Library 12/12**,
**1.10 Notifications/inbox 11/12 done + 1 non-goal**, **1.11 PM/chat 19/19**,
**1.12 Profile 13/15 done + 2 non-goal**, **1.13 Safety 10/11 done + 1 non-goal**.
Six more are **closed out** — every row decided, none ambiguous: **1.14 Settings** 22 done /
3 non-goal (icon / language / bottomBar, each with a product or platform citation), **1.15 Network** 14 done / 0 missing / 3
non-goal, **1.16 Consent/update 6/6**, **1.18 Desktop 12/12**, **1.17 Commerce/mini-apps 3 done /
0 partial / 5 non-goal**, **1.19 App-level 10 done / 6 non-goal**.
**1.1 Identity/session 11/11**, **1.2 Feed 20/20**, **1.4 Thread 30/30**, **1.6 Media 15/15**, **1.7 Reactions/votes/polls 10/10** are complete families (credential re-check, expiry strip, QR payload, onboarding; downvote, who-reacted, compact counts, topic vote, Q&A voters/comments). **1.3 Forum 12/14 done + 2 non-goal** is closed out. **1.5 Composer 29/35 done + 6 non-goal** is closed. The only rows left are the cited settings non-goals (launcher icon, full locale catalog, mobile scroll-hide bar). **1.15 Network is now fully decided**: 14 done + 3 non-goal — measured edge ordering (`MeasuredEdgeSelector`, TTL/policy/address-keyed cache, off by default) and the VPN tunnel guard (`VpnTunnelClassifier` + `VpnGuard`) are real, and the bundled Rust MITM gateway is a non-goal with per-capability citations (DoH, edge race, VPN pause, upstream proxy all exist natively; the desktop `compose-webview` 2.0.3 `WebSettings` has no proxy hook, so a gateway could not intercept the in-app browser either). No row is `missing` anymore.

## Buttons (160)

`docs/reference/matrix-audit-buttons.md` is the authoritative ledger: every row re-verified
against code, each with a `was:` note where the verdict moved. Row counts below are recounted
from the rows, not from the earlier per-report estimates.

| Verdict | Rows | Share |
|---|---|---|
| done | 123 | 77% |
| partial | 19 | 12% |
| missing | 14 | 9% |
| non-goal | 4 | 2% |
| **total** | **160** | |

The remaining 14 `missing` rows are concentrated in composer aids (undo/redo/cut/copy/paste,
cursor pad, 原图 checkbox, grid block), the settings tail (自定义节点 list, 重置自带表情,
刷新时间线和板块缓存, 复制下载链接, `Ctrl/Cmd+Shift+N`) and shell notification affordances.

## Gestures and shortcuts (179)

`docs/reference/matrix-audit-gestures.md` is the authoritative ledger (a/b/c rows merged and
de-duplicated; the old 83 counted only family c).

| Group | Rows | done | partial | missing | non-goal |
|---|---|---|---|---|---|
| §4.1 touch / pointer | 98 | 57 | 17 | 22 | 2 |
| §4.2 keyboard | 63 | 34 | 13 | 12 | 4 |
| §4.3 focus / hover / selection | 18 | 9 | 5 | 4 | 0 |
| **total** | **179** | **100 (56 %)** | **35 (20 %)** | **38 (21 %)** | **6 (3 %)** |

Keyboard is the weakest group. The `missing` rows that are actionable on desktop are
`Ctrl/Cmd+N`, `Ctrl/Cmd+Shift+N`, `` ` `` pane focus, `Ctrl/Cmd+Shift+7/8/9`,
`Ctrl/Cmd+Alt+1..4` and the `Shift+3` alias; the rest are touch-only gestures (edge swipes,
row swipes, video gestures) that the desktop shell has no surface for.

## Silent-failure defects (verified, not in the old matrix)

1. ~~**Login accepts an unverified credential.**~~ — fixed: `NmbLoginConnector` now asks the
   member centre (`GET https://www.nmbxd1.com/Member/User/Cookie/index.html`, XHR header)
   whether the candidate cookie is recognised and takes the server's `user_hash`/name;
   `DiscourseLoginConnector` installs the key, probes `GET session/current.json`, requires a
   non-null `current_user.username`, and restores the previous key on refusal. Both throw the
   server's own reason instead of reporting 登录成功. Pinned by
   `core-data/src/jvmTest/kotlin/ai/saniou/thread/data/contract/LoginVerificationContractTest.kt`.
   Tieba already verified (`TiebaLoginConnector` calls `myInfo`).
2. ~~**Block author ignores its Result.**~~ — fixed: `ThreadStoreV2` folds the result into
   `BlockAuthorSucceeded`/`BlockAuthorFailed` and the reducer toasts the outcome. While
   fixing it: block rules only matched authors, never keywords, and hidden replies left an
   unexplained floor gap. `DomainThreadDependenciesV2.blockedComments` now applies
   `ContentBlockMatcher.shouldBlockContent` (keyword + user), and `ThreadStateV2.blockedCount`
   renders 已按你的屏蔽规则隐藏 N 条回复 with a 重新加载 action.
3. ~~**`/` steals text input.**~~ — fixed: `WorkbenchShell` dispatches on the bubbling
   `onKeyEvent` and stands down for unmodified keys while
   `ThreadTextInputFocusTrackerV2` reports a focused field, so `/` and `?` are typed and
   ⌘K/⌘1/Esc still reach the shell.
4. **`F5`/`Ctrl+R` always refreshes Home** (`WorkbenchShell.kt:1010-1026,1581-1585`),
   while the help says 刷新当前界面; Inbox/Channels/Thread do not refresh.
5. ~~**Esc is consumed by the shell**~~ — fixed by the same switch to bubbling key
   dispatch: a focused descendant claims Esc first, and the shell's Back handler runs only
   when nothing below took it.
6. **Menus advertise unbound chords**: `Shift+L`, `G` on the thread menu
   (`ThreadPageHeaderV2.kt:158,167`), `S`/`M`/`Shift+S` on feed rows
   (`FeedRowV2.kt:185,192,221`) are not in `WorkbenchShortcutsV2`.
7. ~~**Cloudflare challenge can suspend forever**~~ — fixed: `ThreadV2App` now owns a
   `ChallengeStateHolder` and renders `ThreadChallengeOverlayV2` above the shell. The network
   plugin blocks the request on `handleChallenge`'s `await()`, so with no collector a 403
   froze every later read on that source; the overlay names the source, shows the real
   verification page and answers dismiss/complete.
8. ~~**v2 search returns zero rows for Tieba and NMB**~~ — fixed in 1.8: both sources now
   implement `Source.getSearchPage` (Tieba `mo/q/search/thread` with `pn`/`st`/`tt`; NMB
   local-cache `LIKE` with real totals, badged 本地缓存 because no NMB search API exists).
9. ~~**Inbox mark-read never reaches the server**~~ — fixed in 1.10: per-source
   `NotificationConnector.markRead` after the local write, with a retryable banner when only
   the server half fails.
10. ~~**Floor bookmarks are unreachable**~~ — fixed in 1.9: `.Comment` bookmarks now persist
    `topicId`/`postId`/`floor` (migration `9.sqm`), legacy rows resolve their parent through
    `Comment.sq getCommentById`, and the Library row opens the real floor.

## Boundaries of this audit

- Android/iOS still ship the legacy `App()` (`MainActivity.kt:10`,
  `MainViewController.kt:5`); every `done` is a **desktop-v2** claim.
- No live server was contacted. "done" means the production code path exists and is
  reachable, not that a specific site returned the expected payload.
- Button coverage is 160/182; the 22 unreached rows are listed as unverified, not counted
  as missing.
