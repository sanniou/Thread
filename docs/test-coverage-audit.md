# 测试覆盖审计（2026-12-03，post-refactor）

> 快照：**2026-12-03 01:00 +0800**，工作区基于 `64e02505`（release 0.56），未提交。
> 数字来自源码与 Gradle XML 双重核对；最终全量 JVM 测试
> **216 个测试类 / 1277 个 `@Test` / 0 failures / 0 errors / 0 skipped**。
> Kover 聚合行覆盖 **40.71%**、分支覆盖 **22.49%**（不含 `composeApp`，见 §7）。

## 1. 结论

**不能声称「所有可测试内容都已测试」。**

可以声称：

- 27/27 个 ViewModel 已完成 reducer/holder 拆分，27/27 有 reducer 测试，27/27 至少一个 holder 测试；
- 10/10 个 remote API 接口、127 个 HTTP 方法有 MockEngine 契约测试；
- 115/115 个 UseCase 有直接测试（Theme 6C 批量补齐）；
- 38/42 个 Repository 有直接测试；
- 9 个页面 / 27 个页面级 Compose UI smoke 测试；core-ui W1 atoms/patterns 有 21 个 Compose 测试；
- Kover 已接入并验证门禁会失败：行 ≥35%、分支 ≥18%。

仍然不能声称：

- 27 个 ViewModel adapter 只有 1 个被直接实例化（`AddFeedSourceViewModel`）；其余靠 holder 测试；
- 页面级 UI 只覆盖 9 个页面，Channel/TopicDetail/Post/UserDetail/Trend/TopicHub/ArticleDetail 等仍未覆盖；
- 4/42 Repository 没有直接测试；
- paging/effects/localization 的边界场景没有覆盖；
- 没有 screenshot/golden 测试，没有 Android/iOS UI 测试。

## 2. 总量（Gradle XML）

| 模块 | 测试类 | `@Test` | failures | errors | skipped |
|---|---:|---:|---:|---:|---:|
| core-domain | 36 | 196 | 0 | 0 | 0 |
| core-data | 69 | 221 | 0 | 0 | 0 |
| core-ui | 21 | 79 | 0 | 0 | 0 |
| feature-forum | 44 | 421 | 0 | 0 | 0 |
| feature-reader | 6 | 78 | 0 | 0 | 0 |
| feature-feed | 2 | 27 | 0 | 0 | 0 |
| composeApp | 38 | 255 | 0 | 0 | 0 |
| **合计** | **216** | **1277** | **0** | **0** | **0** |

其中 presentation reducer/holder 测试 **68 个文件 / 713 个测试**；其余为 core-domain/core-data/core-ui、
集成、shell、离线发现、数据库/分页/契约/页面 smoke。

## 3. 与 pre-refactor 基线对比

| 模块 | before `@Test` | after `@Test` | Δ |
|---|---:|---:|---:|
| core-domain | 18 | 196 | +178 |
| core-data | 67 | 221 | +154 |
| core-ui | 7 | 79 | +72 |
| feature-forum | 14 | 421 | +407 |
| feature-reader | 0 | 78 | +78 |
| feature-feed | 0 | 27 | +27 |
| composeApp | 15 | 255 | +240 |
| **合计** | **121** | **1277** | **+1156** |

基础设施：`kotlinx-coroutines-test` 已加入 feature/commonTest 与 composeApp/jvmTest；核心测试用
`runTest` + `backgroundScope` + fake，不使用 MockK/Turbine；Kover 0.9.11 已接入。

## 4. ViewModel 覆盖

- 27/27 有 `*ReducerTest`；
- 27/27 至少一个 `*StateHolderTest` / `*HoldersTest`；
- **1/27** 直接实例化 adapter：`AddFeedSourceViewModel`；
- 其余 26 个 adapter 的行为由 reducer + holder 覆盖；adapter 本身只做构造/委托。

弱覆盖：

