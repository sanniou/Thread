package ai.saniou.thread.feature.media

import ai.saniou.coreui.components.media.MediaKind
import ai.saniou.coreui.components.media.MediaPlaybackRequest

/**
 * HTML document for one video/audio element.
 *
 * Pure string builder so the element contract is testable without a browser:
 * - `controls` is always present and `autoplay` never is (sound must never start
 *   on its own; the reader presses the native play control).
 * - The page paints the theme's black canvas so a letterboxed video does not flash
 *   white in AMOLED.
 * - A tiny script turns the element's `error` event into
 *   `window.__threadMediaError`, which the JVM host polls and forwards to the
 *   slot. Chromium's `MEDIA_ERR_SRC_NOT_SUPPORTED` is reported as a codec problem,
 *   not hidden behind a spinner.
 */
object MediaElementHtml {

    fun build(request: MediaPlaybackRequest): String {
        val tag = if (request.kind == MediaKind.Audio) "audio" else "video"
        val poster = request.posterUrl
            ?.takeIf { tag == "video" && it.isNotBlank() }
            ?.let { " poster=\"${escapeAttribute(it)}\"" }
            .orEmpty()
        val title = request.title?.takeIf { it.isNotBlank() }
        return """
            <!doctype html>
            <html>
            <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>${escapeText(title ?: "Thread media")}</title>
            <style>
              html, body { margin: 0; padding: 0; height: 100%; background: #000; overflow: hidden; }
              body { display: flex; align-items: center; justify-content: center; }
              video, audio { width: 100%; height: 100%; max-height: 100%; background: #000; }
            </style>
            </head>
            <body>
            <$tag src="${escapeAttribute(request.url)}"$poster controls preload="metadata"></$tag>
            <script>
            (function () {
              window.__threadMediaError = "";
              var element = document.querySelector('$tag');
              if (!element) {
                window.__threadMediaError = "没有可播放的媒体元素";
                return;
              }
              element.addEventListener('error', function () {
                var code = element.error ? element.error.code : 0;
                var message;
                if (code === 4) {
                  message = "浏览器不支持这个编码或容器（Chromium 常见缺少 H.264/AAC），可用系统播放器打开";
                } else if (code === 3) {
                  message = "解码失败：文件损坏或编码不受支持";
                } else if (code === 2) {
                  message = "网络错误：无法加载媒体地址";
                } else {
                  message = "媒体加载失败";
                }
                window.__threadMediaError = message;
              }, true);
            })();
            </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeAttribute(value: String): String = value
        .replace("&", "&amp;")
        .replace("\"", "&quot;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun escapeText(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
