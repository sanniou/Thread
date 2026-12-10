package ai.saniou.thread.ui.pages.profile

import ai.saniou.coreui.design.primitives.ThreadAvatar
import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadChip
import ai.saniou.coreui.design.primitives.ThreadChipVariant
import ai.saniou.coreui.design.primitives.ThreadRemoteImage
import ai.saniou.coreui.design.primitives.ThreadSurface
import ai.saniou.coreui.design.tokens.ThreadSurfaceLevel
import ai.saniou.coreui.design.tokens.ThreadTheme
import ai.saniou.thread.domain.model.user.UserProfile
import ai.saniou.thread.feature.format.compactCountLabel
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val coverHeight = 132.dp
private val avatarSize = 88.dp
private val avatarRing = 3.dp

/**
 * The profile hero: a real cover (`cardBackgroundUrl`) or an accent-token gradient
 * when the server sent none, an avatar overlapping the cover's bottom edge, the
 * name/handle/trust badge, the bio, the stats the server actually returned, and the
 * actions the host supplied.
 *
 * Every statistic is nullable in [UserProfile]; a missing number removes its stat
 * instead of printing `0` or `—`. The trust badge only renders for a positive
 * level because 0 is the model's default for sources that never report one.
 */
@Composable
internal fun ProfileHeader(
    profile: UserProfile,
    dependencies: ThreadProfileDependencies,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val displayName = profile.name?.takeIf { it.isNotBlank() }
        ?: profile.username.ifBlank { "未命名用户" }
    val handle = profile.username.takeIf { it.isNotBlank() }?.let { "@$it" }
    val bio = (profile.bio?.takeIf { it.isNotBlank() } ?: profile.bioExcerpt)
        ?.takeIf { it.isNotBlank() }

    ThreadSurface(
        modifier = modifier.fillMaxWidth(),
        level = ThreadSurfaceLevel.Raised,
        contentPadding = 0.dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(coverHeight + avatarSize / 2),
        ) {
            ProfileCover(
                url = profile.cardBackgroundUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(coverHeight)
                    .align(Alignment.TopCenter),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = spacing.s24)
                    .background(colors.surfaceRaised, CircleShape)
                    .padding(avatarRing),
            ) {
                ProfileAvatar(
                    profile = profile,
                    displayName = displayName,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.s24)
                .padding(top = spacing.s12, bottom = spacing.s20),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                BasicText(
                    text = displayName,
                    style = typography.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (profile.trustLevel > 0) {
                    ThreadChip(
                        label = "Lv.${profile.trustLevel}",
                        variant = ThreadChipVariant.Tag,
                    )
                }
            }
            if (handle != null) {
                BasicText(
                    text = handle,
                    style = typography.meta.copy(color = colors.inkMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = spacing.s2),
                )
            }
            if (bio != null) {
                BasicText(
                    text = bio,
                    style = typography.body.copy(color = colors.inkSecondary),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = spacing.s12),
                )
            }

            val stats = listOfNotNull(
                profile.topicCount?.let { it to "主题" },
                profile.postCount?.let { it to "回复" },
                profile.likesReceived?.let { it to "获赞" },
                profile.followerCount?.let { it to "粉丝" },
            )
            if (stats.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    stats.forEach { (value, label) ->
                        ProfileStat(
                            value = value,
                            label = label,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            ProfileActions(dependencies = dependencies, profile = profile)
        }
    }
}

/**
 * Cover art when the server returned one; otherwise a gradient built only from the
 * active theme's accent tokens, never an invented colour.
 */
@Composable
private fun ProfileCover(url: String?, modifier: Modifier = Modifier) {
    val colors = ThreadTheme.colors
    if (!url.isNullOrBlank()) {
        ThreadRemoteImage(
            url = url,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(
                    listOf(
                        colors.accentSoft,
                        colors.accent.copy(alpha = 0.35f),
                        colors.surfaceSunken,
                    ),
                ),
            ),
        )
    }
}

/**
 * The user's real avatar when the profile carries one, initials otherwise.
 *
 * The picture rides [ThreadAvatar]'s fallback slot, so a request in flight or a failed one
 * keeps the initials disc on screen instead of leaving an empty ring.
 */
@Composable
private fun ProfileAvatar(
    profile: UserProfile,
    displayName: String,
) {
    ThreadAvatar(
        name = displayName,
        size = avatarSize,
        url = profile.avatar,
    )
}

/**
 * 编辑资料 for the signed-in user, otherwise 关注/消息 for each callback the host
 * supplied. A follow button also requires the server to have allowed following
 * (`canFollow != false`); a callback without that permission hides the action
 * instead of offering a write the server would reject. While the toggle is in
 * flight the button keeps its label and disables, and a failure is printed below
 * the row instead of silently flipping the label.
 */
@Composable
private fun ProfileActions(
    dependencies: ThreadProfileDependencies,
    profile: UserProfile,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    val onEditProfile = dependencies.onEditProfile
    val onEditInSite = dependencies.onOpenSitePreferences
    val onFollow = dependencies.onFollow?.takeIf { profile.canFollow != false }
    val onMessage = dependencies.onMessage

    when {
        onEditProfile != null -> ThreadButton(
            text = "编辑资料",
            onClick = onEditProfile,
            variant = ThreadButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
        )

        onEditInSite != null -> ThreadButton(
            text = "在站点中编辑",
            onClick = onEditInSite,
            variant = ThreadButtonVariant.Secondary,
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
        )

        onFollow != null || onMessage != null -> Column(
            modifier = Modifier.fillMaxWidth().padding(top = spacing.s16),
            verticalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s8),
            ) {
                if (onFollow != null) {
                    ThreadButton(
                        text = if (profile.isFollowed == true) "已关注" else "关注",
                        onClick = onFollow,
                        variant = if (profile.isFollowed == true) {
                            ThreadButtonVariant.Secondary
                        } else {
                            ThreadButtonVariant.Primary
                        },
                        size = ThreadButtonSize.Medium,
                        enabled = !dependencies.followBusy,
                        loading = dependencies.followBusy,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onMessage != null) {
                    ThreadButton(
                        text = "消息",
                        onClick = onMessage,
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Medium,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            dependencies.followError?.let { message ->
                BasicText(
                    text = message,
                    style = typography.meta.copy(color = colors.danger),
                )
            }
        }
    }
}

/** One real number with its label; only called for a non-null value. */
@Composable
private fun ProfileStat(
    value: Int,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.s2)) {
        BasicText(
            text = compactCountLabel(value.toLong()),
            style = typography.tabular(typography.heading).copy(color = colors.ink),
            maxLines = 1,
        )
        BasicText(
            text = label,
            style = typography.label.copy(color = colors.inkMuted),
            maxLines = 1,
        )
    }
}
