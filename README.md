# Thread - 通用信息流聚合平台

`Thread` 是一个基于 Kotlin Multiplatform 构建的通用信息流平台。
我们的愿景是将互联网上碎片化的信息（如论坛讨论、社交动态、深度文章）抽象为标准化的数据流，通过统一、现代且高效的界面呈现给用户。

## ✨ 核心特性 (Core Features)

我们不再为每个来源（Source）构建独立的 App 或模块，而是提供三个高度抽象的通用业务模块：

1.  **通用论坛 (Forum)**:
    -   专为“板块-帖子-回复”结构设计。
    -   当前运行目录支持 **Tieba (贴吧)**、**NMB/X 岛** 与 **Discourse**；实验性来源只有形成可用闭环后才会开放。
    -   Discourse 支持在来源管理中新增多个独立实例、启停、编辑和删除。
    -   统一的楼层浏览体验、缓存策略与按能力交互。

2.  **通用信息流 (Feed)**:
    -   将论坛主题、Reader 文章与 Social 动态统一为按时间排序的跨来源时间线。
    -   支持来源筛选、并行分页、部分来源失败隔离和统一刷新反馈。
    -   生产 Social Connector 已接入 ActivityPub/Mastodon 兼容时间线；新平台只加 Connector，不改 UI 分支。

3.  **通用阅读器 (Reader)**:
    -   专为“内容订阅/沉浸式阅读”设计，侧重长文章与排版体验。
    -   支持 **RSS/Atom**, **固定链接 (URL 解析)**, **JSON 订阅源**, **HTML 解析**。
    -   支持按订阅源间隔自动刷新，以及 JSON/OPML 双向导入导出。
    -   提供纯净的阅读模式 (Readability)。

## 🏛️ 架构 (Architecture)

项目以 **Clean Architecture**（整洁架构）与 **MVI**（Model-View-Intent）为目标，优先复用 `commonMain`；只有系统入口、数据库驱动、文件目录等确实依赖平台能力的代码才放入平台 source set。

### 1. 模块化设计

只有 7 个 Gradle 模块（`feature-forum` / `feature-reader` / `feature-feed` 已随 v1 界面删除）：

-   **`androidApp`**: Android 应用壳，只负责 `Application`、`Activity` 和平台初始化。
-   **`composeApp`**: 跨平台组合根 + 全部界面。产品界面在 `ui/`（`ThreadApp`），状态与接线在 `feature/`（含 `feature/wiring/`）；`v2/` 版本后缀与旧入口均已移除，没有 `--legacy-ui` 开关。
-   **`core-domain`**: **核心大脑**。定义通用模型、能力契约（`ConnectorRegistry` + `SourceCapabilities`）和 Repository 接口，不引用 Ktor、SQLDelight 或具体数据源 DTO。
-   **`core-data`**: **数据引擎**。Source 实现（贴吧 / NMB / Discourse / Social）、Repository、SQLDelight（35 表 / schema v11）。
-   **`core-network`**: 通用网络基础设施：DoH、CDN 策略、代理、请求调度、重定向守卫、第三方同意门。
-   **`core-ui`**: **设计系统**：`coreui/design`（产品 token 与 primitives）与 `coreui/components`（content / media / patterns / theme，仍在收敛中）；不再有版本后缀目录。
-   **`core-common`**: 时间、MD5、UUID、Dispatcher 等最小工具。

界面与迁移现状见 [`docs/design/ui-quality-audit.md`](docs/design/ui-quality-audit.md) 与 [`docs/design/design-gap-audit.md`](docs/design/design-gap-audit.md)。

### 2. 技术栈

-   **Kotlin Multiplatform**: 共享逻辑的核心。
-   **Compose Multiplatform**: 声明式 UI 框架。
-   **Kodein**: 依赖注入（运行时，仍是已知债务）。
-   **Ktorfit / Ktor 3.6.2 + Wire 7.2.2**: REST 与 protobuf 网络。
-   **SQLDelight 2.4.1**: Android/iOS/Desktop 共用数据库（schema v11，10 个迁移）。
-   **分页**: 自研 opaque `PageToken` + keyset SQL，契约见 `docs/architecture/paging-contract.md`；AndroidX Paging 3 只在数据层有残留引用，UI 不再使用。

## 💻 开发指南 (Development Guide)

### 添加新的数据源 (Source)
添加一个新源不需要创建新的 UI 模块，也不需要修改 Domain 枚举：

1.  **数据层 (`core-data`)**:
    -   实现通用 `Source`，并按真实能力选择实现 Search、UserContent、Posting、Login、SubComment、Reaction Connector。
    -   将远程 DTO 映射为 Domain 层的 `Topic`、`Comment`、`Channel`。
    -   用户可创建多实例的来源再提供 `RuntimeSourceFactory`；固定来源直接提供 `RuntimeSourceRegistration`。
