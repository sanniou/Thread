# 测试覆盖审计（2026-12-03，post-refactor）

> 快照：**2026-12-03 05:10 +0800**，工作区基于 `64e02505`（release 0.56），未提交。
> 数字来自源码与 Gradle XML 双重核对；连续两次全量 `--rerun-tasks` 均为
> **268 个测试类 / 1469 个 `@Test` / 0 failures / 0 errors / 0 skipped**。
> Kover 聚合（**含 `composeApp`**）：行覆盖 **60.50%**、分支覆盖 **33.64%**。

## 1. 结论

**测试面已基本闭合，但仍不能声称「所有可测试内容都 100% 覆盖」。**

可以声称：

- **27/27 ViewModel adapter 直接实例化测试**（Theme 9A），每个都验证构造/初始状态/事件委托；
- 27/27 reducer + 46 个 state holder 均有测试；
- **10/10 remote API 接口、127/127 HTTP 方法**有 Ktorfit MockEngine 契约测试；
- **115/115 UseCase** 有直接测试；
- **42/42 Repository** 有直接测试；
- **21 个页面 / 51 个页面级 Compose smoke** + 1 个截图 smoke；
- 5 条平行 paging flow 已收进 `UiState`，无平行 paging 属性；
- 13 个参数化页面已改用 `core-common` 的 `rememberParameterizedScreenModel`，页面级 `localDI()` 为 0；
- Kover 门禁行 ≥60% / 分支 ≥33%，聚合包含 composeApp。

仍不能声称：

- 15 个 effect channel 只验证了单消费者；没有多 collector/overflow 测试；
- 13 个 VM 通过 fake text resolver 注入文案，真实本地化字符串未逐条验证；
- 没有 pixel-diff golden 基线（只有渲染 smoke），没有 Android/iOS UI 测试；
- `core-ui` 仍有 3 个 >450 行的文件：2 个 vendored palette 移植、1 个 `RichText.kt` 已拆分后
  的边界情况见 §7。

## 2. 总量（Gradle XML）

| 模块 | 测试类 | `@Test` | failures | errors | skipped |
|---|---:|---:|---:|---:|---:|
| core-domain | 36 | 196 | 0 | 0 | 0 |
| core-data | 73 | 235 | 0 | 0 | 0 |
| core-ui | 21 | 81 | 0 | 0 | 0 |
| feature-forum | 64 | 512 | 0 | 0 | 0 |
| feature-reader | 9 | 91 | 0 | 0 | 0 |
| feature-feed | 4 | 35 | 0 | 0 | 0 |
| composeApp | 61 | 319 | 0 | 0 | 0 |
| **合计** | **268** | **1469** | **0** | **0** | **0** |

其中 presentation reducer/holder/adapter 测试 101 个文件 / 830 个测试；其余为 core-domain/core-data/core-ui、
集成、shell、离线发现、数据库/分页/契约/21 页 smoke/截图 smoke。

## 3. 与 pre-refactor 基线对比

| 模块 | before `@Test` | after `@Test` | Δ |
|---|---:|---:|---:|
| core-domain | 18 | 196 | +178 |
| core-data | 67 | 235 | +168 |
| core-ui | 7 | 81 | +74 |
| feature-forum | 14 | 512 | +498 |
| feature-reader | 0 | 91 | +91 |
| feature-feed | 0 | 35 | +35 |
| composeApp | 15 | 319 | +304 |
| **合计** | **121** | **1469** | **+1348** |

基础设施：`kotlinx-coroutines-test` 已加入 feature/commonTest 与 composeApp/jvmTest；核心测试用
`runTest` + `backgroundScope` + fake，不使用 MockK/Turbine。页面/VM 测试的 Main dispatcher 由
`LeakGuardedMainDispatcher` 隔离（forum/reader/feed/composeApp 四份），并在每个测试 `finally`
取消泄漏的顶层协程后再 `resetMain`。

## 4. ViewModel 覆盖

- **27/27 adapter 直接实例化**（Theme 9A）：构造、初始状态、至少一个事件转发/effect；
- 27/27 有 `*ReducerTest`；
- 27/27 至少一个 `*StateHolderTest` / `*HoldersTest`；
- `TopicViewModel` facade 路由、`SyncSettingsViewModel` 4 个 concern holder、`UserDetailViewModel`
  Back 委托均在 adapter/holder 测试中覆盖。

## 5. API 契约覆盖

10/10 个 remote API 接口、127 个 HTTP 方法已有 Ktorfit MockEngine 契约：

| API | 方法 | 契约测试 |
|---|---:|---|
| `DiscourseApi` | 8 | `DiscourseHttpContractTest` |
| `NmbXdApi` | 25 | `NmbXdContractTest` |
| `OfficialProtobufTiebaApi` | 20 | `TiebaProtobufContractTest` |
| `OfficialTiebaApi` | 27 | `TiebaJsonContractTest` |
| `AppHybridTiebaApi` | 4 | `TiebaJsonContractTest` |
| `LiteApiInterface` | 2 | `LiteApiContractTest` |
| `MiniTiebaApi` | 18 | `MiniTiebaApiContractTest` |
| `NewTiebaApi` | 7 | `NewTiebaApiContractTest` |
| `SofireApi` | 1 | `SofireApiContractTest` |
| `WebTiebaApi` | 15 | `WebTiebaApiContractTest` |

