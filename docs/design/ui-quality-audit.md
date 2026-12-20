# UI 质量与迁移审计（2026-12-20）

对照 `docs/design/thread-3.0-ui-contract.md`、`docs/design/thread-3.0-board-reference.md` 与
`docs/design/design-gap-audit.md`，按「流畅化 / 可用性 / 可读性 / 现代化」四维 + 迁移审查
逐页检查 `composeApp/.../ui/` 与 `core-ui/.../design/` 的实际代码与离屏截图（`composeApp/build/reports/workspace/`）。
状态：`fixed` = 本轮已提交；`open` = 仍未做（按优先级）。

## 一、本轮修复（fixed）

### 流畅化

| # | 问题（定位） | 修复 |
|---|---|---|
| 1 | `ui/pages/channels/ThreadChannelsPanes.kt` 三栏分隔条拖动只在 `onDragStopped` 提交宽度，拖动过程无实时反馈 | 本地 `dragged` 实时驱动 + `liveChannel/liveTopic` 回调；`onDragEnd(final)` 落盘 |
| 2 | `ui/pages/channels/ThreadFloorRail.kt` 每楼一个 `BoxWithConstraints`（500 楼=500 子组合），只支持点击不支持拖动，没有视口位置 | 单 gesture loop 同时处理点击与拖动跳转；tick 改 `drawBehind` 绘制；4dp 居中视口带（仅在部分可见时绘制）；`semantics.onClick` 保留测试可用 |
| 3 | `ui/pages/channels/ThreadTopicListPane.kt` 切频道不重置滚动；`autoLoadedKey` 只按列表状态 remember，同页数频道会继承“已加载” | 共享 `rememberLazyListState()` + `LaunchedEffect(selectedChannelId, isSearching)` 回顶；`autoLoadedKey` 以频道为 key |
| 4 | `ui/pages/settings/ThreadSettingsPage.kt` 面板切换不重置滚动 | `LaunchedEffect(activeSection) { scrollState.scrollTo(0) }` |
| 5 | `ui/pages/settings/ThreadSettingsPage.kt` 开关无动画、拇指硬编码 `Color.White`、行与开关双重 clickable | `toggleable(role = Role.Switch)` 整行单一目标；`animateColorAsState/animateDpAsState`；拇指用 `surfaceRaised` token |
| 6 | `ui/pages/settings/ThreadSettingsControls.kt` 阅读宽度滑块每个拖动采样都 `save()` 写库；轨道 24dp/拇指 16dp；‹ › 无命中区/键盘/语义 | 拖动只更新本地 draft，松手 `onValueChangeFinished` 落盘一次；44dp 命中区 + 20dp 拇指；`progressBarRangeInfo`/`setProgress` + 左右方向键 ±20dp；箭头改 44dp `StepButton` |
| 7 | `ui/pages/library/ThreadLibraryPage.kt` 只能点“加载更多”，无触底自动加载；无 key；切 section 不重置滚动 | `snapshotFlow` 触底自动 append（仅 `next != null && !loading && error == null`）；稳定 key；切 section 回顶 |
| 8 | `ui/pages/home/ThreadHomePage.kt` 推荐/热门切 tab 继承旧滚动；列表无 key；指标卡/快捷入口固定 Row 窄窗溢出 | tab 切换回顶；topic/suggestion 稳定 key；两处 Row 加 `horizontalScroll` |
| 9 | `ui/pages/inbox/ThreadInboxPanes.kt` 分类栏行高 36dp、无 hover 过渡 | `heightIn(min = 44.dp)` + hover 背景动画 + `selected` 语义 |
| 10 | `ui/pages/channels/ThreadPostFloor.kt` / `ThreadReaderTitleBlock.kt` / `ThreadFloorParts.kt` 的楼层动作、菜单行、楼中楼动作、`ThreadHomeChrome.kt` 的 SectionHeader 动作命中区 <44dp | 全部 `heightIn(min = ThreadLayout.minTouchTarget)`，文字居中对齐 |
| 11 | `ui/pages/inbox/ThreadInboxRows.kt` 「已静音」标签命中区约 12dp | 包 44dp `Box`，字形不变 |
| 12 | `ui/pages/settings/ThreadSettingsPage.kt` 设置导航行 38dp、无 hover/选中语义 | 44dp + hover 背景动画 + `Role.Tab` + `selected` |

