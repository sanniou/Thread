# Thread UI 架构与重构基线

> **⚠️ 历史文档。** 文中 `feature-forum` / `feature-reader` / `feature-feed` 三个模块
> 已在 `fe11944f` 删除，界面现在全部在 `composeApp/.../ui`（`ThreadApp`）与 `core-ui/design`；
> 旧的 `v2/` 栈正在清理，`v3/` 已删除。
> 当前实况见 [`docs/architecture/project-state.md`](../docs/architecture/project-state.md)。

> 基线：`0.56.0` · 依赖升级后（Kotlin 2.4.21 / Compose 1.13.0 / AGP 9.5.3）
> 目标：把「能用的多来源阅读器」重构为「一致、安静、可键盘操作、可访问的现代工作区」。
> 本文件是 UI 重构的单一设计基线；实现按第 10 节波次推进，旧组件只允许通过弃用层保留。

---

## 1. 审计结论（现状）

- 24 个 `*Page.kt` 共 10,884 行；10 个页面超过 500 行，最大 `ReaderPage.kt` 895 行。
- 组件层没有分层：`core-ui/widgets` 是 50 个文件的平铺目录，`Saniou*`/`Thread*`/`Modern*`/`Adaptive*`/无前缀五种命名并存。
- 三套页面头部、七套 chip/tag、两套 loading、15 个私有 empty state、9 个手写 dialog、26 个裸 `OutlinedTextField`、54 个裸 `IconButton`。
- 语义色失效：`ThreadSemanticColors.warning` 无任何读取方，warning banner 实际用 teal；`threadColors` 零引用。
- 117 处 `copy(alpha=…)`、32 处 1dp 边框使用 10 种不同 alpha；阅读宽度有 880/760 两个来源。
- 26 处动画绕过 `reducedMotion`；43 处 `contentDescription = null`；多个可点击容器无 `role`，最小点击目标 24–32dp。
- 17 个页面直接 `localDI()`，25 处 `rememberScreenModel`；`HistoryPage` 每次重组新建 ViewModel。
- 交互层缺陷（高优先级）：回复分页错误会顶掉主楼、Feed 无来源选择时空态死路、History 全量 eager compose、Subscription 重试弹出错误对话框、Bookmark effect 无收集方、Reader 错误状态从未渲染。

---

## 2. 设计原则

1. **内容是主角**：默认安静；边框、阴影、彩色只用于层级和状态，不做装饰。
2. **一个系统**：同类动作只有一种组件和一种视觉；禁止页面自造按钮/卡片/头部/空态。
3. **状态完整**：每个数据面必须定义 loading / empty / content / stale / error / append-error，错误必须可恢复。
4. **可访问**：所有可点击元素有 role + label；最小目标 44dp；键盘可达；焦点进入/离开模态可恢复。
5. **自适应**：同一份 common UI 覆盖手机底栏、平板 rail、桌面侧栏、三栏阅读；不在页面里判断平台。
6. **有节制的动效**：120–260ms；只做淡入、位移、尺寸；`reducedMotion` 全局生效。
7. **可测试**：页面 = 纯 `Content(state, onEvent)`；组件有 Preview；关键状态有单元测试。
8. **可演进**：新 API 与旧 API 并存一个波次，旧组件标注 `@Deprecated` 后删除。

---

## 3. 四层组件架构

```text
(d) feature components   feature-forum / feature-reader / feature-feed / composeApp
          │ 只能向下依赖
(c) patterns             core-ui: ScreenScaffold / StateHost / PagingList / ConfirmDialog / Navigation
          │
(b) atoms                core-ui: Button / IconButton / TextField / Chip / Card / Avatar / Skeleton / Divider
          │
(a) foundation           core-ui: Colors / Typography / Spacing / Radius / Elevation / Motion / Window
```

**强制规则**

- (a)(b)(c) 不得 import `thread.domain.*`、`thread.data.*` 或任何 feature 包。
- (d) 把领域模型映射为 (b)(c) 的 slot 参数；领域对象不进入通用组件签名。
- `core-ui` 不再 `api` 暴露 navigation / paging / webview；由使用方显式依赖。
- 每个 atom 必须有：`modifier` 参数、`enabled`、语义/role、最小尺寸、Preview。
- 每个 pattern 必须有：loading/empty/error 的默认实现，且允许调用方覆盖 slot。

目标包结构：

