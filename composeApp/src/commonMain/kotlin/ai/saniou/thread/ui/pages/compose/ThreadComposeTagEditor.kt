package ai.saniou.thread.ui.pages.compose

import ai.saniou.coreui.design.primitives.ThreadButton
import ai.saniou.coreui.design.primitives.ThreadButtonSize
import ai.saniou.coreui.design.primitives.ThreadButtonVariant
import ai.saniou.coreui.design.primitives.ThreadField
import ai.saniou.coreui.design.primitives.ThreadFieldType
import ai.saniou.coreui.design.primitives.ThreadIcon
import ai.saniou.coreui.design.primitives.ThreadIconButton
import ai.saniou.coreui.design.primitives.ThreadIconButtonSize
import ai.saniou.coreui.design.primitives.ThreadIconButtonVariant
import ai.saniou.coreui.design.primitives.ThreadIconName
import ai.saniou.coreui.design.tokens.ThreadLayout
import ai.saniou.coreui.design.tokens.ThreadTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow

/** The composer's hard tag count; Discourse site settings may be stricter. */
internal const val COMPOSE_MAX_TAGS: Int = 5

/** Same ceiling the draft store applies, so a saved tag always restores unchanged. */
internal const val COMPOSE_MAX_TAG_LENGTH: Int = 50

/** Outcome of one add attempt: the unchanged list plus the reason, or the new list. */
internal data class ComposeTagUpdate(
    val tags: List<String>,
    val error: String? = null,
)

/**
 * Adds one trimmed tag, or explains why it was refused.
 *
 * CJK tags are ordinary text here: no pattern is applied, only blank/duplicate/length/count
 * rules. Duplicates compare case-insensitively because Discourse treats tag names that way.
 */
internal fun addComposeTag(current: List<String>, raw: String): ComposeTagUpdate {
    val tag = raw.trim()
    return when {
        tag.isEmpty() -> ComposeTagUpdate(current, "标签不能为空")
        tag.length > COMPOSE_MAX_TAG_LENGTH ->
            ComposeTagUpdate(current, "标签最多 $COMPOSE_MAX_TAG_LENGTH 字")

        current.size >= COMPOSE_MAX_TAGS ->
            ComposeTagUpdate(current, "最多添加 $COMPOSE_MAX_TAGS 个标签")

        current.any { it.equals(tag, ignoreCase = true) } ->
            ComposeTagUpdate(current, "标签已存在")

        else -> ComposeTagUpdate(current + tag)
    }
}

/** Removes one chip; an out-of-range index is a no-op rather than an exception. */
internal fun removeComposeTag(current: List<String>, index: Int): List<String> =
    if (index in current.indices) current.filterIndexed { i, _ -> i != index } else current

/**
 * Capability-gated 标签 row of the composer.
 *
 * A source without [ThreadComposeDependencies.supportsTags] gets nothing at all: no button to
 * open, no field to fill, no promise the connector would break. Enter adds the typed tag and
 * clears the field for the next one; each chip carries its own remove key. The whole list is
 * reported through [onChange], so the page keeps one tag slot and one dirty flag.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThreadComposeTagSection(
    tags: List<String>,
    supportsTags: Boolean,
    enabled: Boolean,
    onChange: (List<String>) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!supportsTags) return
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val spacing = ThreadTheme.spacing
    var input by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submitTag() {
        if (!enabled) return
        val update = addComposeTag(tags, input)
        error = update.error
        if (update.error == null) {
            onChange(update.tags)
            input = ""
            if (update.tags.size >= COMPOSE_MAX_TAGS) adding = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(ThreadComposeTestTags.Tags),
        verticalArrangement = Arrangement.spacedBy(spacing.s8),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.s8),
        ) {
            BasicText(
                text = "标签",
                style = typography.label.copy(color = colors.inkSecondary),
            )
            Spacer(Modifier.weight(1f))
            BasicText(
                text = "${tags.size}/$COMPOSE_MAX_TAGS",
                style = typography.meta.copy(
                    color = colors.inkMuted,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
        if (tags.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.s6),
                verticalArrangement = Arrangement.spacedBy(spacing.s6),
            ) {
                tags.forEachIndexed { index, tag ->
                    ComposeTagChip(
                        tag = tag,
                        enabled = enabled,
                        onRemove = {
                            error = null
                            onChange(removeComposeTag(tags, index))
                        },
                        modifier = Modifier.testTag(ThreadComposeTestTags.tag(index)),
                    )
                }
            }
        }
        if (tags.size < COMPOSE_MAX_TAGS) {
            if (adding) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.s8),
                ) {
                    ThreadField(
                        value = input,
                        onValueChange = {
                            input = it
                            error = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(ThreadComposeTestTags.TagField)
                            .onPreviewKeyEvent { event ->
                                val enter = event.type == KeyEventType.KeyDown &&
                                    event.key == Key.Enter
                                if (!enter) {
                                    false
                                } else {
                                    submitTag()
                                    true
                                }
                            },
                        type = ThreadFieldType.SingleLine,
                        placeholder = "输入标签后回车",
                        enabled = enabled,
                        fieldContentDescription = "标签",
                    )
                    ThreadButton(
                        text = "添加",
                        onClick = { submitTag() },
                        variant = ThreadButtonVariant.Secondary,
                        size = ThreadButtonSize.Small,
                        enabled = enabled && input.isNotBlank(),
                    )
                }
            } else {
                ThreadButton(
                    text = "添加标签",
                    onClick = { adding = true },
                    modifier = Modifier.testTag(ThreadComposeTestTags.TagAdd),
                    variant = ThreadButtonVariant.Secondary,
                    size = ThreadButtonSize.Small,
                    enabled = enabled,
                )
            }
        }
        if (error != null) {
            BasicText(
                text = error.orEmpty(),
                modifier = Modifier.testTag(ThreadComposeTestTags.TagError),
                style = typography.meta.copy(color = colors.danger),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (tags.isEmpty()) {
            BasicText(
                text = "按回车添加标签，最多 $COMPOSE_MAX_TAGS 个",
                style = typography.meta.copy(color = colors.inkMuted),
            )
        }
    }
}

/** One selected tag: `#name` plus its own remove key, mirroring the attachment chip. */
@Composable
private fun ComposeTagChip(
    tag: String,
    enabled: Boolean,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ThreadTheme.colors
    val typography = ThreadTheme.typography
    val radii = ThreadTheme.radius
    val spacing = ThreadTheme.spacing
    Row(
        modifier = modifier
            .heightIn(min = ThreadLayout.minTouchTarget)
            .clip(RoundedCornerShape(radii.full))
            .background(colors.surfaceSunken)
            .padding(start = spacing.s12, end = spacing.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.s6),
    ) {
        BasicText(
            text = "#$tag",
            style = typography.meta.copy(color = colors.ink),
            modifier = Modifier.widthIn(max = ThreadComposeLayout.TagMaxWidth),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ThreadIconButton(
            contentDescription = "移除标签 $tag",
            onClick = onRemove,
            variant = ThreadIconButtonVariant.Plain,
            size = ThreadIconButtonSize.Small,
            enabled = enabled,
        ) {
            ThreadIcon(
                name = ThreadIconName.Close,
                size = ThreadLayout.iconSmall,
                tint = if (enabled) colors.inkMuted else colors.inkDisabled,
            )
        }
    }
}