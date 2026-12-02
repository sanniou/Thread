# TiebaLite → Thread 功能覆盖矩阵

对照基准：`TiebaLite-4.0-dev`（页面 + `ITiebaApi` ~63 逻辑接口）  
Thread 基线：`0.58`（P0–P3a + 看帖/楼层回复 + 推荐不感兴趣 + 本地屏蔽扩列表 + 资料编辑 + 头像 multipart + 吧内搜帖 + 现代化 UI 主路径 + redesign 波次2–4 + 0.54 细节 polish + 0.56 主路径看帖/主页/楼中楼 redesign + **0.58 搜索建议 / 吧详情 / 话题 Hub / 举报**；删帖/吧务 deferred）

> 0.58 起，本矩阵与 `docs/tieba-coverage-assessment.md`（逐模块 API/Connector/UI/测试与百分比）互为准绳；两处冲突以评估文档为准并回头修正本表。

## 0. 覆盖原则

1. **能力契约优先**：UI 只看 `SourceCapabilities` / Connector；禁止 `if (sourceId == "tieba")` 业务分支。
2. **接口可移植、交互可抽象**：TiebaLite 的贴吧专用布局（OKSign、吧务、屏蔽词）映射为 Thread 通用能力或 Operations/Settings 扩展，不复刻 Android 单源 App 壳。
3. **100% 功能覆盖** = TiebaLite 用户可完成的业务动作在 Thread 有等价主路径；不等于像素级 1:1 UI。
4. **API 层可先于 UI**：remote 接口已移植但未接 Connector 的，记为 `API only`。
5. **已有能力也要补齐**：登录、列表/详情、回复、楼中楼、点赞、图传等路径需持续吸收设计/UI/接口质量，才算覆盖完成。
6. **管理功能暂缓**：删帖、吧务等平台管理动作本阶段不实现；若通过 webview 外链可作为扩展保留。

状态：`done` | `partial` | `API only` | `missing` | `n/a` | `deferred`

## 1. 主路径（浏览 / 互动）