另外 `TiebaModelDefaultsTest` 锁定可选字段缺失时解码为 null。Theme 7B 修复了
`@Headers` 冒号截断、双斜杠路径、5xx bean body 误判成功、nullable DTO 必填字段四个生产缺陷。

## 6. UseCase / Repository

- **UseCase：115/115 有直接测试**；core-domain 196 个测试。
- **Repository：42/42 有直接测试**；Theme 9A 补齐
  `ChannelActionRepository`、`ReferenceRepository`、`UserContentRepository`、
  `DefaultProductActionExecutor`。

## 7. 页面级 Compose UI

**21 个页面 / 51 个 smoke 测试**（`composeApp/src/jvmTest/.../feature/...`）：

| 页面 | 测试 | 页面 | 测试 |
|---|---:|---|---:|
| Bookmark | 4 | Channel | 1 |
| Inbox | 2 | Forum Search | 2 |
| History | 2 | TopicDetail | 3 |
| GlobalSearch | 3 | Trend | 2 |
| Operations | 4 | TopicHub | 3 |
| ActivityCenter | 4 | ArticleDetail | 2 |
| SyncSettings | 3 | AddFeedSource | 2 |
| SocialDetail | 3 | Post | 2 |
| Reader | 2 | UserDetail | 3 |
| SourceManager | 1 | CommandPalette | 2 |
| AppShell | 1 | | |

core-ui W1 atoms/patterns：6 个测试文件 / 24 个测试（含 `ThreadTextField.readOnly`）。
**截图 smoke**：`BookmarkScreenshotSmokeTest.kt` 使用 `captureToImage` 渲染 Bookmark 空态，断言
非空尺寸、≥1 不透明像素、>1 颜色、≥1 非背景像素；实测 1024×768 / 965 色 / 145177 非背景像素，
无 DISPLAY/WAYLAND_DISPLAY 也可通过（Skiko 软件渲染）。不是 pixel-diff golden。

## 8. Kover 覆盖率

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew coverageJvmReport :composeApp:compileKotlinJvm
```

聚合模块：core-domain、core-data、core-ui、feature-forum、feature-reader、feature-feed、
**composeApp（jvm/desktop variant）**；`:feature-forum` 为 merging host，
`:composeApp` 仅为了可合并而应用 Kover 插件（门禁规则只在 `:feature-forum`）。

| Counter | covered/total | % |
|---|---:|---:|
| LINE | 21784 / 36005 | **60.50%** |
| BRANCH | 7605 / 22605 | **33.64%** |
| INSTRUCTION | 207902 / 366614 | 56.71% |
| METHOD | 4582 / 6824 | 67.15% |
| CLASS | 2233 / 2858 | 78.13% |

不含 composeApp 的对比约 43% 行 / 23% 分支；合并应用模块带来约 +17pt 行 / +10pt 分支。
门禁默认行 **60%**、分支 **33%**（XML 60.50/33.64），可用
`-Pkover.minLineCoverage=NN -Pkover.minBranchCoverage=NN` 覆盖；已用 99 验证会失败。
生成代码/第三方类已排除（SQLDelight、Wire、kmpalette、`*ComposableSingletons*` 等）。
旧/截断的 `.ic` 会静默拉低聚合，重新基线前先 `--rerun-tasks`。

## 9. 仍然存在的缺口

1. **Effects**：15 个 `Channel(Channel.BUFFERED)` 只测单消费者；多 collector/overflow 未测。
   设计上就是单消费者，故不打算改 replay；需要时补边界测试。
2. **Localization**：13 个 VM 向 holder 注入 fake text resolver，真实字符串未逐条断言；
   hash i18n key 仍是 UI 文档中的长期债务。
3. **Visual**：只有 1 个截图 smoke，无 golden/pixel-diff；Android/iOS UI 未测。
4. **Core-ui size**：`widgets/palette/Palette.kt` 744、`ColorCutQuantizer.kt` 494 是 vendored
   AOSP/kmpalette 移植，保持与上游一致，不拆；其余产品文件均 <450。
5. **Kover**：只测 JVM/desktop；Android/iOS 未测量；门禁余量约 0.50pt 行 / 0.64pt 分支。

## 10. 复现

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew \
  :core-domain:jvmTest :core-data:jvmTest :core-ui:jvmTest \
  :feature-forum:jvmTest :feature-reader:jvmTest :feature-feed:jvmTest \
  :composeApp:compileKotlinJvm :composeApp:jvmTest --rerun-tasks

JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew coverageJvmReport :composeApp:compileKotlinJvm
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :composeApp:run --args="--smoke-check"
```

CI `.github/workflows/desktop.yml` 已包含全部七个子测试、coverage gate 和报告上传；
详见 `docs/architecture/coverage-ci.md`。
