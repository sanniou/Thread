# Tieba → Thread 覆盖评估（非管理面）

评估日期：2026-12-02  
对照基准：`TiebaLite-4.0-dev`（GPLv3，只读参考）与 `ITiebaApi` 端点契约  
Thread 基线：本 pass 之前的 `0.57+` 工作树（下称「评估前」）

## 0. 方法与图例

- **API**：`core-data` 的 remote 接口是否已有对应端点（`Official` / `OfficialProtobuf` / `Mini` / `New` / `Web` / `AppHybrid`）。
- **Connector**：是否通过 `SourceCapabilities` + Connector 暴露给业务层（禁止 UI 直接判断 `sourceId == "tieba"`）。
- **UI**：是否有可达的产品主路径（不是像素级复刻）。
- **测试**：`core-data:jvmTest` / `feature-forum:jvmTest` / `composeApp:jvmTest` 中的映射、状态或装配合同测试。
- 百分比 = 该模块**非管理业务动作**的完成度（API + 接线 + 主路径 + 测试），不是代码行数占比。
- 状态：`done` | `partial` | `API only` | `missing` | `n/a` | `deferred`

## 1. 结论摘要

| 指标 | 评估前 | 本 pass 后 |
|---|---|---|
| 非管理业务动作覆盖（按动作计） | **约 90%**（38/42） | **约 97%**（41/42） |
| 本 pass 新接入 UI 的端点族 | — | **+4**（searchSug / getforumdetail+getLevelInfo / topicDetail / checkjubao） |
| 新增专项 JVM 用例 | — | **29**（core-data 15 + feature-forum 14） |
| 明确 deferred（管理/商业化） | 5 类 | 5 类（不变） |

本 pass 补齐的四个洞：

1. **搜索建议** `searchSug`（cmd=309438）：API 已有，无接线 → 现在 `TiebaSearchConnector.suggest` + 全局/吧内搜索建议条，250ms 防抖、空输入清空、按搜索类型切换 `isforum`。
2. **吧详情** `getforumdetail`（cmd=303021）+ `getLevelInfo`（cmd=301005）：API 已有，无 UI → 只读「吧资料」页（简介/会员数/主题数/我的等级/吧友预览/热帖/吧规入口），无签到管理动作。
3. **话题聚合** `topicDetail`（App hybrid）：`TopicDetailBean` 已有，Trend「话题」把话题 ID 当帖子 ID 打开 → 现在新增话题 Hub 页并修正路由。
4. **举报** `checkjubao`：API 已有，无 UI → 帖子/楼层举报原因对话框 + 结果 snackbar + 官方举报页外链。

差异 1/42 的扣分来自举报闭环：`checkjubao` 只返回官方举报页 URL，最终原因与提交必须在官方页面完成（Thread 不内嵌 WebView，见 deferred），因此不给 100%。

## 2. 逐模块矩阵

