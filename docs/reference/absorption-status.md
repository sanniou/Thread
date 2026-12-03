# Thread 2.0 absorption status

This file is the working ledger for absorbing TiebaLite, lightdao and CFluxDo.
Inventory lives in `tiebalite-inventory.md`, `lightdao-inventory.md`,
`cfluxdo-inventory.md`, `feature-matrix.md` and `thread-ui-audit.md`.
It is intentionally blunt: a row is only "done" when the real connector,
repository or platform API is wired, not when a preview exists.

Last verified: 2026-12-03, full JVM suite 2215 tests green. Thread 2.0 is the default desktop UI; `--legacy-ui` runs the old shell.

## Done (real data or real platform capability)

| Area | State |
|---|---|
| Design system | `core-ui/v2`: tokens, primitives, patterns, Paper/Graphite/AMOLED, density, motion, window geometry |
| Shell | five destinations, rail / bottom bar, three-pane split, source switcher, command palette, search overlay, shortcuts |
| Home | real history continuation, unread per source, activity, discoveries |
| Channels | real channel tree, source scope, cursor-paged topics, open thread |
| Feed | real aggregate feed, source scope, filter/sort UI |
| Thread | real topic read, posts, nested replies, composer dock, floor rail, report picker |
| Post actions | like/unlike, bookmark, delete, report through connectors |
| Library | real bookmarks, type filters, remove |
| Inbox | real bounded inbox, filters, read/all-read, delete/undo |
| Settings | real appearance preferences, live theme/density/motion, reader width/line-height persistence |
| Compose | real channels, title/body validation, `createThread`, success navigation |
| Article | real reader article, read/bookmark, related, parsed body, hero image |
| Search | grouped search through connectors, source scope, tabs, recents, suggestions |
| Account | real account list, switch, sign out, Manual/API/WebView login host |
| Profile | real profile, stats, topics/activity tabs, follow/unfollow, local block, copy id |
| Media | reusable v2 full-screen viewer; thread media grid and article cover wired |
| Reader | real subscriptions, bounded article list, refresh, OPML/JSON transfer, article open |
| Chat / PM | real channel list, message window, send/edit/delete/react, threads/pins/members/search, PM folders/compose |

## In progress / not yet wired

| Area | Gap |
|---|---|
| Feed | per-source filter gating beyond capability flags; partial-source failure banner |
| Thread | server post windows, poll voting, reaction palette, boost/solution/vote plugins |
| Composer | preview, upload progress, poll builder |
| Library | article bookmark sync with Reader state, note/link detail, undo remove |
| Inbox | paging beyond bounded 50, notification detail, per-source mute UI |
| Profile | badges/trust/invites, followers/following lists, profile edit/avatar upload, secondary activity tabs |
| Channel detail | forum rules/notices, forum detail actions, topic hub page |
| Reader | JSON/HTML selector editor, filtered server paging, refresh scheduling UI |
| Chat / PM | typing/presence, uploads, AI summaries, PM participant management |
| Network | DoH/CDN foundations exist (`70132223`); app wiring, proxy/failover, ECH, diagnostics still pending |
| Desktop | splitter persistence, studio source-column resize, window state persistence |
| Platform | Android/iOS UI verification, screenshot/golden gates |

## Priority order for the next slices

1. Channel detail + topic hub.
2. Composer attachments, drafts, preview, poll builder.
3. Profile edit/avatar, badges/trust/invites, follow lists.
4. Reader selector editor + filtered paging; refresh scheduling.
5. Network (DoH/CDN), remaining media (video/voice/original mode).
6. Shell persistence, Android/iOS verification, screenshot gates.