```text
core-ui/src/commonMain/kotlin/ai/saniou/coreui/
  foundation/   ThreadColors.kt ThreadTypography.kt ThreadSpacing.kt ThreadRadius.kt
                ThreadElevation.kt ThreadBorders.kt ThreadMotion.kt ThreadWindow.kt
  atoms/        ThreadButton.kt ThreadIconButton.kt ThreadTextField.kt ThreadChip.kt
                ThreadCard.kt ThreadBadge.kt ThreadAvatar.kt ThreadDivider.kt ThreadSkeleton.kt
  patterns/     ThreadScreenScaffold.kt ThreadStateHost.kt ThreadPagingList.kt
                ThreadConfirmDialog.kt ThreadSection.kt ThreadFilterBar.kt ThreadNavigation.kt
  richtext/     （保留，去 domain 化）
  platform/     （保留服务契约）
```

旧文件处置：`ModernLayout.kt` / `ReliabilityStates.kt` / `CommandSurface.kt` 在波次 1 拆解。`Dimens.kt` 只保留窗口宽度与兼容别名；`widgets/palette/*` 迁到独立模块或 `internal/`。

---

## 4. Foundation tokens

| Token | 规格 |
|---|---|
| `ThreadSpacing` | `xxs 2 / xs 4 / sm 8 / md 12 / lg 16 / xl 24 / xxl 32 / huge 40`；语义 `pageX/pageY/section/cardPadding/listGap`，由 density 派生 |
| `ThreadRadius` | `xs 6 / sm 10 / md 14 / lg 18 / xl 24 / full 999`；卡片默认 `lg`，输入 `md`，chip `full` |
| `ThreadElevation` | `none 0 / low 1 / medium 3 / high 6`；桌面默认 `none` + 1dp hairline |
| `ThreadBorders` | `hairline 0.5dp`；`subtle alpha .28 / soft .40 / strong .65`；颜色取 `outlineVariant` |
| `ThreadColors` | M3 roles + `success/onSuccess/successContainer`、`warning/…`、`info/…`、`link`、`focusRing`、`selection`、`overlayScrim`、`skeleton`、`readingSurface` |
| `ThreadTypography` | M3 15 roles + 语义 `pageTitle / sectionTitle / cardTitle / body / bodyStrong / meta / caption / code / quote / metric / label` |
| `ThreadMotion` | `instant 0 / fast 120 / medium 180 / slow 260`；`reducedMotion` 时全部 snap |
| `ThreadWindow` | Compact <700 / Medium 700–1100 / Expanded 1100–1600 / Large ≥1600；`supportsTwoPane` 从 Expanded 起 |

**唯一事实来源**：阅读宽度、页面最大宽度、分页 pageSize、内容间距只能来自 `ThreadWindow`/`ThreadSpacing`，禁止页面再定义。

---

## 5. Base atoms（b 层）

| Atom | API 要点 |
|---|---|
| `ThreadButton` | `variant: Primary/Secondary/Tertiary/Ghost/Danger`、`size: Sm/Md/Lg`、`loading`、`leadingIcon/trailingIcon`；无 text/content 时编译期不允许（重载而非空渲染） |
| `ThreadIconButton` | 必须提供 `contentDescription`；`size 40/48`；`variant: Standard/Tonal/Ghost` |
| `ThreadTextField` | Outlined/Filled/Borderless/Search 四种外观统一实现；`supportingText`/`isError`/`leading/trailing`；密码用 `BasicSecureTextField` |
| `ThreadChip` | Filter / Assist / Status 一套 API；`selected`、`leadingIcon`、`enabled`；最小高度 36dp，可点击区域 44dp |
| `ThreadCard` | `onClick?`、`selected`、`role`、`contentPadding`、`border/elevation`；替代所有手写 Surface 卡片 |
| `ThreadBadge` / `ThreadTag` | tone: Neutral/Brand/Success/Warning/Danger；替代 `MetricPill`/`PoTag`/`Badge`/`MetadataBadge` |
| `ThreadAvatar` | `url` + fallback initials；固定尺寸 24/32/40/56；`contentDescription` 由调用方给 |
| `ThreadDivider` | hairline，支持 inset |
| `ThreadSkeleton` | shimmer 遵守 reducedMotion；`line/circle/block` 三种形状 |

---

## 6. Common patterns（c 层）