| 模块 | 关键端点 / 页面 | API | Connector | UI | 测试 | 评估前 | 现在 | 备注 |
|---|---|---|---|---|---|---|---|---|
| 登录 / 账号 | WebView BDUSS/STOKEN、`loginFlow`、`myInfo` | done | `TiebaLoginConnector` | done | 装配 | 95% | 95% | 多账号切换边角仍可打磨 |
| 关注吧 / 吧列表 | `forumrecommend` / `forumRecommend` | done | `TiebaSource.fetchChannels` | done | 装配 | 100% | 100% | — |
| 吧详情（简介/成员/等级） | `getforumdetail` + `getLevelInfo` | done | `TiebaForumDetailService` | done（只读） | 映射 + 状态 | 20% | **90%** | 新增；无吧务/管理动作；成员预览取接口返回首屏 |
| 吧帖列表 | `frsPage` / `frs/threadlist` | done | `TiebaSource.getChannelTopics` | done | 既有 | 100% | 100% | — |
| 帖详情 + 楼层 | `pb/page` | done | `TiebaSource.getTopicDetail/getTopicComments` | done | 既有 | 100% | 100% | — |
| 楼中楼 | `pb/floor` + `sub_post_list` | done | `SubCommentConnector` | done | 既有 | 100% | 100% | — |
| 发主题 / 回复 | `addPost` + 图传 | done | `TiebaPostingConnector` | done | 既有 | 100% | 100% | 验证码/风控风险仍在 |
| 点赞 / 点踩 / 不感兴趣 | `opAgree`、`disagree`、`submitDislike` | done | `TiebaReactionConnector` | done | 既有 | 95% | 95% | 取消点赞边角沿用现有实现 |
| 搜索帖 / 回复 | hybrid `searchThread` | done | `TiebaSearchConnector` | done | 映射 | 100% | 100% | — |
| 搜索吧 / 用户 | hybrid `searchForum/searchUser` | done | 同上 | done | 映射 | 100% | 100% | — |
| 吧内搜帖 | Mini `searchPost` | done | `searchChannelTopics` | done | 映射 | 100% | 100% | — |
| 搜索建议 | `searchSug` | done | `ForumSearchConnector.suggest` | done | 映射 + 请求映射 | 40% | **95%** | 新增；UI 为建议 chip 条 |
| 关注/取关吧 | `likeForum/unlikeForum` | done | `FavoriteRepository` | done | 既有 | 100% | 100% | — |
| 关注/取关用户 | `follow/unfollow` | done | `TiebaUserRelationConnector` | done | 既有 | 100% | 100% | — |
| 热议 / 推荐 / 关注流 | `hotThreadList`、`personalized`、`userlike` | done | `TiebaTrendSource` | done | 既有 | 100% | 100% | — |
| 话题聚合 | `topicList`、`topicDetail` | done | `TiebaTopicHubService` | done（Hub 页） | 映射 + 路由 + 状态 | 25% | **90%** | 新增；Hub 只拉首屏（rn=10） |
| 收藏 / 收藏夹 | `addStore/removeStore/threadStore` | done | `TiebaThreadStoreSync` | done | 既有 | 95% | 95% | 收藏夹分页沿用现有实现 |
| 消息：回复/艾特/赞 | `replyMe/atMe/agreeMe` | done | `TiebaInboxSync` | done | 既有 | 95% | 95% | 已读同步未回写贴吧 |
| 资料编辑 / 头像 | `profileModify` + `imgPortrait` | done | `TiebaUserRelationConnector` | done | 既有 | 100% | 100% | — |
| 举报 | `checkjubao` | done | `TiebaReportService` | done | 请求映射 + 能力门控 | 20% | **80%** | 新增；官方页闭环 |
| 图片浏览器 | `picPage` + 图片流 | done | `fetchTopicImagePage` | done | 既有 | 95% | 95% | — |
| 浏览历史 | 无云端 API（TiebaLite 亦本地） | n/a | 本地 | done | 既有 | 100%（本地 parity） | 100% | — |
| 屏蔽词 / 黑名单 | 本地 | n/a | 本地 | done | 既有 | 100%（本地 parity） | 100% | — |
| 设置 / 主题 | 平台无关 | n/a | Thread Settings | done | — | n/a | n/a | 非贴吧映射范围 |
| 用户关注的吧页 | `userlikeforum` | done | `TiebaUserLikeForumSync` → Channel/Favorite 缓存 | 无独立页 | 既有 | 90% | 90% | 未做独立列表页（Phase E，缓存路径可用） |

## 3. 本 pass 的行为细节与决策

### A. 搜索建议（`searchSug`）

- 端点：`POST c/s/searchSug?cmd=309438&format=protobuf`，请求体 `SearchSugRequestData(word, isforum)`；沿用 `TiebaProtoBuilder` 的签名参数与 V12 公共参数。
- 领域契约：`ForumSearchConnector.suggest(query, isForum)` + `SearchSuggestion(text, sourceId, sourceName, isForum, channelId)`。
- 能力开关：`SourceCapabilities.supportsSearchSuggestions`；`SourceConformance` 校验「声明建议能力必须有 search connector」。
- UI：吧内/全局搜索页在搜索卡下方渲染建议 chip（`SearchSuggestionRow`）；选择即写入查询并触发检索；吧名建议带「· 吧」后缀。
- 策略：约 250–280ms 防抖、`collectLatest` 取消在途请求、空输入立即清空、结果按 `(text,isForum)` 去重、最多 8 条；失败静默清空，不阻塞结果区。
- GlobalSearchPage 的本地搜索与远端搜索分离：建议 chip 点击跳转 source-scoped `SearchPage(initialQuery)`，不把贴吧关键词混进本地索引结果。

### B. 吧详情（只读）

- 端点：`getforumdetail`（V12，`getForumDetailFlow`）+ `getLevelInfo`（V12，best-effort）。
- 领域模型：`ForumDetail(channelId, forumName, displayName, avatarUrl, intro, memberCount, threadCount, postCount, isFollowed, level, levelName, members, threads)`。
- 映射：`RecommendForumInfo` → 简介/计数/头像；`ForumMemberInfo.member_list` → 吧友预览；`GetForumDetailResponseData.thread_list`（`SimpleThreadInfo`）→ 热帖卡片；等级失败不影响公开资料。
- UI：`ForumDetailPage`，入口在吧列表页（TopicPage）顶栏/底部动作条与帖详情「更多」菜单；吧规入口复用 `ForumRulesDialog`（从 TopicPage 抽出共享）。
- 明确不做：吧务管理、成员全量分页、关注/取关吧按钮（沿用现有收藏路径，避免重复实现两套关注语义）。

### C. 话题聚合 Hub

