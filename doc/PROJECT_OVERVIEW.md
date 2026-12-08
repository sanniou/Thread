# Thread 项目概况（重构前基线）

> **⚠️ 本文是 0.56.0 的历史基线，模块表与规模数字均已失效。**
> `feature-forum` / `feature-reader` / `feature-feed` 三个模块已在 `fe11944f` 删除，
> 当前仓库实况见 [`docs/architecture/project-state.md`](../docs/architecture/project-state.md)。

> 基线：`main` @ `64e02505`，版本 `0.56.0`（2026-07-23 最后一个提交）
> 盘点方式：只读代码审阅 + 实际构建/测试/启动探针（2026-12-02 本机）
> 目的：在决定「推翻重构」的范围之前，把现状、资产与债务一次说清。

---

## 1. 产品是什么

Thread 是一个 **Kotlin Multiplatform 的通用信息流聚合客户端**，把三类碎片收进同一个本地优先工作区：

| 模块 | 内容 | 当前来源 |
| --- | --- | --- |
| Forum | 板块 → 主题 → 楼层/楼中楼 | 贴吧、NMB（X 岛）、Discourse 多实例 |
| Reader | 订阅长文 / 沉浸阅读 | RSS、Atom、JSON Feed、HTML 解析 |
| Feed | 跨来源统一时间线 | 论坛主题 + Reader 文章 + ActivityPub/Mastodon 动态 |

辅助面：搜索、收藏、历史、通知收件箱、活动中心、来源健康/运维、WebDAV 备份、用户数据导入导出、命令面板。
产品口径是 **Desktop-first**（Android/iOS 壳存在，但只有 Desktop 在持续验证）。

---

## 2. 仓库与规模

- Git：485 个提交，2 个作者身份（同一人），最后一个提交在 2026-07-23；打过的 tag 只到 `v0.37.0`（5 个）。
- 跟踪文件 2,163 个，其中 **1,053 个是 `TiebaLite-4.0-dev/` 参考工程**（占跟踪文件 49%，工作区 9.1 MB），不参与构建。
- 主代码 661 个 `.kt`，**61,581 行**；测试 47 个文件 / **84 个用例**。

| 模块 | commonMain 行数 | 职责 |
| --- | ---: | --- |
| `core-data` | 20,863 | Source 实现、Repository、SQLDelight、Ktorfit、解析器、同步 |
| `feature-forum` | 13,364 | 论坛 UI / ViewModel / 组件 |
| `core-ui` | 7,156 | 设计系统、自适应壳、通用组件 |
| `composeApp` | 6,117 | 组合根、导航、桌面入口、辅助页面（搜索/收藏/收件箱/设置…） |
| `core-domain` | 4,776 | 模型、Repository 契约、79 个 UseCase、能力契约 |
| `feature-reader` | 2,641 | Reader UI / ViewModel |
| `feature-feed` | 1,131 | 统一时间线 UI / ViewModel |
| `core-network` | ~700 | Ktor/Ktorfit/Wire/Cloudflare/Cookie 基础设施 |
| `core-common` | ~300 | 时间、MD5、UUID、Dispatcher 等 |
| `androidApp` / `iosApp` | 23 行 Kotlin + Swift 壳 | 平台入口 |

其他体量：24 个 `*Page.kt`、26 个 ViewModel、319 个 `@Composable`、40 个 Repository 契约、302 个 `.proto`、25 个 `.sq` 文件（33 张表、6 个迁移）。

---

## 3. 架构与依赖方向

```text
androidApp / iosApp
        │
        ▼
    composeApp ───────────► feature-forum / feature-reader / feature-feed
        │                          │
        │                          ▼
        └──────────────► core-ui ──► core-domain ◄── core-data ──► core-network
                                                   │
                                                   └──► core-common
```

模块依赖方向本身是干净的：feature 只依赖 `core-ui` + `core-domain`；`core-domain` 几乎不引用基础设施（唯一例外是 `core-domain/.../di/Di.kt` 里的 Kodein）；数据层实现领域接口。

### 关键抽象

