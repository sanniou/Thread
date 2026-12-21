# Reference inventory and migration corpus

All four documents were produced from source, not from prior Thread docs.

| Document | Source | Contents |
|---|---|---|
| `tiebalite-inventory.md` | `TiebaLite-4.0-dev/` (inside this repo) | 113 API methods / 65 paths / 20 protobuf commands; 39 screens; 50 primitives; 67 actions; 57 gestures; theme metrics; feature matrix. |
| `lightdao-inventory.md` | `../lightdao` (Flutter NMBXD) | 18 endpoints + CDN/image hosts; 21 screens + 29 sheets/dialogs; 30 widgets; 38 gestures; Material 3/AMOLED/wide layout; feature matrix. |
| `cfluxdo-inventory.md` | `../CFluxDo` (Flutter Discourse/Linux.do + Rust DoH) | 164 Discourse endpoints / 38 hosts; 124 page files; 341 widgets; 956 Dart files; DoH/ECH/CDN/CF/MessageBus/chat; 墨笺/Claude/VS Code designs; 49 shortcuts + gestures. |
| `feature-matrix.md` | synthesis | 304 capabilities, 304 feature rows, 177 buttons, 83 gestures/shortcuts, 20 API families, 16 delivery slices; 48 reuse / 71 extend / 182 new / 3 delete-merge. |

## Counts that matter

- **APIs**: Tieba 113 methods; NMBXD 18 endpoints + 2 CDN patterns; Discourse 164 endpoint literals + DoH/ECH/CF/MessageBus.
- **Screens**: Tieba 39; lightdao 21 + 29 overlays; CFluxDo 124 page files / 178 page-like classes.
- **UI vocabulary**: Tieba 50 primitives/23 composites; lightdao 30 widgets; CFluxDo 341 widget files.
- **Interactions**: Tieba 57 gestures; lightdao 38; CFluxDo 49 shortcuts + 19 touch + 9 pointer gestures.
- **Thread 2.0 target**: 5 primary destinations + conditional chat; 3 geometries; 72 components; 11 page templates; 119 tokens.

## Reference sources on disk

| Client | Path | Read it for | Licence |
|---|---|---|---|
| TiebaLite 4.0 | `TiebaLite-4.0-dev/` | Tieba protobuf/web/JSON endpoints, composer fields, sub-post reads, poll payload | GPLv3 — reference only |
| lightdao | `../lightdao/` | NMB endpoints, multipart posting, page termination, subscriptions | no licence file in the checkout |
| CFluxDo | `../CFluxDo/` | Discourse plugins (boost, post-voting, solved, chat AI, nested tree), network/gateway design, desktop interaction grammar | GPLv3 — reference only |

Read-only: never edit, stage or commit under these paths, and never copy code or
assets into Thread. Extract the wire shape / state machine / interaction grammar,
then implement it in Thread's own architecture. `AGENTS.md` §Reference sources
carries the same rule for agents.

## Thread implementation status

The rewrite landed and the version suffix is gone: product UI is
`composeApp/.../ui/{app,pages,shell}` over `composeApp/.../feature/**` state and
`composeApp/.../feature/wiring/**`; design tokens and primitives are
`core-ui/.../coreui/{design,components,interaction,platform}`. There is no v2
tree and no legacy-path switch.

Current UI state and gaps are tracked in `docs/design/ui-quality-audit.md` and
`docs/design/design-gap-audit.md`; feature capabilities are in `feature-matrix.md`.

## Non-negotiables

1. No source-specific pixels/`when(sourceId)` outside `SourceDialect`/capabilities.
2. Product UI uses only `coreui.design` primitives/tokens.
3. No new hash string keys; copy uses semantic keys.
4. One state model per screen; no duplicate action bars.
5. Long-press / drag / swipe / Enter / IME / keyboard behavior follows the Thread 3.0 UI contract.
