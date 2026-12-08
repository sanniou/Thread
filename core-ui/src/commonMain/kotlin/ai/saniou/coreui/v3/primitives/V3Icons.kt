package ai.saniou.coreui.v3.primitives

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AlternateEmail
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.EmojiEmotions
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Reply
import androidx.compose.material.icons.outlined.RssFeed
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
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
import ai.saniou.coreui.v3.tokens.ThreadV3Layout
import ai.saniou.coreui.v3.tokens.ThreadV3Theme

/**
 * The one icon vocabulary of v3.
 *
 * Every entry is a real vector glyph, never a text character: a `#` or `↻` set in the body
 * font changes shape with the font fallback, sits on the wrong baseline and cannot be tinted
 * per state. Product pages name an icon; they never import a Material icon directly, so the
 * vocabulary stays closed and swappable.
 */
enum class V3IconName(val vector: ImageVector) {
    Home(Icons.Outlined.Home),
    Channels(Icons.Outlined.GridView),
    Feed(Icons.Outlined.RssFeed),
    Library(Icons.Outlined.CollectionsBookmark),
    Inbox(Icons.Outlined.MailOutline),
    Chat(Icons.Outlined.Forum),
    Settings(Icons.Outlined.Settings),
    Refresh(Icons.Outlined.Refresh),
    Close(Icons.Outlined.Close),
    Search(Icons.Outlined.Search),
    More(Icons.Outlined.MoreHoriz),
    Image(Icons.Outlined.Image),
    Emoji(Icons.Outlined.EmojiEmotions),
    Preview(Icons.Outlined.Visibility),
    Mention(Icons.Outlined.AlternateEmail),
    Reply(Icons.Outlined.Reply),
    Comment(Icons.Outlined.ChatBubbleOutline),
    Send(Icons.Filled.ArrowUpward),
    Like(Icons.Outlined.FavoriteBorder),
    Liked(Icons.Filled.Favorite),
    Bookmark(Icons.Outlined.BookmarkBorder),
}

/**
 * Renders [name] at [size] in [tint].
 *
 * `contentDescription` is optional only because most calls sit inside a control that already
 * carries its own name; when this icon *is* the control, pass it so the glyph is announced.
 */
@Composable
fun V3Icon(
    name: V3IconName,
    modifier: Modifier = Modifier,
    size: Dp = ThreadV3Layout.icon,
    tint: Color = ThreadV3Theme.colors.inkSecondary,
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