| Pattern | 责任 |
|---|---|
| `ThreadScreenScaffold` | 唯一页面骨架：可选 back/menu、title/subtitle/eyebrow、actions、bottomBar、content max width、页面 padding、Escape 返回 |
| `ThreadStateHost` | 统一 `Loading/Empty/Error/Content(refreshing)`；`EmptyReason`（NoData/NoSource/Filtered/Search）带主 CTA；错误必须带 retry |
| `ThreadPagingList` | 统一 `LazyPagingItems` 的 loading/empty/error/append-error；列表尾部只出现一个 footer |
| `ThreadConfirmDialog` | 统一确认/危险确认；危险动作用 `Danger` 按钮，取消为 `Ghost`；焦点回到触发控件 |
| `ThreadSection` | 设置/详情分组：标题 + 描述 + 内容 + 分隔线；替代设置页手写分组 |
| `ThreadFilterBar` | 横向可滚动 chips + 清除；移动端不换行挤压 |
| `ThreadNavigation` | 工作区导航、侧栏、底部栏、rail 的唯一实现；快捷键标签按平台显示 |
| `ThreadCommandBar` | 搜索/筛选/命令入口的统一条 |
| `ThreadBanner` | cache/offline/refresh 状态；只在 stale/refreshing/failed 时出现，可 dismiss |
| `ThreadAdaptiveDialog` | 手机 bottom sheet、宽屏 dialog；含 focus trap/restore/back |

---

### 6.1 W1 已落地 API（迁移时直接调用，不要再造同义组件）

W1 已实现（`core-ui/src/commonMain/kotlin/ai/saniou/coreui/{foundation,atoms,patterns,previews}/`）：

- `MaterialTheme.spacing` / `MaterialTheme.threadRadius` / `MaterialTheme.threadElevation` / `MaterialTheme.threadColors` / `MaterialTheme.threadTextStyles`，由 `ThreadTheme` 提供；`ThreadTheme` 签名未变。
- `ThreadButton(onClick, text, variant, size, enabled, loading, leadingIcon, trailingIcon)`，另有 `content: @Composable RowScope.() -> Unit` 重载。
- `ThreadIconButton(icon, contentDescription, onClick, variant, size: Dp = 44.dp, enabled)`；`contentDescription` 必填。
- `ThreadTextField(value, onValueChange, appearance = Outlined, label, placeholder, leadingIcon, trailingIcon, supportingText, isError, singleLine, enabled, ...)`；`ThreadSearchField(query, onQueryChange, placeholder, ...)`。
- `ThreadChip(label, onClick, variant = Filter/Assist/Status, selected, enabled, leadingIcon)`。
- `ThreadCard(onClick?, selected, role, contentPadding?, borderStrength, elevation, shape?, content: ColumnScope)`。
- `ThreadBadge` / `ThreadTag` / `ThreadAvatar` / `ThreadDivider` / `ThreadSkeleton`；`ThreadTone` 为 Neutral/Brand/Success/Warning/Danger。
- `ThreadScreenScaffold(title, eyebrow?, subtitle?, meta?, onBack?, onMenu?, actions, bottomBar, contentMaxWidth?, contentPadding?, content: @Composable (PaddingValues) -> Unit)`；Escape 在 `onBack != null` 时自动绑定。
- `ThreadUiState<T> = Loading | Content(value, refreshing) | Empty(reason, actionLabel?, onAction?) | Error(ThreadUiError, onRetry?)`；`ThreadStateHost(state, loading, empty, error, content)`。
- `ThreadEmptyState` / `ThreadErrorState` / `ThreadStateLoading`。
- `ThreadInlineError(message, onRetry, retryLabel)`：列表内错误条，不替换已有内容。
- `ThreadConfirmDialog(title, message, confirmLabel, onConfirm, onDismiss, dismissLabel, danger, confirmEnabled)`。
- `ThreadSection(title, description?, showDivider, content)`。
- `ThreadFilterBar(items: List<ThreadFilterItem>, onSelect, trailing?)`。

尚未实现（W2/W4 再落，不要提前引用）：`ThreadPagingList`、`ThreadBanner`、`ThreadAdaptiveDialog`、`ThreadNavigation`、`ThreadCommandBar`。分页页面暂时组合 `LazyPagingItems.loadState` + `ThreadInlineError` + `ThreadStateHost`。

迁移约束：feature 页面只 import 上述 API；不要直接 import `androidx.compose.material3.Button/OutlinedTextField/FilterChip` 自造同义控件；颜色不写 `Color(0x...)`，间距不写裸 `dp`（用 `MaterialTheme.spacing.*`）。

## 7. Feature components（d 层）