- `TopicViewModel` 的 facade 事件路由没有直接测试；
- `SyncSettingsViewModel` 没有单一 facade 测试（4 个 concern holder 已测）；
- `UserDetailViewModel` 的 Back 委托未直接测试；
- 27 个 adapter 的 DI 构造只由编译/组合根保证。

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
- **Repository：38/42 有直接测试**；剩余 4 个：
  `ChannelActionRepository`、`ReferenceRepository`、`UserContentRepository`、
  `DefaultProductActionExecutor` 的仓储边界。

## 7. 页面级 Compose UI

9 个页面 / 27 个 smoke 测试（`composeApp/src/jvmTest/.../feature/...`）：

| 页面 | 测试 |
|---|---:|
| Bookmark | 4 |
| Inbox | 2 |
| History | 2 |
| GlobalSearch | 3 |
| Operations | 4 |
| ActivityCenter | 4 |
| SyncSettings | 3 |
| SocialDetail | 3 |
| Reader | 2 |

core-ui W1 atoms/patterns：5 个测试文件 / 21 个测试。
**未覆盖页面**：Channel、feature-forum Search、TopicDetail、Trend、TopicHub、ArticleDetail、
AddFeedSource、Post、UserDetail、SourceManager、CommandPalette、shell routes。
没有 golden/screenshot 测试。

## 8. Kover 覆盖率

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew coverageJvmReport
```

聚合模块：core-domain、core-data、core-ui、feature-forum、feature-reader、feature-feed；
`:feature-forum` 为 merging host。**不含 composeApp**（consumer 模块，193/255 页面测试未纳入）。

| Counter | covered/total | % |
|---|---:|---:|
| LINE | 12460 / 30608 | **40.71%** |
| BRANCH | 4564 / 20296 | **22.49%** |
| INSTRUCTION | 110369 / 312985 | 35.26% |
| METHOD | 2845 / 5820 | 48.88% |
| CLASS | 1589 / 2366 | 67.16% |

门禁：`koverVerifyJvm`，行 ≥35%、分支 ≥18%；可用
`-Pkover.minLineCoverage=NN -Pkover.minBranchCoverage=NN` 覆盖。已用 `99` 验证会失败。
生成代码/第三方类已排除（SQLDelight、Wire、kmpalette、`*ComposableSingletons*` 等）。

## 9. 仍然存在的缺口

1. **26/27 VM adapter 未直接实例化**：holder 测试覆盖行为，但 adapter 构造/委托边界未锁。
2. **页面 UI**：仅 9 个页面；关键主路径 Channel/TopicDetail/Post/Search/Trend 未 smoke；
   无 screenshot。
3. **4 个 Repository**：见 §6。
4. **Paging/effects/localization**：
   - Feed/Reader/Trend/GlobalSearch 的 `Flow<PagingData>` 是平行属性，只测 flow identity；
   - 15 个 `Channel(Channel.BUFFERED)` effect 没有多 collector/overflow 测试；
   - 13 个 VM 向 holder 注入 fake text resolver，真实本地化字符串未测。
5. **DI seam**：`TopicDetailViewModel` 21 params、`ChannelViewModel` 16、`SyncSettingsViewModel` 13；
   组合根 wiring 缺 contract test。13 个页面在 8A 后用 `localDI()` 取 untagged factory 构造
   带 tag 的 ScreenModel（仅构造，不解析业务依赖）。
6. **Kover 不含 composeApp**，页面测试的覆盖率未纳入聚合。

## 10. 复现

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew \
  :core-domain:jvmTest :core-data:jvmTest :core-ui:jvmTest \
  :feature-forum:jvmTest :feature-reader:jvmTest :feature-feed:jvmTest \
  :composeApp:compileKotlinJvm :composeApp:jvmTest --rerun-tasks

JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew coverageJvmReport
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :composeApp:run --args="--smoke-check"
```
