# Thread 2.0 absorption status

This file is the working ledger for absorbing TiebaLite, lightdao and CFluxDo.
Inventory lives in `tiebalite-inventory.md`, `lightdao-inventory.md`,
`cfluxdo-inventory.md`, `feature-matrix.md` and `thread-ui-audit.md`.
It is intentionally blunt: a row is only "done" when the real connector,
repository or platform API is wired, not when a preview exists.

Last verified: 2026-12-03, full JVM suite 1942 tests green.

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
| Media | reusable v2 full-screen viewer with pager, zoom, drag dismiss, keyboard |

## In progress / not yet wired

| Area | Gap |
|---|---|
| Media viewer | component exists; Thread media cells and Article hero still need tap wiring |
| Feed | keyword search mode, source-specific filter gating beyond capabilities |
| Thread | server post windows, poll voting, reaction palette, boost/solution/vote plugins |
| Composer | attachments, draft persistence, preview, upload progress, poll builder |
| Library | article bookmark sync with Reader state, note/link detail, undo remove |
| Inbox | paging beyond bounded 50, notification detail, per-source mute UI |
| Profile | user page, follow/unfollow, block, badges/trust/invites, activity tabs |
| Channel detail | forum rules/notices, forum detail actions, topic hub page |
| Reader | feed-source management, article list, refresh scheduling UI, OPML import/export |
| Chat / PM | all CFluxDo chat/PM surfaces |
| Network | DoH resolver, CDN image variants, proxy/failover, connectivity diagnostics |
| Desktop | splitter persistence, studio source-column resize, window state persistence |
| Platform | Android/iOS UI verification, screenshot/golden gates |

## Priority order for the next slices

1. Wire media viewer into Thread and Article.
2. User profile page (real `UserProfileConnector` / `UserRelationConnector`).
3. Reader feed-source management + article list.
4. Channel detail + topic hub.
5. Chat/PM transport and surfaces.
6. Network (DoH/CDN) and remaining composer/media capabilities.