| TiebaLite 模块 | 关键接口 / 页面 | Thread 现状 | 状态 | 分期 |
|---|---|---|---|---|
| 首页关注吧列表 | `forumRecommend` / Home | `TiebaSource.fetchChannels` + Channel 列表 | done | — |
| 吧帖列表 | `frsPage` / ForumThreadList | `getChannelTopics` protobuf | done | — |
| 帖详情 + 楼层 | `pbPage` / Thread | `getTopicDetail` + `getTopicComments`（倒序 r=1 / 跳页 startPage + total_page） | done (0.43 + 0.56 真实现) | — |
| 楼中楼 | `pbFloor` / SubPosts + `sub_post_list` 预览 | `SubCommentConnector` + sheet redesign + **主帖 partial preview 映射** | done (0.43 分页 + 0.56 preview) | — |
| 只看楼主 / 倒序 | Thread 筛选 | `hasPoOnly` + `isReverse` + FilterBar + force refresh | done (0.43 倒序 + 0.56 po force) | — |
| 点赞 | `agree` / opAgree | `TiebaReactionConnector.upvote` + shared TBS | done (0.40 polish) | — |
| 点踩 / 不感兴趣 | `disagree` / `submitDislike` | downvote=`opAgree agree_type=5` + Topic DislikeButton；推荐流 `submitNotInterested` / submitDislike | done (0.42 downvote + 0.44 not-interested) | — |
| 回复 | `addPost` | `TiebaPostingConnector.createReply` + 图传 + shared TBS | done | — |
| 发主题 | `addPost` tid 空 | `createThread` → official `addPost` 空 tid | done (0.39) | — |
| 搜索帖/回复 | hybrid `searchThread` | `TiebaSearchConnector` + DI | done (0.39) | — |
| 搜索吧 | hybrid `searchForum` | `TiebaSearchConnector.searchChannels` + Search CHANNEL tab | done (0.41) | — |
| 搜索用户 | hybrid `searchUser` | `TiebaSearchConnector.searchUsers` + Search USER tab | done (0.41) | — |
| 吧内搜帖 | `searchPost` | Mini `searchChannelTopics` + Channel SearchPage | done (0.47) | — |
| 搜索建议 | `searchSuggestionsFlow`（searchSug） | `TiebaSearchConnector.suggest` + 全局/吧内建议条（防抖、空输入清空） | done (0.58) | — |
| 热门 / 推荐 / 关注流 | hotThread / personalized / userLike | `TiebaTrendSource` tabs | done | — |
| 话题详情 / 聚合 | `topicDetail` + `topicList` | `TiebaTopicHubService` + `TopicHubPage`；Trend「话题」路由修正 | done (0.58，Hub 首屏) | — |
| 用户主页帖/回 | `userPost` | `TiebaUserContentConnector` | done | — |
| 用户关注的吧 | `userLikeForum` | `TiebaUserLikeForumSync` → Channel/Favorite 缓存 | done (0.40；独立列表页未做) | — |
| 收藏夹 | `threadStore` / add/removeStore | 主题 Bookmark 远端 addstore/rmstore | done (0.40 主题路径) | — |
| 消息：回复/艾特/赞 | replyMe / atMe / agreeMe / msg | replyMe/atMe/agreeMe→Inbox（赞→SYSTEM） | done (0.41) | — |
| 登录 | WebView BDUSS/STOKEN | `TiebaLoginConnector` | done | — |
| 签到 / 一键签 | sign / mSign / OKSign | `TiebaChannelSign` + Topic/Channel UI | done (0.41) | — |
| 关注/取关吧 | likeForum / unlikeForum | `FavoriteRepository` remote-first | done (0.40) | — |
| 关注/取关用户 | follow / unfollow | `TiebaUserRelationConnector` + UserDetail 关注按钮 | done (0.42) | — |
| 删帖/删楼 | delThread / delPost | API only | deferred | 暂不实现（外链扩展可保留） |
| 吧规 | forumRuleDetail | `TiebaForumRuleService` + Topic 只读对话框 | done (0.41) | — |
| 吧详情（只读） | `getForumDetail` + `getLevelInfo` | `TiebaForumDetailService` + `ForumDetailPage`（简介/计数/等级/吧友预览/热帖/吧规入口） | done (0.58 只读) | — |
| 吧务 / 成员全量 / 吧务台 | `getBawuInfo` / Member 分页 / Bawu | protobuf API only | deferred | 管理面暂不实现 |
| 资料编辑 | profileModify + imgPortrait | nick/intro/sex self-edit + avatar multipart | done (0.46 + 0.55 avatar) | — |
| 举报（非管理） | `checkjubao` | `TiebaReportService` + 原因对话框 + snackbar + 官方页外链 | done (0.58，官方页闭环) | — |
| 图片浏览器 | picPage / PhotoView | ImagePreview + `FetchTopicImagePageUseCase` / picPage 分页 | done (0.43) | — |
| 浏览历史 | History 本地 | Thread History 本地（TiebaLite 亦本地 LitePal，无云历史 API） | done local (parity) | — |
| 屏蔽词/黑名单 | Block settings | local ContentBlock 关键词+用户 + Settings + Trend/频道列表/帖详情过滤 | done (0.45 + 0.49 surfaces) | — |
| 设置/主题/习惯 | Settings* | Thread 通用 Appearance/Settings | n/a 映射 | P3 |
| WebView 杂项 | WebViewPage | Desktop 外链/系统浏览器 | n/a | 扩展保留 |

## 2. Connector 接线（运行目录）

| 能力 | NMB | Discourse | Tieba |
|---|---|---|---|
| Source 列表/详情 | ✅ | ✅ | ✅ |
| ForumSearch | ✅（本地） | ✅（远端） | ✅ hybrid（0.39） |
| UserContent | ✅ | ✅ | ✅ |
| Posting reply | ✅ | ✅ | ✅ |
| Posting createThread | ✅ | ✅ | ✅（0.39，验证码风险） |
| Login | ✅ | ✅ | ✅ |
| SubComments | — | — | ✅ |
| Reactions | — | ✅ | ✅ upvote + downvote + submitNotInterested（0.42/0.44） |
| Trend | — | — | ✅ |
| Membership / Store / Inbox | — | — | ✅ 非 Connector 服务（0.40；agreeMe 0.41） |
| Channel actions (sign / rules) | — | — | ✅ `ChannelActionRepository`（0.41） |
| User relation (follow) | — | — | ✅ `UserRelationConnector`（0.42） |
| Search suggestions | — | — | ✅ `ForumSearchConnector.suggest`（0.58） |
| Forum detail (read-only) | — | — | ✅ `ForumDetailConnector`（0.58） |
| Topic hub | — | — | ✅ `TopicHubConnector`（0.58） |
| Report (non-admin) | — | — | ✅ `ReportConnector`（0.58） |

`SourceCapabilities` 当前 Tieba：`supportsSearch=true`、`supportsTopicCreation=true`、`supportsChannelSign=true`、`supportsForumRules=true`、`hasDownvote=true`、`supportsUserFollow=true`（0.42）、`supportsSearchSuggestions=true`、`supportsForumDetail=true`、`supportsTopicHub=true`、`supportsReport=true`（0.58）。