- 端点：`GET mo/q/newtopic/topicDetail`（`AppHybridTiebaApi`）。
- 领域模型：`TopicHub(id, name, description, discussCount, imageUrl, relatedThreads, relatedForums, hasMore)`。
- 路由修复：`TrendItem` 增加 `aggregateTopicId/aggregateTopicName`（payload 键 `topicHubId/topicHubName`），`TrendViewModel` 通过 `TrendItem.destination()` 决定进帖还是进 Hub；不再把话题 ID 当帖子 ID。
- UI：`TopicHubPage`（话题名/简介/讨论数/相关吧 chips/相关帖 `TopicCard` 列表），帖子点击仍走原 `TopicDetailPage`；空/错/加载/不支持四态由 `toThreadUiState` 纯函数映射。
- 限制：Hub 只取首页（`rn=10`）；`hasMore` 已透传但暂未做加载更多。

### D. 举报（非管理）

- 端点：`POST c/f/ueg/checkjubao`，`category=1`、`reportParam={pid}`、`stoken`。
- 领域契约：`ReportConnector.prepareReport(ReportTarget)` → `ReportHandle(url, message)`；`SourceCapabilities.supportsReport` 门控。
- UI：`ReportReasonDialog`（`AdaptiveModal` + `ThreadChip` + `ThreadButton`，W1 atoms），举报原因本地选择 → 调用端点 → snackbar + 通过 `LocalContentLinkHandler` 打开官方举报页。
- 诚实边界：`checkjubao` **不接受举报原因**，只返回官方举报页；因此原因仅作本地引导，`ReportTarget.reasonId` 保留给未来支持类型化举报的 source，Tieba 不发送。
- 入口：主楼菜单与楼层长按菜单；无能力来源隐藏入口并在事件层返回明确提示。

## 4. 明确 n/a / deferred（不变）

| 范围 | 原因 |
|---|---|
| `delThread` / `delPost` | 吧务/平台管理动作，用户明确暂不实现 |
| 吧务工具（删帖/封禁/置顶/加精/吧务台） | 同上 |
| Monet 皮肤 / 广告 / Sofire 商业链路 | 商业化，不属于用户业务动作 parity |
| 官方 WebView 活动页全量内嵌 / `webForumPage` | 桌面优先架构选择；仅保留外链 |
| 举报最终提交页内嵌 | 同上；当前为外链闭环 |
| `UserLikeForumPage` 独立页（Phase E） | 关注吧已通过 `TiebaUserLikeForumSync` 落到 Channel/Favorite 缓存，独立页为体验增强 |
| 贴吧底部四 Tab 信息架构 | Thread 使用统一侧栏工作台 |

## 5. 验证（本 pass）

命令：

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew \
  :core-data:jvmTest :composeApp:compileKotlinJvm :composeApp:jvmTest --console=plain
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :feature-forum:jvmTest --console=plain
```

结果：

- `core-data:jvmTest`：**67 passed / 0 failed**（新增 15：搜索建议 4、吧详情映射 4、话题 Hub 3、能力门控 4）
- `composeApp:jvmTest`：**15 passed / 0 failed**（`AppCompositionSmokeTest` 新增 4 个 connector + 4 个 use case 的装配断言）
- `feature-forum:jvmTest`：**14 passed / 0 failed**（Trend 路由 3、吧详情状态 4、话题 Hub 状态 4、建议标签/举报原因 3）
- `composeApp:compileKotlinJvm`：成功

**测试覆盖 vs 仅编译**

- 有测试：`searchSug` 请求映射（trim、`isforum` 1/0）与响应映射/错误码；`getForumDetail` + `getLevelInfo` 合并映射（含 level 失败、空 payload）；`topicDetail` 映射（去重/回退 ID）；`checkjubao` 请求映射与错误码；能力声明↔Connector 一致性；TopicHub/ForumDetail 四态映射；Trend 路由判定。
- 仅编译/人工核对：真实网络调用、登录态下的吧资料等级、举报官方页跳转、建议条在真实输入法下的交互、Hub 首页以外的分页。
- 未降低既有测试：本次只新增测试与断言。

## 6. 风险

1. **协议稳定性**：`searchSug`、`getforumdetail`、`topicDetail`、`checkjubao` 均为官方私有端点，参数/字段可能随客户端版本变化；映射对缺失字段做了空值回退。
2. **登录态差异**：吧详情在未登录时 `getLevelInfo` 会失败（已 best-effort 忽略）；举报与建议依赖 BDUSS/STOKEN，未登录时应由登录门控先行。
3. **风控/验证码**：发帖、回复、举报都可能触发贴吧风控；当前仅在失败时透传服务端消息。
4. **举报闭环**：最终提交在官方页面完成，Thread 内无法确认提交成功（只确认举报页已生成）。
5. **话题 Hub**：只取首屏 10 条；`hasMore` 透传但未分页。
6. **吧详情成员预览**：依赖服务端返回的 `forum_member.member_list` 首屏，可能为空（UI 已隐藏区块）。
