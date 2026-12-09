# 桌面截图流程（设计对照用）

用于把真实窗口和设计板逐屏对比。不要再用 `import -window root` 直接抓 Wayland 会话：
GNOME 会拦截合成器截图，XWayland 下还可能得到全黑图。

## 1. Wayland 会话（当前开发机）

```bash
grim /tmp/thread-shot.png          # 整屏
grim -g "$(slurp)" /tmp/part.png   # 选区（需要 slurp）
```

`grim` 直接和合成器说话，能拍到 XWayland 里的 Compose 窗口。

## 2. 需要模拟点击时：嵌套 Xephyr

GNOME 的 “Allow desktop control?” 会拦住 `xdotool`。用嵌套 X 服务器绕开：

```bash
Xephyr :1 -screen 1440x900 -ac -noreset &
cd /home/jichang/workspace/github/0-saniou/Thread
DISPLAY=:1 JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./gradlew :composeApp:run &

# 截图（纯 X11，import 可用）
DISPLAY=:1 import -window root /tmp/thread-shot.png

# 点击：Xephyr 没有窗口管理器，先 windowfocus 再点
export DISPLAY=:1
W=$(xdotool search --name '^Thread$' | head -1)
xdotool windowfocus "$W"
xdotool mousemove 96 199 click 1
```

注意：Xephyr 无 WM 时 Compose 窗口可能不接收合成点击；需要稳定导航时优先用
`DesignParityScreenshotTest` / `WorkspaceScreenshotTest` 的离屏截图。

## 3. 离屏截图（最稳定，CI 可用）

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk \
  ./gradlew :composeApp:jvmTest --tests 'ai.saniou.thread.ui.pilot.*ScreenshotTest'
```

输出目录：`composeApp/build/reports/workspace/`

| 文件 | 内容 |
| --- | --- |
| `workspace-paper.png` / `workspace-graphite.png` | 主工作区（板块→主题→阅读器） |
| `workspace-*-reader.png` | 阅读器单栏 |
| `workspace-feed-*.png` | 信息流 + 阅读器 |
| `design-home.png` | 首页 |
| `design-library.png` | 书架 |
| `design-inbox.png` | 消息 |
| `design-chat.png` | 聊天 |
| `design-settings.png` / `design-settings-graphite.png` | 设置（浅色/深色） |

## 4. 对比方式

1. 先读设计板原图（对话里的 m30296–m30298，或 `build/design-ref/*.png`）。
2. 再读离屏/实时截图。
3. 按“结构、间距、字阶、颜色、控件状态”逐项记录差异，不凭印象。
