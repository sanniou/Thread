package ai.saniou.thread.data.source.tieba

import ai.saniou.thread.data.source.tieba.model.ThreadContentBean

/**
 * One Tieba `ContentBean` → the body markup the reading surface consumes.
 *
 * Tieba delivers a post as an ordered content list, not as one body string, so the
 * mapping is needed by the topic OP, every floor and every 楼中楼 reply. It lives in
 * its own file instead of three copies inside `TiebaMapper` so a new content type is
 * added once.
 *
 * Types (official client `ThreadContentBean.ContentBean.type`):
 * - `0` text, `1` link, `2` emoticon, `3` image — the shapes the reader already had.
 * - `10` **voice message**. The payload has no URL at all: it carries `voice_md5` and
 *   `during_time`, so the endpoint is built here, exactly as the official client does
 *   (`TiebaLite-4.0-dev/.../PbContentRender.kt:157-166`). It is emitted as an
 *   `<audio>` element because the tag is also the kind hint `MediaUrlExtractorV2`
 *   needs — the endpoint path has no file extension, and guessing from the URL alone
 *   is what would turn ordinary links into players.
 * - Anything else keeps its text. No player is fabricated for an unknown type.
 */
internal object TiebaContentMarkup {

    /** Tieba's md5-addressed voice endpoint (media host, not a forum page). */
    private const val VOICE_URL = "https://tiebac.baidu.com/c/p/voice"

    fun toBodyMarkup(bean: ThreadContentBean.ContentBean): String = when (bean.type) {
        "0" -> bean.text.orEmpty()
        "1" -> "<a href=\"${bean.link}\">${bean.text.orEmpty()}</a>"
        "2" -> if (bean.text == "#") "" else bean.text.orEmpty()
        "3" -> "<img src=\"${bean.bigCdnSrc ?: bean.cdnSrc ?: bean.src}\" />"
        "10" -> voiceMarkup(bean)
        else -> bean.text.orEmpty()
    }

    /**
     * `<audio>` for a `voice_md5` row; empty when there is nothing to play.
     *
     * The length is the element's `title`, which the clip slot renders as the player
     * name. A missing `during_time` drops the number instead of printing "0″".
     */
    private fun voiceMarkup(bean: ThreadContentBean.ContentBean): String {
        val md5 = bean.voiceMD5?.trim()?.takeIf { it.isNotEmpty() } ?: return ""
        val seconds = bean.duringTime?.trim()?.toIntOrNull()
        val label = if (seconds != null && seconds > 0) "语音 ${seconds}″" else "语音"
        // `&amp;` is the HTML-escaped separator; the extractor decodes it back to `&`.
        return "<audio src=\"$VOICE_URL?voice_md5=$md5&amp;play_from=pb_voice_play\"" +
            " title=\"$label\"></audio>"
    }
}