- 论坛：`ForumTopicCard`、`ForumHeroTopic`、`ForumReplyCard`、`SubCommentPreview`、`ForumChannelCard`、`ComposerSheet`。
- Reader：`ReaderArticleRow`、`ReaderSourceRow`、`ReaderPreviewPane`、`ArticleBody`。
- Feed：`FeedTimelineCard`、`SocialPostCard`、`FeedSourceFilter`。
- App：`InboxEventRow`、`ActivityRow`、`SourceHealthRow`、`BookmarkRow`、`SettingsSection` 组合。

规则：feature 组件只接收领域模型 + 回调；不直接读 DI、不直接发导航、不自己实现 loading/empty/error；分页状态由页面注入。

---

## 8. Screen 与 Shell 架构

**Screen 形状**

```kotlin
class TopicDetailScreen(params) : Screen {
  @Composable override fun Content() {
    val holder = rememberScreenModel { graph.topicDetail(params) }
    val state by holder.state.collectAsStateWithLifecycle()
    CollectEffects(holder.effects)
    TopicDetailContent(state, holder::onEvent)
  }
}

@Composable fun TopicDetailContent(state: TopicDetailUiState, onEvent: (Event) -> Unit)
```

- `Content` 只接收不可变 state + 事件 lambda；不出现 `localDI`、`rememberScreenModel`、`LocalNavigator`、`stringResource`。
- `UiState<T>`：`Loading / Content(value, refreshing) / Empty(reason) / Error(UiError)`；`UiError` 只含数据（type/message/retryable），retry 是事件。
- `UiEffect`：`Snackbar / Navigate / Copy / Share / OpenUrl / Back`；统一 `CollectEffects`，使用 buffered Channel，禁止无收集方的 rendezvous `Channel`。
- 分页只暴露一个 `LazyPagingItems`；刷新/错误由 state host 处理。

**Shell**

- `App.kt` 目标 <120 行：`AppShell(services)`。
- `AppShell` 负责：DI 图、主题、`ThreadAdaptiveWindow`、`NavigatorHost`、`OverlayHost`、服务 CompositionLocal。
- `AppStateHolder` 负责：workspace session、entry/deep-link、challenge、notification、refresh 调度。
- 单一 `Destination` sealed type + `AppRouter`；删除 `screenFor`、`Route` 对象、重复的导航列表与命令列表。
- `OverlayHost` 位于 `ThreadAdaptiveWindow` 内部，保证手机 bottom sheet / 宽屏 dialog 正确。
- 快捷键注册表：scope/priority/文本输入抑制/平台标签；Android 返回键与 Escape 共用一个 dispatcher。

---

## 9. UX / 可访问性验收清单

- [ ] 每个数据面都有 loading / empty / error / stale / append-error，错误可重试。
- [ ] 破坏性动作（删除、覆盖、清空、恢复备份）必须确认；可撤销的用 Snackbar undo。
- [ ] 所有可点击元素 role + label；最小 44dp；图标按钮必须有 `contentDescription`。
- [ ] 键盘：Esc 关闭最上层；Ctrl/Cmd+K 命令；列表 screen 有刷新/返回；模态焦点陷阱与恢复。
- [ ] 所有动画遵守 `reducedMotion`。
- [ ] 颜色对比度 ≥ 4.5:1（正文）/ 3:1（大字）；warning/success 使用语义色。
- [ ] 移动端底部栏只保留 4 个高频入口；其余进 overflow；History 在导航中有明确入口或移除。
- [ ] 手机/平板/桌面三档截图通过：400 / 900 / 1300 / 1700dp。
- [ ] 无硬编码中文/英文产品文案；i18n key 语义化。
- [ ] 长列表使用 `items(count)` + key；详情页主楼与回复错误解耦。

---

## 10. 迁移波次

