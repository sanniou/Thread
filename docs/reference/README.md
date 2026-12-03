# Reference inventory and Thread 2.0 rewrite corpus

All four documents were produced from source, not from prior Thread docs.

| Document | Source | Contents |
|---|---|---|
| `tiebalite-inventory.md` | local `TiebaLite-4.0-dev/` | 113 API methods / 65 paths / 20 protobuf commands; 39 screens; 50 primitives; 67 actions; 57 gestures; theme metrics; feature matrix. |
| `lightdao-inventory.md` | `../lightdao` (Flutter NMBXD) | 18 endpoints + CDN/image hosts; 21 screens + 29 sheets/dialogs; 30 widgets; 38 gestures; Material 3/AMOLED/wide layout; feature matrix. |
| `cfluxdo-inventory.md` | `../CFluxDo` (Flutter Discourse/Linux.do + Rust DoH) | 164 Discourse endpoints / 38 hosts; 124 page files; 341 widgets; 956 Dart files; DoH/ECH/CDN/CF/MessageBus/chat; 墨笺/Claude/VS Code designs; 49 shortcuts + gestures. |
| `thread-ui-audit.md` | `Thread` @ `a6a787ca` | 10 workspace + 18 task routes; two token stacks; measured contrast/chrome cost; 30-item rewrite backlog; 3 redesign directions. |
| `feature-matrix.md` | synthesis | 304 capabilities, 304 feature rows, 177 buttons, 83 gestures/shortcuts, 20 API families, 16 delivery slices; 48 reuse / 71 extend / 182 new / 3 delete-merge. |
| `../design/thread-2.0-ui-spec.md` | synthesis | 119 tokens, 72 components, 11 page templates / 22 routes, 49 shortcuts, 7 slices; complete Thread 2.0 design contract. |

## Counts that matter

- **APIs**: Tieba 113 methods; NMBXD 18 endpoints + 2 CDN patterns; Discourse 164 endpoint literals + DoH/ECH/CF/MessageBus.
- **Screens**: Tieba 39; lightdao 21 + 29 overlays; CFluxDo 124 page files / 178 page-like classes.
- **UI vocabulary**: Tieba 50 primitives/23 composites; lightdao 30 widgets; CFluxDo 341 widget files.
- **Interactions**: Tieba 57 gestures; lightdao 38; CFluxDo 49 shortcuts + 19 touch + 9 pointer gestures.
- **Thread 2.0 target**: 5 primary destinations + conditional chat; 3 geometries; 72 components; 11 page templates; 119 tokens.

## Thread 2.0 implementation status

- `core-ui/.../v2/` — new token set + primitives/patterns (Paper/Graphite/AMOLED, adaptive geometry, list rows, split pane, command palette).
- `composeApp/.../v2/shell` — Workbench shell + Home (in progress).
- `composeApp/.../v2/feed` + `v2/thread` — Feed and reader (in progress).
- Old pages remain compiled behind the legacy path until each v2 template is verified; deletion is a later slice.

## Non-negotiables

1. No source-specific pixels/`when(sourceId)` outside `SourceDialect`/capabilities.
2. No old `ThreadCard`/`ContextHero`/`Dimens`/`ThreadScreenScaffold` in v2.
3. No new hash string keys; v2 copy uses semantic keys.
4. One state model per screen; no duplicate action bars.
5. Long-press / drag / swipe / Enter / IME / keyboard behavior follows `thread-2.0-ui-spec.md` §7.