### 可用性

| # | 问题（定位） | 修复 |
|---|---|---|
| 13 | `core-ui/.../design/primitives/ThreadField.kt` 只设 `ImeAction.Search`，无 `KeyboardActions`/`onSearch`，桌面 Enter 无效 | 新增 `onSearch: (() -> Unit)? = null`；`KeyboardActions(onSearch/onDone)` + 单行 Enter `onPreviewKeyEvent`（多行不拦） |
| 14 | `ui/pages/channels/ThreadTopicListPane.kt` 吧内搜索字段没有提交入口，`SubmitSearch` 永远不派发（旧 `feature/channels/ChannelSearchPane.kt:66` 有） | 搜索字段 `onSearch = SubmitSearch` + 右侧「搜索」按钮（空查询禁用）；搜索中显示「退出搜索」 |
| 15 | `ui/pages/search/ThreadSearchPage.kt` 打开不聚焦；提交键无 `onSearch`；图标按钮 tint 覆盖 Tonal 的 accent | `LaunchedEffect` 自动聚焦；`onSearch = { submit() }`；tint 按可提交态取 `accent/inkDisabled` |
| 16 | `ui/pages/account/ThreadLoginPage.kt` 固定 48dp 边距 + 400dp 卡片，窄窗溢出；无关闭按钮 | `BoxWithConstraints < 820dp` 去掉品牌栏、卡片 `widthIn(max=400dp).fillMaxWidth()` + 纵向滚动；右上角「关闭登录」44dp |
| 17 | `ui/pages/sources/ThreadSourcesPage.kt` 无关闭按钮 | 标题行右侧「关闭数据源」 |
| 18 | `ui/app/WorkspaceSurfaceStack.kt` 外层 scrim clickable 被内层全屏 clickable 完全遮挡（死代码），Login/Sources 只能靠 Esc 退出 | 移除死 scrim 点击；Login/Sources 接 `onClose = onDismiss` 提供可见关闭 |
| 19 | `ui/pages/settings/ThreadSettingsPage.kt` 窄窗 232dp 左栏挤压内容 | `BoxWithConstraints < 720dp` 改顶部横向滚动 tab 条，面板全宽（提取 `SettingsPanelContent` 共用） |
| 20 | `ui/pages/settings/ThreadSettingsPage.kt` 主题卡固定 Row，不换行 | `FlowRow` |
| 21 | `ui/pages/profile/ThreadProfileLoader.kt` 把 `account.sourceId`（如 `discourse`）直接当 `sourceName` 显示；`ui/app/ThreadWorkspaceProfile.kt` 选账号列表 meta 也打印内部 id | 用 `connectorRegistry.source(id)?.name` 解析显示名；新增 `ThreadProfileLoader.sourceLabel`，选账号行改用它 |
| 22 | `ui/shell/ThreadWindowChrome.kt` 三个 12dp 圆点即点击目标、硬编码 macOS 颜色、无 contentDescription | 24×44dp 命中条；`ThreadWindowTraffic` token（`core-ui/.../design/tokens/ThreadTokens.kt`）；`Role.Button` + 关闭/最小化/最大化窗口语义 |
| 23 | `ui/pages/channels/ThreadImageViewer.kt` / `ThreadImageViewerSave.kt` 硬编码 `ViewerChrome/ViewerChromeStrong/Color.White` | 新增 `overlay/overlayStrong/onOverlay` token 并替换 |

### 可读性

| # | 问题（定位） | 修复 |
|---|---|---|
| 24 | `ui/pages/channels/ThreadReaderTitleBlock.kt:432` `String.format("%.1fk", …)` 只在 JVM 存在，`commonMain` 的 Android/iOS 目标会编译失败 | 纯整数四舍五入实现（1050→1.1k、1000→1k、9999→10k） |
| 25 | 列表/设置行缺 `maxLines`/稳定 key 导致长标题挤压 | 设置导航/菜单行 `maxLines` 与居中对齐；Home/Library/Tag 列表稳定 key |

### 迁移审查（fixed）

