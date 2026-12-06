# Matrix audit summary — HEAD `41799fff` (2026-12-06)

Row-level re-verification of `feature-matrix.md` (written at `a6a787ca`). Three
independent read-only audits, one per family range, each citing current `path:line`
evidence. Reports: `matrix-audit-a.md` (1.1–1.7), `matrix-audit-b.md` (1.8–1.13),
`matrix-audit-c.md` (1.14–1.19 + all gestures).

Verdict rule: **done** = connector → repository → writing adapter → v2 affordance →
real effect; **partial** = real core path but no/narrower v2 affordance, or legacy-only;
**missing** = no production implementation. Test fakes, previews and default
`Result.success(Unit)` lambdas do not count.

## Capability rows (304)

| Range | Rows | done | partial | missing | non-goal | unverified |
|---|---|---|---|---|---|---|
| 1.1–1.7 | 135 | 48 | 48 | 39 | 0 | 0 |
| 1.8–1.13 | 85 | 45 | 14 | 25 | 1 | 0 |
| 1.14–1.19 | 84 | 11 | 25 | 48 | 0 | 0 |
| **Total** | **304** | **104 (34.2 %)** | **87 (28.6 %)** | **112 (36.8 %)** | **1** | **0** |

(1.10 and 1.11 were closed out after this audit — see the note below.)

Two families are now complete: **1.10 Notifications/inbox 11/12 done + 1 non-goal** and
**1.11 PM/chat 19/19 done** (module-completion updates in `matrix-audit-b-inbox.md` and
`matrix-audit-b-chat.md`; rollup and rows in `matrix-audit-b.md` updated to match). Next best:
thread 14/30, profile 9/15. Worst: consent/update 0/6, commerce 0/8, safety 2/11,
search 2/16, network 2/17.

## Buttons (audited 160 of 182 table rows)

| Report | Rows | done | partial | missing |
|---|---|---|---|---|
| A (§3.1 account rows, §3.2–3.4) | 100 | 36 | 23 | 41 |
| B (§3.3 subset, §3.5, §3.6 inbox/library) | 23 | 12 | 6 | 5 |
| C (settings/desktop subset) | 37 | 8 | 7 | 22 |
| **Total** | **160** | **56 (35 %)** | **36 (22.5 %)** | **68 (42.5 %)** |

22 rows were not reached (mostly §3.6 media/settings rows outside C's families); they are
`unverified — not reached`, not "missing".

## Gestures and shortcuts (83)

| Group | Rows | done | partial | missing |
|---|---|---|---|---|
| 4.1 touch | 45 | 12 | 11 | 22 |
| 4.2 pointer/hover/keyboard | 30 | 4 | 12 | 14 |
| 4.3 focus/reorder/selection | 8 | 2 | 3 | 3 |
| **Total** | **83** | **18 (21.7 %)** | **26 (31.3 %)** | **39 (47 %)** |

## Silent-failure defects (verified, not in the old matrix)

1. **Login accepts an unverified credential.** `NmbLoginConnector` stores any non-blank
   cookie (`core-data/.../nmb/NmbCapabilityConnectors.kt:169-186`); Discourse stores any
   API key (`DiscourseCapabilityConnectors.kt:265-286`). Neither performs the one
   authenticated read, so the sheet says 登录成功 and every later action fails far away.
2. **Block author ignores its Result.** `ThreadStoreV2.kt:138-143` launches
   `blockAuthor` and never inspects it — a failed block looks successful, unlike
   delete/edit which surface errors.
3. **`/` steals text input.** `WorkbenchShortcutsV2` shift-agnostic match ignores
   modifiers and the shell opens Search, so typing `/` or `?` in composer/chat/settings
   never reaches the field (`WorkbenchShortcutsV2.kt:170-180`, `WorkbenchShell.kt:1595-1606`).
4. **`F5`/`Ctrl+R` always refreshes Home** (`WorkbenchShell.kt:1010-1026,1581-1585`),
   while the help says 刷新当前界面; Inbox/Channels/Thread do not refresh.
5. **Esc is consumed by the shell** before page handlers, so feed selection, inbox sheets,
   history confirm and the image viewer's Esc-to-close never run.
6. **Menus advertise unbound chords**: `Shift+L`, `G` on the thread menu
   (`ThreadPageHeaderV2.kt:158,167`), `S`/`M`/`Shift+S` on feed rows
   (`FeedRowV2.kt:185,192,221`) are not in `WorkbenchShortcutsV2`.
7. **Cloudflare challenge can suspend forever** when emitted on a replay-0 flow with no
   v2 collector (`UiChallengeHandler.kt:26-36`; only the legacy `App.kt` collects).
8. **v2 search returns zero rows for Tieba and NMB**: the adapter only calls grouped
   `search(ForumSearchRequest)`, which neither connector implements.
9. ~~**Inbox mark-read never reaches the server**~~ — fixed in 1.10: per-source
   `NotificationConnector.markRead` after the local write, with a retryable banner when only
   the server half fails.
10. **Floor bookmarks are unreachable**: a `.Comment` bookmark maps `topicId = null`, so
    the Library row has no open action.

## Boundaries of this audit

- Android/iOS still ship the legacy `App()` (`MainActivity.kt:10`,
  `MainViewController.kt:5`); every `done` is a **desktop-v2** claim.
- No live server was contacted. "done" means the production code path exists and is
  reachable, not that a specific site returned the expected payload.
- Button coverage is 160/182; the 22 unreached rows are listed as unverified, not counted
  as missing.