- `Source`（`core-domain/.../repository/Source.kt`）：17 个成员的论坛源大接口（频道、主题、评论、图片流、Feed、登录策略…）。
- 能力拆分：`ConnectorRegistry.kt` 里 9 个按能力拆分的接口 —— `ForumSearchConnector`、`UserContentConnector`、`SubCommentConnector`、`ReactionConnector`、`UserRelationConnector`、`PostingConnector`、`LoginConnector` 等。
- 运行目录：`SourceCatalog` + `RuntimeSourceRegistration`，在组合根强制校验「声明能力 ↔ Connector 一一对应」（`core-data/.../source/runtime/RuntimeSourceRegistration.kt`）。
- 可靠性：`RefreshCoordinator`（串行化 + 重试 + 诊断）、`CachePolicyProvider`（新鲜度 + 失败回退旧缓存）、`RefreshFailureKind` 统一错误语义。
- 数据栈：SQLDelight 2.4.1（异步 Schema）+ AndroidX Paging 3.5.3 + 自研 `GenericRemoteMediator`/`RemoteKeyStrategy`；网络是 Ktor 3.6.2 + Ktorfit 2.7.5 + Wire 7.2.2 protobuf；Desktop 的 WebView 用 JCEF（Cloudflare/登录挑战）。

### 数据流（论坛一条链）

`ViewModel` → UseCase → `TopicRepository`/`ChannelRepository` → `Source`（网络 + 直接写库）→ `SourceCache`/SQLDelight → `PagingSource` 回读 UI。

实际代码里 Source 同时做三件事：请求远端、映射 DTO、直接写 SQLDelight（`data/source` 下 113 处 `db.`/`database.` 调用，`NmbSource.kt` 单文件 46 处）。Repository 再包一层事务/分页。

---

## 4. 功能面（已交付的主路径）

- 论坛：频道列表/关注、主题列表与详情、只看楼主、倒序、跳页、楼中楼分页与预览、点赞/点踩、收藏、发主题/回复（含图传）、吧内搜帖、搜吧/搜人、签到、吧规、资料编辑与头像上传、关注用户、屏蔽词/用户。
- Reader：RSS/Atom/JSON/HTML 订阅、自动刷新、OPML/JSON 导入导出、阅读状态与收藏。
- Feed：跨来源时间线、来源筛选、部分失败隔离、刷新报告、Social（ActivityPub）详情与互动。
- 辅助：全局搜索（含离线索引）、收藏批量操作、历史、收件箱（回复/艾特/赞）、活动中心、来源健康、WebDAV 备份、用户数据包导入导出、命令面板、深链/分享/通知。
- 参考对照：`docs/tieba-coverage-matrix.md` 声称 TiebaLite 主要用户动作已对齐，删帖/吧务 deferred。

---

## 5. 实际验证结果（本机，2026-12-02）

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 桌面编译 + 三模块测试 | `:core-domain:jvmTest :core-data:jvmTest :composeApp:jvmTest :composeApp:compileKotlinJvm` | **BUILD SUCCESSFUL**（依赖升级后增量 29s；升级首轮含下载/全量编译约 7m） |
| Domain 测试 | `:core-domain:jvmTest --rerun` | 18 通过，0 失败 |
| Data 测试 | `:core-data:jvmTest --rerun` | 52 通过，0 失败 |
| Core-UI 测试 | `:core-ui:jvmTest` | 7 通过，0 失败（**CI 未包含**） |
| ComposeApp 测试 | `:composeApp:jvmTest` | 7 通过，0 失败 |
| 桌面离线启动探针 | 已构建的 0.56 release 镜像 `--smoke-check` | `Thread Desktop offline startup probe passed: discourse, nmb, tieba` |
| 当前代码 release 打包 | `:composeApp:createReleaseDistributable` | **BUILD SUCCESSFUL**，3m10s（含 ProGuard，Gradle 9.9.3 / Compose 1.13.0）；单 JAR 120.1 MB |
| 新构建镜像启动探针 | 新 release 镜像 `--smoke-check` | `Thread Desktop offline startup probe passed: discourse, nmb, tieba` |

必须用 JDK 21 构建（仓库 `.java-version=21`，CI 固定 21）；本机默认 `java` 是 1.8。

