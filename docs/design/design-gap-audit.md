# 设计图差异审计（2026-12）

两个只读 subagent 直接读 m30296–m30298 原图与实装截图后得出的差异清单。
状态：`fixed` = 已提交；`wip` = 正在改；`open` = 未开始。

## 阻塞

| # | 差异 | 文件 | 状态 |
|---|---|---|---|
| 1 | 楼中楼从未渲染 | `ui/pages/channels/ThreadPostFloor.kt` | fixed（预览 + 查看全部） |
| 2 | 图片只取 4 张，5–9 张丢失 | `ThreadPostContent.kt` | fixed（上限 9） |
| 3 | 查看器无缩略图/键盘切换 | `ThreadImageViewer.kt` | fixed |
| 4 | 首页推荐/继续阅读、搜索、消息、书架不能打开原文 | `ThreadWorkspace.kt` 等 | fixed |
| 5 | 字号/阅读宽度/行高/图片开关只写不读 | `ThreadTheme`、`threadReadingMeasure` | fixed |
| 6 | 书架所有行无动作，草稿无继续编辑 | `ThreadLibraryPage.kt` | 部分（导航/展示已接，编辑待接） |
| 7 | 发新帖/编辑器整页缺失 | `ui/pages/compose/` | fixed（已接 Channels 发帖） |
| 8 | 账号安全 / 扩展插件 / 离线 / 错误页 / 举报审核 / 冲突处理缺失 | 部分 | 部分（账号安全 UI/扩展能力页已有，离线/举报/冲突仍缺） |
| 9 | 快捷键静态文字，无全局 handler | `ThreadSettingsPanels.kt` | open |
| 10 | 双标题栏（原生边框 + 应用内窗控） | `ThreadShell.kt` / `DesktopThreadApp.kt` | open |

## 结构/视觉

| # | 差异 | 状态 |
|---|---|---|
| 11 | 板块目录应为弹层（三栏 + 目录），当前常驻第四栏 | fixed |
| 12 | 目录缺分类栏、加入按钮、今日统计 | fixed（今日无真实数据不画） |
| 13 | 主题行缺封面、火焰/未读标记 | open |
| 14 | 阅读器 hero 应为题图，当前渐变 | open（渐变 fallback 保留） |
| 15 | 楼层号应在左侧 gutter；缺引用/举报/⋯ 菜单 | open |
| 16 | 投票卡结构（单选标记、轨道、footer 位置） | fixed |
| 17 | 输入坞圆形发送键、表情在输入框内、counter 延迟 | fixed |
| 18 | 深色主题中性色与 accentSoft 偏暗 | fixed |
| 19 | 楼层导轨是等权 tick，不是滚动条 | fixed（视口带 + 拖动跳转，见 `ui-quality-audit.md`） |
| 20 | 消息中心分类/日期分组/头像行 | open |
| 21 | 书架行缺摘要/缩略图/进度 | open |
| 22 | 用户主页缺封面、等级、关注、媒体墙 | open |
| 23 | 搜索空态缺热门搜索/相关版块；结果缺计数列 | open |
| 24 | 设置主题卡选中环/“山海”标签 | fixed |
| 25 | 设置缺少通知方式、账号安全、扩展入口 | open |
| 26 | 登录缺首启入口、扫码页、第三方按钮诚实禁用 | open |
| 27 | 数据源左侧同步/离线/冲突导航缺失 | open |
| 28 | 收藏不是独立目的地 | open |

## 已清理

- 删除不可达 `ui/kitchen/`。
- 设置拆分为 page/panels/controls。
- 移除最后一个 “还没做完” 分支。
