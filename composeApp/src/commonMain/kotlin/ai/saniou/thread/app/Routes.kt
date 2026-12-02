package ai.saniou.thread.app

import ai.saniou.coreui.composition.LocalForumSourceId
import ai.saniou.feature.feed.workflow.FeedViewModel
import ai.saniou.feature.feed.workflow.UnifiedFeedPage
import ai.saniou.forum.workflow.home.ChannelPage
import ai.saniou.forum.workflow.topicdetail.TopicDetailPage
import ai.saniou.forum.workflow.user.UserPage
import ai.saniou.reader.workflow.articledetail.ArticleDetailPage
import ai.saniou.reader.workflow.reader.ReaderPage
import ai.saniou.thread.feature.social.SocialDetailPage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.kodein.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow

/**
 * Voyager routes owned by the application shell.
 *
 * They stay in the shell package because they are navigation contracts, not
 * pages. `FeedTopicRoute` and `ForumUserRoute` are re-exported from the
 * historical `ai.saniou.thread` package in `App.kt` for feature modules.
 */
object ForumRoute : Screen {
    @Composable
    override fun Content() {
        ChannelPage().Content()
    }
}

object ReaderRoute : Screen {
    @Composable
    override fun Content() {
        ReaderPage().Content()
    }
}

object FeedRoute : Screen {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel: FeedViewModel = rememberScreenModel()
        UnifiedFeedPage(
            viewModel = viewModel,
            onOpenTopic = { topic ->
                navigator.push(FeedTopicRoute(topic.sourceId, topic.id))
            },
            onOpenArticle = { article ->
                navigator.push(ArticleDetailPage(article.id))
            },
            onOpenSocial = { post ->
                navigator.push(SocialDetailPage(post.sourceId, post.id))
            },
        )
    }
}

data class FeedTopicRoute(
    val sourceId: String,
    val topicId: String,
) : Screen {
    @Composable
    override fun Content() {
        CompositionLocalProvider(LocalForumSourceId provides sourceId) {
            TopicDetailPage(topicId).Content()
        }
    }
}

data class ForumUserRoute(val sourceId: String) : Screen {
    @Composable
    override fun Content() {
        CompositionLocalProvider(LocalForumSourceId provides sourceId) {
            UserPage().Content()
        }
    }
}
