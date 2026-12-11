# Thread 项目实况（推翻重构前的盘点）

> 2026-12 更新：v3 试点已改名为 `thread/ui` 与 `coreui/design`，桌面/Android/iOS 统一走 `ThreadApp`；`v3/` 代码已删除。v2 的 `ThreadV2App` 入口已移除，`v2/**` 已整体并入 `feature/**` 并去掉 `V2` 后缀（`d2d8610e`），仓库里不再有 `v2/` 目录。本文的 v2/v3 分栏是当时的快照，不再是当前结构。


> 全部数字都是本机实测：`2026-12-08`，`main` @ `c5cc8788`，JDK 21。
> 与 `doc/PROJECT_OVERVIEW.md`（0.56.0 重构前基线）冲突时，以本文为准 —— 那份文件描述的
> `feature-forum / feature-reader / feature-feed` 三模块架构已经不存在了。

---

## 1. 一句话现状

一个已经完成两轮重构的 KMP 桌面优先客户端：**协议层和数据层是资产，`ui/`（`ThreadApp`）是唯一在用的界面；
`v2/` 已经并入 `feature/` 并去掉了版本后缀，不再单独存在**。仓库里还躺着
一份 9 MB 的 GPLv3 参考工程，以及 23 份描述已删除模块的旧文档。

---

## 2. 规模（实测）

| 项 | 值 |
|---|---|
| Git | 637 commits，**153 个未推送**，tag 只到 `v0.37.0`，`gradle.properties` 版本 `0.56.0` |
| 跟踪文件 | 3,491，其中 **1,053 个是 `TiebaLite-4.0-dev/`**（GPLv3 参考工程，9.1 MB，不在 `settings.gradle.kts` 里） |
| 第一方 Kotlin | **192,871 行**，其中测试 **122,888 行**（64%） |
| Gradle 模块 | 7 个：`composeApp`、`androidApp`、`core-{common,domain,data,network,ui}` |
| 工具链 | Kotlin 2.4.21 / AGP 9.5.3 / Compose MP 1.13.0 / Gradle 9.9.3 / SQLDelight 2.4.1 |

按模块（不含测试）：

| 模块 | 文件 | 行数 | 测试文件 / 行数 |
|---|---:|---:|---:|
| `core-common` | 23 | 360 | 0 / 0 |
| `core-domain` | 222 | 10,820 | 40 / 5,700 |
| `core-data` | 292 | 38,869 | 161 / 31,968 |
| `core-network` | 51 | 3,792 | 16 / 2,410 |
| `core-ui` | 92 | 14,192 | 37 / 4,935 |
| `composeApp` | 624 | 124,838 | 343 / 77,875 |
| `androidApp` | 2 | 25 | 0 / 0 |

`composeApp` 的平台切分：`commonMain` 579 文件 / 122,086 行，`jvmMain` 23 / 2,253，
`androidMain` 9 / 235，`iosMain` 10 / 224 —— 平台代码只有 3%，其余全在 common。

---

## 3. 界面现状：三个 UI 并存，两个是活的

| 栈 | 位置 | 规模 | 入口 | 状态 |
|---|---|---|---|---|
| v1（已删） | `feature-forum/reader/feed` | 72,234 行 | — | `fe11944f` 删除 |
| **`ui`（产品）** | `composeApp/.../ui/` + `core-ui/.../design/` | 迁移中 | `ThreadApp`；桌面/Android/iOS/wasm 的唯一入口 | 唯一在用的界面 |
| **v2（已并入）** | 原 `composeApp/.../v2/` + `core-ui/.../v2/` | 见下方快照 | — | 已迁入 `feature/**`（`d2d8610e`），目录已不存在 |
| v3（已删） | `composeApp/.../v3/` + `core-ui/.../v3/` | — | — | 试点已删除 |