| # | 发现 | 处理 |
|---|---|---|
| 26 | `ui/pages/tag/ThreadTagPage.kt` 是 `ui/` 里唯一仍用旧 `coreui.components.primitives.ThreadButton` + `components.patterns.ThreadListRow` 的页面 | 迁到 `design.primitives.ThreadButton(Ghost/Small)` + `ThreadRow` + `ThreadAvatar`/32dp 占位，保留全部 testTag |
| 27 | `ui/` 仅剩的 `coreui.components` 依赖是共享的 content/media/patterns/theme（`ThreadPopoverMenu`、`ThreadSpinner`、`BodyMarkup`、`MediaKind`、`ThreadComponentsTokens` 等），非第二套页面组件 | 保留；见下方 open |

## 二、仍未做（open，按优先级）

### P1 — 体验缺口

- **两套 Toast 宿主**：workspace 用 `design.primitives.ThreadToast`，reader 仍用
  `coreui.components.primitives.ThreadToastHost/ThreadToastHostState`（`ui/pages/channels/` 4 处引用）。
  建议把 reader 通知也迁到 design `ThreadToast`，移除 components 的 toast 宿主。
- **旧 UI 文件不可达但未删**：从 `ui/` + tests + platform 出发的文件级 BFS 仅 8 个完全不可达
  （`feature/browser/InAppBrowserSurface.kt`、`feature/challenge/ChallengeWebView.kt`、
  `feature/media/PlatformMedia.kt`、`feature/miniapp/MiniAppRoutePane.kt`、
  `feature/miniapp/MiniAppRuntimeFrame.kt`、`feature/preview/Previews.kt`、
  `feature/preview/ThreadPreviewHost.kt`、`feature/store/StoreRoutePane.kt`），其中多数有
  platform actual 或旧测试引用；需要按模块确认后成批下线，而不是继续保留 216 个 `feature/` 内
  `@Composable` 文件与旧测试（`ComposePageSmokeTest` 等仍编译旧 UI）。
- **页面/目的地切换无动画**：契约 180ms 过渡未接，`ThreadWorkspace` 直接切换内容。
- **`design-gap-audit.md` 其余 open 项**：双标题栏（#10）、主题行封面/未读（#13）、
  reader hero 题图（#14）、楼层 gutter 引用/举报（#15）、消息中心细节（#20）、书架摘要/进度（#21）、
  用户主页封面/关注/媒体墙（#22）、搜索空态热门/相关版块（#23）、设置通知方式/账号安全/扩展入口（#25）、
  登录首启/扫码/第三方禁用（#26）等。

### P2 — 细节打磨

- `ThreadIconButton` / `ThreadRow` 的 hover 背景目前是即时切换，没有过渡动画。
- `ThreadPostFloor.kt` 的 `FloorAction` 之间只有 4dp 间隔，44dp 命中区会相邻；可加大
  `horizontalArrangement` 到 8dp 避免误触。
- `ThreadSettingsPage.kt` 的 `ThreadSwitch` 使用 `Modifier.offset(x = …)` + 自定义 `offsetX` 包装，
  可直接简化为 `Modifier.offset(x = thumbOffset)`。
- 阅读宽度滑块 `StepButton` 的 `‹`/`›` 字形偏小，可用 16dp 图标或 `bodyStrong` 提高可读性。
- `core-ui.components` 的 `ThreadDivider`、`ThreadThemeStyleStore` 等仍被 `ui/` 引用；长期应收敛到
  `design` 一套 token/primitive。

## 三、验证

- `:core-ui:jvmTest`：269 tests，0 fail。
- `:composeApp:jvmTest`（提交前工作树全量）：2994 tests，0 fail。
- 重点回归（均 0 fail）：`ThreadChannelsThreePaneTest`(7)、`WorkspaceReaderChromeTest`(6)、
  `ResponsiveScreenshotTest`(4)、`DesignParityScreenshotTest`(13，含新增 `settingsCompact` 700px)、
  `HomeParityTest`(10)、`ThemeCardsTest`(2)、`NotificationAndOfflineSettingsTest`(2)、
  `SearchEmptyStateTest`(3)、`ThreadTagPageTest`(1)、`ProfileParityTest`(4)、
  `ProfileAccountRoutingTest`(2)、`InboxThreePaneTest`(3)、`LibraryRailParityTest`(3)、
  `ThreadLoginSecretFieldTest`(1)。
