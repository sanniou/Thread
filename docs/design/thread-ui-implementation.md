# Thread 桌面 UI 实装对照

设计基准：`docs/design/thread-3.0-ui-contract.md` 与三张设计板（登录/数据源/设置、页面总览、桌面工作区）。
本文记录每个可见界面落在哪个文件、读哪份真实数据；没有数据的区域不画假数字。

## 工作区（主窗口）

| 界面 | 文件 | 数据 |
| --- | --- | --- |
| 外壳 / 导航 / 标题栏 | `composeApp/.../ui/shell/ThreadShell.kt` | 未读角标来自 `InboxRepository.observeSummary()` |
| 首页 | `ui/pages/home/ThreadHomePage.kt` | `HistoryRepository.observeRecent()`、收件箱汇总 |
| 板块 / 主题列表 / 阅读器 | `ui/pages/channels/` | `ChannelStoreV2` + `ThreadStoreV2`（真实来源连接器） |
| 楼层正文 | `ui/pages/channels/ThreadRichBody.kt` | `BodyMarkupV2` 解析 HTML/Markdown |
| 图片查看器 | `ui/pages/channels/ThreadImageViewer.kt` | 帖子图片 URL，全屏、计数、上一张/下一张 |
| 信息流 | `ui/pages/feed/ThreadFeedPage.kt` | `FeedStoreV2`（多来源合并、部分失败横幅） |
| 书架（历史/稍后读/草稿箱） | `ui/pages/library/ThreadLibraryPage.kt` | `HistoryRepository`、`ReadLaterRepository`、`PostDraftRepository` |
| 消息 | `ui/pages/inbox/ThreadInboxPage.kt` | `InboxPagingRepository` keyset 分页 + 已读写入 |
| 聊天 | `ui/pages/chat/ThreadChatPage.kt` | 注册了 `ChatConnector` 的来源 |
| 设置 | `ui/pages/settings/ThreadSettingsPage.kt` | `AppearanceRepository`、`SettingsRepository`、`AccountRepository` |

## 浮层 / 二级界面

| 界面 | 文件 | 数据 |
| --- | --- | --- |
| 登录 / 授权 | `ui/pages/account/ThreadLoginPage.kt` | `LoginRepository` + 来源自己的 `LoginStrategy` 字段；从 设置→账号 打开 |
| 数据源管理 | `ui/pages/sources/ThreadSourcesPage.kt` | `SourceRepository`、`AccountRepository`、`ConnectorRegistry` |
| 全局搜索 | `ui/pages/search/ThreadSearchPage.kt` | 各来源 `ForumSearchConnector`，按来源汇总/报错；首页快捷入口与设置打开 |
| 用户主页 | `ui/pages/profile/ThreadProfilePage.kt` | `UserProfileConnector.getProfile()`；无连接器时诚实空态 |

## 设置分节

通用（密度、图片）、外观（四主题卡、字号、阅读宽度、动效）、阅读（行高、中英文间距）、
通知（五个真实持久化开关）、快捷键（当前固定键位）、账号（已登录账号 + 登录/数据源入口）、
关于（参考项目与许可说明）。

## 交互约定

- 图片点击打开全屏查看器，Esc/遮罩关闭（查看器内提供关闭按钮）。
- 设置内的登录/数据源/搜索以模态浮层打开，遮罩点击关闭。
- 列表空态、读取失败、分页失败都显示真实原因，不用占位行。
- 主题由 `AppearancePreferences` 驱动，首帧即按已保存的深浅色渲染。

## 标题栏与媒体

- 顶栏左侧三个窗控圆点已接真实关闭/最小化/最大化；右侧保留桌面控制按钮。
- 帖子图片点击进入全屏查看器，支持上一张/下一张、计数与遮罩关闭。

## 验证

- `:composeApp:jvmTest`：2700+ 测试全绿；截图测试输出 `composeApp/build/reports/workspace/`。
- `./gradlew :composeApp:run --args="--smoke-check"`：离线启动探针通过。
- Android/iOS 入口已指向同一个 `ThreadApp`，但本机无 Android SDK/macOS，未编译验证。
