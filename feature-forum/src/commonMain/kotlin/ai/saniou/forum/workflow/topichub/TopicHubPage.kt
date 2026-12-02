package ai.saniou.forum.workflow.topichub

import ai.saniou.coreui.atoms.ThreadCard
import ai.saniou.coreui.atoms.ThreadChip
import ai.saniou.coreui.atoms.ThreadChipVariant
import ai.saniou.coreui.atoms.ThreadTag
import ai.saniou.coreui.atoms.ThreadTone
import ai.saniou.coreui.foundation.spacing
import ai.saniou.coreui.patterns.ThreadSection
import ai.saniou.coreui.patterns.ThreadStateHost
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.forum.ui.components.TopicCard
import ai.saniou.forum.workflow.topichub.TopicHubContract.Event
import ai.saniou.thread.domain.model.forum.TopicHub
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import org.jetbrains.compose.resources.stringResource
import thread.feature_forum.generated.resources.Res
import thread.feature_forum.generated.resources.topic_hub_discuss
import thread.feature_forum.generated.resources.topic_hub_empty
import thread.feature_forum.generated.resources.topic_hub_eyebrow
import thread.feature_forum.generated.resources.topic_hub_related_forums
import thread.feature_forum.generated.resources.topic_hub_related_threads
import thread.feature_forum.generated.resources.topic_hub_title
import thread.feature_forum.generated.resources.topic_hub_unsupported

/**
 * Read-only topic aggregation hub.
 *
 * Reached from trend「话题」items, whose ids are topic ids rather than thread ids.
 */
data class TopicHubPage(
    val sourceId: String,
    val topicId: String,
    val topicName: String = "",
) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val di = localDI()
        val viewModel: TopicHubViewModel = rememberScreenModel(tag = "$sourceId|hub|$topicId") {
            di.direct.factory<TopicHubViewModelParams, TopicHubViewModel>()(
                TopicHubViewModelParams(
                    sourceId = sourceId,
                    topicId = topicId,
                    topicName = topicName,
                ),
            )
        }
        val state by viewModel.state.collectAsStateWithLifecycle()

        LaunchedEffect(viewModel) {
            viewModel.effect.collect { effect ->
                when (effect) {
                    is TopicHubContract.Effect.NavigateToThread ->
                        navigator.push(ai.saniou.forum.workflow.topicdetail.TopicDetailPage(effect.topicId))
                    is TopicHubContract.Effect.NavigateToChannel ->
                        navigator.push(
                            ai.saniou.forum.workflow.topic.TopicPage(
                                sourceId = sourceId,
                                forumId = effect.channel.id,
                                fgroupId = effect.channel.groupId,
                            ),
                        )
                }
            }
        }

        ThreadDetailScaffold(
            title = state.hub?.name?.takeIf(String::isNotBlank)
                ?: state.topicName.takeIf(String::isNotBlank)
                ?: stringResource(Res.string.topic_hub_title),
            eyebrow = stringResource(Res.string.topic_hub_eyebrow),
            subtitle = state.hub?.discussCount?.let {
                stringResource(Res.string.topic_hub_discuss, it.toString())
            } ?: stringResource(Res.string.topic_hub_title),
            onBack = navigator::pop,
        ) { paddingValues ->
            ThreadStateHost(
                state = state.toThreadUiState(onRetry = { viewModel.onEvent(Event.Retry) }),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                content = { hub, _ ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(MaterialTheme.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.listGap),
                    ) {
                        item(key = "hub-header") {
                            HubHeader(hub)
                        }
                        if (hub.relatedForums.isNotEmpty()) {
                            item(key = "hub-forums") {
                                ThreadSection(
                                    title = stringResource(Res.string.topic_hub_related_forums),
                                ) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(
                                            MaterialTheme.spacing.xs,
                                        ),
                                    ) {
                                        hub.relatedForums.take(MAX_FORUM_CHIPS).forEach { channel ->
                                            ThreadChip(
                                                label = channel.name,
                                                onClick = { viewModel.onEvent(Event.OpenChannel(channel)) },
                                                variant = ThreadChipVariant.Assist,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (hub.relatedThreads.isNotEmpty()) {
                            item(key = "hub-threads-title") {
                                Text(
                                    text = stringResource(Res.string.topic_hub_related_threads),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            items(hub.relatedThreads, key = { it.id }) { topic ->
                                TopicCard(
                                    topic = topic,
                                    onClick = { viewModel.onEvent(Event.OpenThread(topic.id)) },
                                    showChannelBadge = true,
                                )
                            }
                        } else {
                            item(key = "hub-empty") {
                                Text(
                                    text = stringResource(Res.string.topic_hub_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(MaterialTheme.spacing.lg),
                                )
                            }
                        }
                    }
                },
            )
        }
    }

    private companion object {
        const val MAX_FORUM_CHIPS = 6
    }
}

@Composable
private fun HubHeader(hub: TopicHub) {
    val spacing = MaterialTheme.spacing
    ThreadCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(spacing.lg),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text(
                text = hub.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (hub.description.isNotBlank()) {
                Text(
                    text = hub.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                hub.discussCount?.let { count ->
                    ThreadTag(
                        text = stringResource(Res.string.topic_hub_discuss, count.toString()),
                        tone = ThreadTone.Brand,
                    )
                }
                ThreadTag(
                    text = stringResource(Res.string.topic_hub_eyebrow),
                    tone = ThreadTone.Neutral,
                )
            }
        }
    }
}