`SourceConformance` 对新增能力做硬门控：声明 `supportsForumDetail/supportsTopicHub/supportsReport` 必须有对应 Connector；`supportsSearchSuggestions` 必须有 search connector。

## 3. API 移植完整度（remote 包）

已移植客户端：`Official` / `OfficialProtobuf` / `Mini` / `New` / `Web` / `AppHybrid` / `Sofire` / `Lite`。  
`ITiebaApi` 逻辑面约 **63** 个；Thread 侧 **方法声明基本齐**，缺口主要在 **Connector + UI 主路径接线**，不是从零写协议。

## 4. 验收句（100%）

> 在 Thread 里用贴吧账号：登录 → 刷关注吧 → 进吧读帖/楼中楼 → 搜帖 → 回复/发帖 → 点赞 → 收藏同步 → 看回复/艾特消息 → 签到/关注吧，且不打开官方 App。  
> 管理动作（删帖/吧务）不纳入本阶段 100%。

## 5. 分期（版本刀）

| 刀 | 版本建议 | 范围 |
|---|---|---|
| **P0** | **0.39** | ✅ 搜索 `ForumSearchConnector`；`supportsSearch`；发主题 `createThread` |
| **P1** | **0.40** | ✅ 收藏 store 同步、关注/取关吧、userLikeForum 缓存、replyMe/atMe→Inbox；主路径 TBS 收紧 |
| **P2** | **0.41** | ✅ 签到/mSign、吧规只读、搜索吧/用户、agreeMe→Inbox |
| **P3a** | **0.42** | ✅ 点踩 downvote、关注/取关用户 |
| **看帖体验** | **0.43** | ✅ 倒序、跳页、楼中楼分页、图片流 picPage、详情 FilterBar |
| **P3b-a** | **0.44** | ✅ 推荐流不感兴趣 submitDislike |
| **P3b-b** | **0.45** | ✅ 本地屏蔽关键词/用户 |
| **P3b-c** | **0.46** | ✅ 资料编辑 profileModify |
| **P3b-d** | **0.47** | ✅ 吧内搜帖 searchPost（云历史核对为本地 parity） |
| **P3b-e** | **0.48** | ✅ 楼层/楼中楼回复 quote_id |
| **P3b-f** | **0.49** | ✅ 本地屏蔽扩到频道列表/帖详情 |
| **UX-modern** | **0.50** | ✅ 弃草图：tokens + 列表/详情/回复/点赞/图片流主路径现代化 UI |
| **UX-redesign-2** | **0.51** | ✅ Trend/Post/Search/空错态第二波 redesign |
| **UX-redesign-3** | **0.52** | ✅ 导航壳层/Home侧栏/User/Bookmark/Operations 第三波 redesign |
| **UX-redesign-4** | **0.53** | ✅ Settings/ImagePreview/Feed/Reader/Source 第四波 redesign（页面级全覆盖） |
| **UX-polish-1** | **0.54** | ✅ 次级页标题/指标/对话框/选中态细节 polish |
| **P3b-g** | **0.55** | ✅ 头像 multipart（imgPortrait）+ 资料编辑闭环；设置视觉已在 0.53；**删帖/吧务 deferred** |
| **rd56 / 看帖主路径 redesign** | **0.56** | ✅ 主页消息流卡片 + 帖详倒序/只看楼主/跳页真实现 + 主帖楼中楼 partial preview + 回复详情 sheet redesign |
| **P3b-h** | 0.57+ | 点赞取消/楼层 agree 边角、图传 polish（**删帖/吧务 deferred**） |
| **P3b-i / 非管理补洞** | **0.58** | ✅ 搜索建议接 UI、吧详情只读页、话题聚合 Hub + Trend 路由、举报原因对话框（官方页闭环） |

## 6. 明确不做 / 暂缓（非本阶段 100% 定义内）

- Monet / 贴吧皮肤 1:1
- 吧内广告 / Sofire 商业链路
- 官方 WebView 活动页全量内嵌（外链扩展可保留）
- 举报最终提交页内嵌（当前为官方页外链闭环）
- 复刻 TiebaLite 底部四 Tab 信息架构（Thread 用统一侧栏工作台）
- **删帖 / 吧务等平台管理功能**（用户 2026-07-22：暂不实现）
- 用户关注吧独立页（`UserLikeForumPage`）：缓存路径已覆盖，独立页为体验增强