2.  **注册**:
    -   在组合根把固定来源或 factory 注册进 `SourceCatalog`；Repository 始终从实时目录查询，不保存 Source 快照。
3.  **UI**:
    -   界面 (`composeApp/src/**/ui/**`) 观察运行目录并按 `SourceCapabilities` 自动展示和降级。
4.  **合约门禁**:
    -   `RuntimeSourceRegistration` 会强制校验能力声明和 Connector 一一对应；虚假能力或隐藏 Connector 会在组合根创建时立即失败。
    -   Desktop 组合测试必须解析 NMB、Tieba、Discourse 的真实运行注册，新增来源不能只提交空实现或样例入口。

## 📈 当前状态 (Status)

-   唯一产品界面为 `composeApp/.../ui`（`ThreadApp`，桌面/Android/iOS 共用），设计系统为
    `core-ui/.../coreui/design`；状态与接线在 `composeApp/.../feature/`。
-   三来源论坛（Tieba / NMB / Discourse）与 Reader / Feed / Social / 设置 / 书架 / 消息中心 /
    发帖与阅读器均已接入真实数据；旧 UI 层与旧入口已移除。
-   验证、迁移与差异清单位于 [`docs/design/ui-quality-audit.md`](docs/design/ui-quality-audit.md)、
    [`docs/design/design-gap-audit.md`](docs/design/design-gap-audit.md)，
    能力基线位于 [`docs/reference/feature-matrix.md`](docs/reference/feature-matrix.md)。

## 🚀 构建与运行

1.  **环境**: JDK 21；仓库通过 `.java-version` 与 CI 固定版本。
2.  **当前验证**: `./gradlew :core-domain:jvmTest :core-data:jvmTest :core-network:jvmTest :core-ui:jvmTest :composeApp:jvmTest`；
    Ubuntu CI 额外执行 release 镜像 smoke 与 `:composeApp:packageReleaseDeb`。
3.  **运行**:
    -   Android: Run `androidApp`.
    -   Desktop: `./gradlew :composeApp:run`
    -   Desktop 启动自检: `./gradlew :composeApp:run --args="--smoke-check"`

当前阶段采用 Desktop-first：先完成 common 架构和业务闭环，再按平台实现的实际价值补充 Android/iOS 验证。

界面契约见 [`docs/design/thread-3.0-ui-contract.md`](docs/design/thread-3.0-ui-contract.md) 与
[`docs/design/thread-3.0-board-reference.md`](docs/design/thread-3.0-board-reference.md)；
分页契约见 [`docs/architecture/paging-contract.md`](docs/architecture/paging-contract.md)。

## 📚 参考资料 (References)

### 本地参考实现（只读）

三个真实客户端实现放在仓库旁，用于核对接口形状、状态机与交互语法；只读、不复制代码或资源（TiebaLite / CFluxDo 为 GPLv3）：

| 项目 | 本地路径 | 主要用途 |
|---|---|---|
| TiebaLite 4.0 | `TiebaLite-4.0-dev/`（在本仓库内） | 贴吧 protobuf / web / JSON 接口、发帖字段、楼中楼、投票载荷 |
| lightdao | `../lightdao/` | NMB（A 岛）接口、multipart 发帖、分页终止、订阅语义 |
| CFluxDo | `../CFluxDo/` | Discourse 插件（boost / post-voting / solved / chat AI / 嵌套树）、网络与网关设计、桌面交互语法 |

先读 `docs/reference/` 下的清单与审计（`*-inventory.md`、`api-audit-*.md`、`feature-matrix.md`），再按需打开具体源文件核对；矩阵与账本写在固定 commit 上，引用前先对当前代码复核。规则见 `AGENTS.md` §Reference sources。

### 外部文档

-   [X 岛匿名版 API 文档](https://github.com/TransparentLC/xdcmd/wiki/%E8%87%AA%E5%B7%B1%E6%95%B4%E7%90%86%E7%9A%84-X-%E5%B2%9B%E5%8C%BF%E5%90%8D%E7%89%88-API-%E6%96%87%E6%A1%A3)
-   [Material Design 3 - Adaptive Design](https://m3.material.io/foundations/adaptive-design)
-   [Compose Multiplatform Adaptive Navigation](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation)
- https://github.com/lumina37/aiotieba 。 https://github.com/HuanCheng65/TiebaLite
- discourse api :https://docs.discourse.org/
- https://github.com/goplayegg/AcfunQml/blob/d63d5fc2b4e570235f0dc5d92a4b8f65f08997f0/src/ui/global/AcService.qml#L568
