package ai.saniou.coreui.design.primitives

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ThumbUp as ThumbUpFilledIcon
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.RssFeed
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme

/**
 * The one icon vocabulary of thread.
 *
 * Every entry is a real vector glyph, never a text character: a `#` or `↻` set in the body
 * font changes shape with the font fallback, sits on the wrong baseline and cannot be tinted
 * per state. Product pages name an icon; they never import a Material icon directly, so the
 * vocabulary stays closed and swappable.
 */
enum class ThreadIconName(val vector: ImageVector) {
    Home(Icons.Outlined.Home),
    Channels(Icons.Outlined.GridView),
    Feed(Icons.Outlined.RssFeed),
    Library(Icons.Outlined.CollectionsBookmark),
    Inbox(Icons.Outlined.MailOutline),
    Chat(Icons.Outlined.Forum),
    Settings(Icons.Outlined.Settings),
    Info(Icons.Outlined.Info),
    Refresh(Icons.Outlined.Refresh),
    Close(Icons.Outlined.Close),
    Search(Icons.Outlined.Search),
    More(Icons.Outlined.MoreHoriz),
    /** 目录 / TOC panel entry. */
    Toc(Icons.Outlined.FormatListBulleted),
    /** 附件入口。 */
    Attachment(Icons.Outlined.AttachFile),
    Image(Icons.Outlined.Image),
    Emoji(Icons.Outlined.EmojiEmotions),
    /** 通知 / 订阅级别（标签页关注铃铛）。 */
    Notification(Icons.Outlined.Notifications),
    Preview(Icons.Outlined.Visibility),
    Visibility(Icons.Outlined.Visibility),
    Mention(Icons.Outlined.AlternateEmail),
    Reply(Icons.Outlined.Reply),
    Comment(Icons.Outlined.ChatBubbleOutline),
    Send(Icons.Filled.ArrowUpward),
    ThumbUp(Icons.Outlined.ThumbUp),
    ThumbUpFilled(Icons.Filled.ThumbUpFilledIcon),
    Bookmark(Icons.Outlined.BookmarkBorder),

    /** Save the opened image to disk (the viewer's top-right download glyph). */
    Download(Icons.Outlined.Download),

    /** Share the opened image through the platform sheet. */
    Share(Icons.Outlined.Share),

    /** Hot/popular marker on a topic row (来源自己的 hotLabel). */
    Hot(Icons.Outlined.LocalFireDepartment),

    /** Pinned board/topic marker. */
    Pin(Icons.Outlined.PushPin),

    ChevronLeft(Icons.Outlined.ChevronLeft),
    ChevronRight(Icons.Outlined.ChevronRight),

    /** Saved-for-later clock. */
    Clock(Icons.Outlined.Schedule),

    /** Hand the current page to the system browser. */
    OpenInNew(Icons.AutoMirrored.Outlined.OpenInNew),
}

/**
 * Renders [name] at [size] in [tint].
 *
 * `contentDescription` is optional only because most calls sit inside a control that already
 * carries its own name; when this icon *is* the control, pass it so the glyph is announced.
 */
@Composable
fun ThreadIcon(
    name: ThreadIconName,
    modifier: Modifier = Modifier,
    size: Dp = ThreadLayout.icon,
    tint: Color = ThreadTheme.colors.inkSecondary,
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription == null) {
        modifier
    } else {
        modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    }
    Image(
        imageVector = name.vector,
        contentDescription = null,
        modifier = semanticsModifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}