- 截图产物（`composeApp/build/reports/workspace/`）：`design-channels-three-pane.png`、
  `design-settings.png`、`design-settings-700.png`（新增，验证 <720dp 横向索引）、
  `design-tag-page.png`、`design-responsive-900/1024/1440/1920.png`。

## 四、第二轮迁移审查（2026-12-21，提交 ea16b003）

旧 UI 层删除（8ad52b2e）后遗留的「reducer 有流程、界面没有宿主」缺口逐项核对并落地：

| # | 缺口（定位） | 修复 |
|---|---|---|
| 28 | 举报无理由选择器：`ThreadEvent.ReportPost` 直接产 `ThreadEffect.ReportPost`，`ThreadStore` 走 2 参 `reportPost`，服务器用第一个 flag 理由；`ReaderReportDialog` 无引用 | 新增 `ThreadReducerReport` + `ThreadReportState`（`ThreadState.report`）；`LoadReportReasons` / `SubmitReportPost` 两个 effect；失败留在面板内显示服务器原话；`ThreadReaderPane` 挂 `ReaderReportDialog` |
| 29 | 删除确认无宿主：`RequestDeletePost` 只改 `deleteTargetPostId`，永远无法确认 | `ThreadReaderPane` 挂 `ReaderDeleteDialog`，`ConfirmDeletePost` / `DismissDelete` 接上 |
| 30 | 关注级别 sheet 无宿主：`watchSheetOpen` 无人渲染 | `ThreadReaderPane` 挂 `ReaderWatchDialog`；`readerWatchLevelTag` 从外层 Column 挪到 `ThreadChip` 自身，点击命中 |
| 31 | 标题菜单只有 分享/复制/跳转/举报/收藏/订阅；缺 跳到首条未读、在浏览器打开、认领/取消指派、隐藏/显示楼中楼、关注级别、标记未读 | `TitleMenu` 全部补上，每项按能力位/服务器负载门控（无 tracking 连接器的来源不出现关注级别） |
| 32 | 阅读位置与已读从未上报：`ui/` 对 `AnchorChanged` / `MarkRead` 0 引用 | `ReaderFloors` 用 `snapshotFlow` 上报锚点楼层与可见未读（仅平流、非主题内搜索） |
| 33 | 历史从不写入：`composeApp` 生产代码 0 调用 `addToHistory` / `updateHistoryPosition` | `DomainThreadDependencies` 在 `loadThread` 三路径记一次访问（`recordVisit`），`markRead` 顺带写续读楼层 + PO/倒序 |
| 34 | 输入坞能力缺失：Tieba `requiresPostWarning` 时 `onSend` 停在 `warningOpen`，界面不渲染 → 回复永久发不出；附件、水印/原图/作者、投票、预览、全屏、表情面板、草稿状态、取消编辑、首键展开均未派发 | 新增 `ThreadComposerDockExtras.kt`（警告门、编辑 chip、附件 chips、选项行、投票构建、预览、全屏、表情、草稿状态）；`ComposerDock` 接线并在 `expanded` 时用 Multiline 字段、首键派发 `ExpandComposer` |
| 35 | 旧 `feature/thread/ThreadPageSheets.kt` 仍编译（仅旧 smoke test 引用） | 删除该文件与 `ThreadReportDialogSmokeTest` |

验证（干净 worktree `HEAD`）：`:composeApp:jvmTest` 2550 tests，0 fail / 0 error / 0 skipped。

仍未做（承接上一轮 open）：
- 两套 Toast 宿主（reader 仍用 `components.primitives.ThreadToastHostState`）。
- 页面/目的地切换动画；`design-gap-audit.md` 其余 open（#9 快捷键全局 handler、#10 双标题栏、#13/#20/#21/#22/#23/#25/#26/#28）。
- 主题内搜索、树形视图（`SetViewMode` / `TopicSearchChanged` / `OpenNestedContext`）、Boost 等事件在 `ui/` 仍 0 引用。
- `ThreadReadingStore`（TOC/AI 摘要/编辑历史/楼中楼 sheet/实时频道）未接入 `ui/`，仅有单测。