v2 快照（2026-12-08）：37 个子目录、25 个 `*PageV2.kt`、28 个 `*StoreV2.kt`、
46 个 `*Sheet*V2.kt`、62 个 `*ReducerV2.kt`、48 个 `*DependenciesV2.kt`、33 条路由常量。
最大文件：`v2/wiring/DomainThreadDependenciesV2.kt` 1,583 行、`v2/profile/ProfilePageV2.kt` 1,385 行、
`v2/channels/ChannelPageV2.kt` 969 行、`v2/thread/ThreadStoreV2.kt` 899 行。

v3 覆盖度的硬事实（快照，代码已删除）：`v3/app/ThreadV3Pilot.kt` 只有两个分支落到真实页面，
其余 5 个目的地（首页 / 书架 / 消息 / 聊天 / 设置）渲染 `V3Empty("还没迁移到 v3")`；
v3 阅读器**正文是纯文本**（没有 `BodyMarkupV2` / `ThreadRichBodyV2`），
楼中楼、reactions、voting、boosts、采纳答案、楼层 `⋯` 菜单在 v3 里一次都没出现（0 处引用）。

---

## 4. 数据层（真正的资产）

- 来源实现：`core-data/.../source/{tieba,discourse,nmb}`，`TiebaSource` 700 行、
  `DiscourseSource` 918 行、`NmbSource` 1,047 行；`TiebaMapper` 924 行。
  另有 `social`（ActivityPub）、`store`（LD 士多）、`runtime`（运行时注册）。
- 能力模型：`core-domain/.../source/ConnectorRegistry.kt` 980 行 / 185 个 connector 方法，
  `SourceCapabilities` 78 个 `supports*` 开关；`RuntimeSourceRegistration` 强制「声明能力 ↔ connector」一致。
- 数据库：27 个 `.sq`、**35 张表**、迁移 `1..10.sqm`（schema v11）。
- 网络：`core-network` 51 文件，DoH/ECH 探测、CDN 策略、代理、请求调度、重定向守卫、
  第三方同意门（`ThirdPartyConsentGate`）、200 条脱敏请求日志。

---

## 5. 验证状态（本轮实测）

| 检查 | 结果 |
|---|---|
| `:core-domain:jvmTest` | 293 tests / 0 failures |
| `:core-data:jvmTest` | 867 / 0 |
| `:core-network:jvmTest` | 117 / 0 |
| `:core-ui:jvmTest` | 248 / 0 |
| `:composeApp:jvmTest` | 2,706 / 0 |
| **合计** | **4,231 tests / 0 failures** |
| 桌面离线探针 | `Thread Desktop offline startup probe passed: discourse, nmb, tieba` |
| v3 截图 | 6 张 PNG 落在 `composeApp/build/reports/v3-pilot/`（断言只看「非纯色」，不是 golden） |

⚠️ `docs/reference/absorption-status.md:9` 写着「full JVM suite 5067 tests green」，实测 4,231 —— 该数字已失真。

---

## 6. 债务清单（按对「推翻重构」的影响排序）

### 6.1 三套并行的界面资产
`core-ui/v2`（ThreadThemeV2 + 26 primitives + 12 patterns）与 `core-ui/v3`（ThreadV3Theme + 14 primitives）
**同时存在且各有一套 Button / Chip / Toast / Avatar**。v3 不是 v2 的替代品，是第三套。
任何一次「重做 UI」的决定，必须先决定 v2 是被替换还是被合并。

### 6.2 v3 只做了骨架，产品语义全缺
v3 阅读器缺：富文本正文、楼中楼、reactions/voting/boosts/采纳、楼层菜单（编辑/删除/举报/屏蔽）、
搜索、图片查看器、composer 的全部高级态。等于 v2 的 39 个模块里只搬了 2 个。

### 6.3 依赖注入仍是运行时字符串
Kodein，`core-data/.../di/Di.kt` 889 行，151 处无类型 `instance()` + 45 处 `instance<T>()`；组合根
`composeApp/.../AppGraph.kt:18 createAppDi()`。这是 0.56 时代就点名的 P0，两轮重构后没变。

