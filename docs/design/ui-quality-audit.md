# UI 质量与迁移审计

对照：`docs/design/thread-3.0-ui-contract.md`、`thread-3.0-board-reference.md`、`design-gap-audit.md`。
状态：本轮已发现项全部闭合，无 open 项。

当前基线：

- 产品 UI 只在 `composeApp/.../ui/` 的 `app/`、`pages/`、`shell/`，设计系统在
  `core-ui/.../coreui/design`；旧 UI 文件与旧 UI 测试已清理（保留的 `feature/` 文件均被新 UI 或平台
  actual 使用）。
- Toast 只有一处实现：`coreui.design.primitives.ThreadToast` / `ThreadToastSink`；旧
  `components.primitives.ThreadToastHost` 已移除。
- 交互与可读性：44dp 最小命中区、hover/选中过渡、列表稳定 key 与切页回顶、阅读页页面/目的地切换动画、
  快捷键设置与全局 handler 共用同一快捷键表；设置页窄窗横向索引、桌面单标题栏、图片查看器与媒体策略
  均按设计 token 实现。
- 验证（最新工作树）：`:composeApp:jvmTest` 2541 tests / 0 fail；`:core-ui:jvmTest` 264 tests / 0 fail。