验证覆盖的盲区：
- Android / iOS 没有任何 CI 或本机验证；平台壳只是存在。
- 47 个测试文件只覆盖 domain/data 的少量不变量与组合根 smoke；**没有任何 feature/ViewModel/UI 测试**。
- `core-ui` 的 7 个测试不在 `.github/workflows/desktop.yml` 的门禁里。

---

## 6. 结构性问题（按重构影响排序）

### P0-1 DI 是运行时字符串/位置拼接

- `core-data/src/commonMain/kotlin/ai/saniou/thread/data/di/Di.kt`：709 行，242 处无类型 `instance()`。
- 典型 ViewModel 构造：`ChannelViewModel` 16 个依赖、`TopicDetailViewModel` 15 个、`SyncSettingsViewModel` 13 个。
- feature 页面里还有 145 处 `localDI`/`di.instance` 直接取依赖。
- 后果：参数换序/新增依赖不会被编译器发现；预览、单测、模块替换都很困难。

### P0-2 Source 层职责合成 god class

- `NmbSource.kt` 742 行、`TiebaMapper.kt` 816 行、`DiscourseSource.kt` 520 行；Source 同时负责 HTTP、DTO→Domain、写库、分页。
- `data/source` 下 113 处数据库调用；`TiebaMapper` 同时映射 8 种贴吧响应。
- 后果：换一个来源要复制整套「网络 + 缓存 + 分页」逻辑，测试只能整链跑。

### P0-3 自研分页/缓存引擎复杂且脆弱

- `GenericRemoteMediator` + `RemoteKeyStrategy` + `receiveDate`/`receiveOrder` + `viewMode`/`page` 字符串键（`core-data/.../paging/`、`Comment.sq` 的 `CommentListing`）。
- 0.56 的修复记录（楼中楼污染主分页、跳页游标、`total_page` 假无限页）说明边界条件仍在持续暴露。
- 每个 Repository（Topic/Reader/Feed/Subscription/Trend…）重复类似事务与游标代码。

### P0-4 UI 单体化

- 24 个页面，其中 10 个超过 500 行，最大的是：`ReaderPage.kt` 895、`TopicDetailPage.kt` 858、`SyncSettingsPage.kt` 851、`PostPage.kt` 729、`UnifiedFeedPage.kt` 634。
- `App.kt` 660 行：DI 装配、深链、通知、活动命令、确认弹窗、导航壳全部塞在一个 Composable。
- 状态表达两套并存：`UiStateWrapper` 与各页面自定义 state；527 处 i18n 使用 `s_0e055beabc` 这类哈希 key（另有 339 处语义 key），模板字符串（"Some title"）仍在资源文件里。

### P1-1 领域层过度分层

- 79 个 UseCase，其中约 35 个是纯转发（`GetTagsUseCase`、`IsBookmarkedUseCase` 等一行调用 Repository）。
- `Topic` 与 `TopicMetadata` 字段高度重叠；`Comment` 混入楼层、PO、作者等级、楼中楼预览等来源细节；`SourceCapabilities` 放在领域模型里供 UI 降级。
- 40 个 Repository 契约，部分只有 1–2 个方法。

### P1-2 测试与门禁不足

- 84 个用例对 61.5K 行主代码；没有 feature 层测试，没有截图/交互测试，没有 lint/format 门禁。
- CI 只有 Desktop 一条流水线，且只跑 3 个测试任务 + 编译 + 打包；`core-ui` 测试漏掉。
- 发布 tag 只到 0.37，后期版本没有可追溯标记。

### P1-3 仓库卫生与资产混杂

- `TiebaLite-4.0-dev/` 1,053 个文件直接进 Git；`core-data/proto` 302 个 proto 使用 `com.huanchengfly.tieba.post` 包名，是复制品。
- `core-ui/.../widgets/palette/` 是整份 vendored 调色板库（约 2,000 行）。
- 模板残留：`composeApp/.../Greeting.kt`、`core-common/src/jsMain/kotlin/org/example/project/Platform.js.kt`；js/wasm target 被注释但目录还在。
- `DriverFactory.kt` 里数据库文件名仍是 `nmb.db`，常量拼写 `DATABADE_FILE_NAME`；`main.kt` 的生产入口里带着 `--smoke-check` 探针实现。
- `Di.kt:252` 硬编码 Discourse 开发 API key（文档声明为测试数据，但仍是秘密入库）。