| 波次 | 状态 | 范围 | 验收 |
|---|---|---|---|
| W0 | ✅ 完成 | 设计基线与审计（本文件） | 组件清单、问题清单、波次表评审通过 |
| W1 | ✅ 完成 | foundation + atoms + patterns（6 个）+ Previews | `:core-ui:compileKotlinJvm` 绿；每个 atom 有 Preview；`core-ui` 不再 `api` 暴露 navigation/paging/webview |
| W2 | ✅ 完成 | Shell：AppShell / AppStateHolder / Destination / OverlayHost / ShellNavigator | `App.kt` 160 行（入口 + DI）；深链/通知/恢复行为不变；8 个 shell 契约测试 |
| W3 | ✅ 完成 | Forum 主路径：TopicDetail 拆 4 文件 → Topic/Channel/Post/Search | 主楼与回复错误解耦；Forum 活动 raw IconButton/TextField/FilterChip = 0；键盘/焦点通过 |
| W4 | ✅ 完成 | Reader + Feed：ReaderPage 拆 4 文件 / ArticleDetail / UnifiedFeed | 两栏从 Expanded 起；空态 CTA 正确；Reader/Feed 错误内联且缓存内容保留 |
| W5 | ✅ 完成 | 辅助页：Inbox / Bookmark / History / Activity / Operations / Settings / GlobalSearch | 统一 state host/dialog/banner；辅助页 raw IconButton/TextField/FilterChip = 0；Operations/Settings 已拆分 |
| W6 | ✅ 基本完成 | 可访问性、i18n、截图/性能门禁收口、大文件拆分 | 活动 raw 控件 0、页面级 `localDI` 0、全部 first-party 产品文件 <450 行、21 页 Compose smoke + 1 个截图 smoke、Kover 门禁 60/33；仅 hash i18n key 与 pixel-diff/Android/iOS UI 作为长期项保留 |

每个波次独立可编译、可回滚；波次内按页面小步提交，禁止跨波次大爆炸替换。

---

## 11. 测试与度量

- 组件：每个 atom/pattern 至少 1 个 `@Preview`（手机/桌面两档）+ 1 个 Compose UI 测试（role/标签/点击）。
- 状态：每个 ScreenStateHolder 的 loading/empty/error/refresh 单测。
- 视觉：4 档宽度截图冒烟（400/900/1300/1700dp）。
- 可访问性：`contentDescription` 缺失、点击目标 <44dp、未本地化文案在 CI 中按 0 容忍。
- 性能：列表首屏 compose 数、详情页重组数、长列表滚动帧率；History 不允许 eager `for (0 until itemCount)`。
- 门禁：`:core-ui:jvmTest`、`:composeApp:jvmTest`、`:composeApp:compileKotlinJvm`、desktop smoke。

---

## 12. 非目标与风险

- 不在本阶段改数据层/协议；页面重构不得改变仓储语义。
- 不做品牌插画、重动效、Web 端适配。
- 风险：Voyager Screen 身份变化会丢失 `rememberScreenModel`/saveable state；每个迁移页面必须保留稳定 route key。
- 风险：`WorkspaceSession` 的 lastContent/listAnchor 语义不能被 UI 重构改变；先加 characterization test。
- 风险：一次性替换 24 个页面会失控；严格按波次，每波保持可运行。

---

## 13. 当前验证记录（2026-12-02）

- `JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :core-ui:jvmTest :composeApp:compileKotlinJvm :composeApp:jvmTest --rerun-tasks` → **BUILD SUCCESSFUL**；`composeApp:jvmTest` 15 tests / 0 failures（含 `AppShellContractTest` 8 项）。
- `./gradlew :composeApp:run --args="--smoke-check"` → `Thread Desktop offline startup probe passed: discourse, nmb, tieba`。
- 活动 raw 控件（`IconButton/OutlinedTextField/TextField/FilterChip/AssistChip`，排除 W1 atoms）：feature-forum 0、feature-feed 0、composeApp 0；feature-reader 仅 3 处（ExposedDropdownMenu 锚点 2 + 只读导出 payload 1，均有代码注释说明）。
- `ThreadIconButton` 默认尺寸 44dp；`ThreadChip` 视觉 36dp + 触摸 44dp；`ThreadAvatar` 用 `clearAndSetSemantics` 暴露单一 contentDescription。
- 未验证：真机/截图门禁。当前环境通过 X11 抓取 Wayland/XWayland 窗口只得到黑底，无法作为视觉证据；需在有合成器权限的环境补 400/900/1300/1700dp 截图。
- 文件拆分结果（W6）：`PostPage` 719→324、`UserDetailPage` 618→229、`ChannelPage` 594→192、`SearchPage` 538→205、`UnifiedFeedPage` 691→329、`ReaderScreen` 585→339、`ActivityCenterPage` 657→248、`InboxPage` 522→230；对应 `*Sections.kt` 均 ≤447 行。全部目标页 <450 行。
- 已清零：页面级 `localDI()`（统一到 `core-common` 的 `rememberParameterizedScreenModel`）、活动 raw 控件、first-party 产品文件 >450 行；`PagingStateLayout`/`AdaptiveModal` 已承担原计划的 `ThreadPagingList`/`ThreadAdaptiveDialog` 职责。
- 长期项：527 个 hash i18n key、pixel-diff golden、Android/iOS UI 测试。