### 6.4 死依赖与死代码
- `core-ui/build.gradle.kts:66-67` 把 `libs.navigation.compose` **重复声明两次**，全仓 0 处 import。
- `coil3` / `reorderable` / `material3.adaptive` / `room` 在 `libs.versions.toml` 里声明，0 处 import。
- Paging3 在 `core-data`(72) / `core-domain`(28) / `composeApp`(30) 有引用，但 **v2 UI 一处都没有** ——
  v2 走的是自研 opaque `PageToken` + keyset SQL；Paging3 只剩数据层残迹。
- `core-common/.../rememberParameterizedScreenModel.kt`：0 处调用（上一轮重构的遗留 helper）。
- README 的技术栈仍写「Voyager 跨平台导航」，实际 v2 不用 Voyager（仅 4 处 import，全在这个 helper 里）。
- 本地空目录（git 不跟踪）：`source/nga`、`source/acfun`、`sync/local`、`domain/usecase/misc`、
  `composeApp/.../platform`、`feature/cellularautomaton`。

### 6.5 文档与仓库卫生
- 24 个 md 仍在引用已删除的 `feature-forum/reader/feed`；`doc/{ARCHITECTURE,UI_ARCHITECTURE,PROJECT_OVERVIEW}.md`
  全部描述旧架构（分别 6 / 2 / 4 处）。
- `TiebaLite-4.0-dev/`：1,053 文件、9.1 MB GPLv3 源码进 git，占跟踪文件 30%。
- 设计板基准图只在 **被 ignore 的** `build/design-ref/`（3.5 MB）—— 一次 clean 就没了，
  `docs/design/thread-3.0-board-reference.md` 是它唯一可重建的记录。
- CI（`.github/workflows/desktop.yml`）跑 4 个 jvmTest + coverage + release 镜像 + deb，
  **漏掉 `:core-network:jvmTest`（117 个测试）**；无 lint / format 门禁。
- 覆盖门槛 60% 行 / 33% 分支（`core-data/build.gradle.kts:115-116`）。

---

## 7. 如果要「全盘推翻」，可保留 / 可删除的分界

**必须保留（重写成本最高，且已被真实 payload 验证过）**
1. `core-data/.../source/{tieba,discourse,nmb}` + `core-network`：贴吧 protobuf/签名/TBS、
   Discourse 164 端点、NMB 19 条/页与 sentinel、DoH/CDN/重定向/同意门。
2. `core-domain` 的能力模型：`ConnectorRegistry` + `SourceCapabilities` + 一致性门禁。
3. SQLDelight schema（35 表 / 10 个迁移）与 opaque `PageToken` 契约（`docs/architecture/paging-contract.md`）。
4. 4,231 个测试——尤其 `core-data` 的 867 个，它们是协议层的唯一回归网。

**可以直接删**
- `core-ui/v2` **或** `core-ui/v3` 其中一套（保留两套等于永远双写）。
- `TiebaLite-4.0-dev/`（改为 submodule 或完全移出仓库）。
- 全部描述旧架构的 md、死依赖声明、空目录、`rememberParameterizedScreenModel`。

**必须先决策，否则重写会再来一次**
1. ~~v3 是「最终 UI」还是「又一个试点」？~~ 已定：v3 试点废弃，`ui/`（`ThreadApp`）是最终 UI；v2 的模块按 slice 迁移或丢弃。
2. DI 换不换成编译期安全（kotlin-inject / 手写 container）？这是 0.56 至今唯一没动过的 P0。
3. Paging3 是否彻底移除（数据层 100 处引用），只留自研 token 分页。
4. 移动端（Android/iOS）是否继续保留在仓库与 CI 里 —— 目前 3% 平台代码、0 验证。

---

## 8. 与旧文档的关系

- `doc/PROJECT_OVERVIEW.md`：0.56.0 重构前基线，**仅作历史**，模块表已失效。
- `docs/reference/absorption-status.md`：功能吸收台账（最新、最细），但测试数字与 `legacy-ui` 描述已过期。
- `docs/design/thread-3.0-{ui-contract,board-reference}.md`：已废弃的 v3 试点的版式依据，仅作历史。
- 本文：仓库实况，改动后请同步更新第 2、5 节。