### P1-4 平台与发布故事不完整

- Desktop 是事实上的唯一平台，但 Android 壳（2 个 Kotlin 文件）与 iOS 壳仍占着模块和 target；无任何平台验证。
- release 是 121 MB 单 JAR（打包 JCEF WebView），ProGuard 阶段在本机超过 10 分钟，发布反馈环很慢。

---

## 7. 应该保留的资产

推翻重构不等于把一切归零。以下部分是重写成本最高、也已被验证可用的资产：

1. **协议适配知识**：贴吧 protobuf/签名/TBS、NMB API、Discourse API、RSS/Atom/JSON/HTML 解析、ActivityPub REST、Cloudflare/Cookie 处理。
2. **能力模型**：`SourceCapabilities` + Connector 拆分 + `RuntimeSourceRegistration` 的一致性门禁；生产代码里确实没有 `sourceId == "tieba"` 这类分支。
3. **缓存语义**：新鲜度策略、失败回退旧缓存、刷新串行化与失败分类（`CachePolicyProvider`、`RefreshCoordinator`、`FailureClassifier`）。
4. **数据库 schema 与迁移知识**：33 张表、6 个迁移、分页缓存不变量。
5. **产品信息架构与文档**：`doc/ARCHITECTURE.md`、`doc/ADAPTIVE_UI.md`、`docs/tieba-coverage-matrix.md`、CHANGELOG 里的产品决策。

---

## 8. 重构判断

### 不建议「从零重写」

理由：协议层（尤其贴吧）承载了大量非公开行为与账号/风控边角；重写会把这些坑重踩一遍，且当前 61.5K 行里相当一部分是可用产品逻辑。从零开始的收益主要是「代码好看」，代价是数月功能回退与回归风险。

### 建议「保留协议层，重写应用层」

按影响面从大到小：

1. **依赖注入与组合根**：编译期安全的 DI（手写 `AppContainer` 或 kotlin-inject），删除 242 处无类型 `instance()`；ViewModel 依赖改为按 feature 聚合的 Facade，避免 15+ 参数。
2. **数据流水线**：`RemoteApi` → 纯 `Mapper` → `Repository(缓存 + 分页)` 三段式；Source 不再碰数据库；用一套经过测试的分页/缓存引擎替换 `GenericRemoteMediator` 的字符串键与批次时间语义（或在收益不足的页面直接退化为简单游标列表）。
3. **领域瘦身**：删除纯转发 UseCase；合并 `Topic`/`TopicMetadata`；把 UI 能力投影移出领域模型。
4. **UI 壳与页面**：重写 `App.kt` 为薄组合根；每个页面一个 StateHolder + 显式契约；拆分 600–900 行页面；页面不再直接取 DI。
5. **资源与仓库治理**：语义化 i18n key、清理模板/重复库/参考工程、修复命名、秘密外置。
6. **门禁**：所有模块测试、ViewModel 测试、lint/format、桌面截图 smoke、发布包体积/耗時预算；每次发布打 tag。

### 建议的第一阶段（可独立验收）

- 冻结功能，录制现有主路径的 HTTP fixture + 数据库种子，作为重写回归基线。
- 新 DI + 新组合根 + 一个新数据链路（建议从 Topic 详情/评论开始）跑通，旧链路并行存在。
- 用「主题详情 + 楼中楼」一条路径证明：编译期依赖、可单测、缓存/翻页边界与现网一致。
- 通过后再按页面迁移，避免大爆炸式替换。

---

## 9. 一句话结论

产品方向、协议适配和能力抽象是资产；**DI、Source 职责、分页引擎、UI 单体与测试门禁是债务**。最优路径不是从零重写，而是保留协议层与领域契约，按「组合根 → 数据链路 → 页面」的顺序重写应用层。
