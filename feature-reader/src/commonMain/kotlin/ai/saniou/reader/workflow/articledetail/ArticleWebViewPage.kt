package ai.saniou.reader.workflow.articledetail

import ai.saniou.coreui.atoms.ThreadIconButton
import ai.saniou.coreui.atoms.ThreadIconButtonVariant
import ai.saniou.coreui.state.toAppError
import ai.saniou.coreui.widgets.ThreadDetailScaffold
import ai.saniou.coreui.widgets.ThreadErrorState
import ai.saniou.coreui.widgets.ThreadLoadingState
import ai.saniou.thread.domain.model.reader.Article
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import org.kodein.di.compose.localDI
import org.kodein.di.direct
import org.kodein.di.factory
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewState
import com.multiplatform.webview.web.rememberWebViewStateWithHTMLData
import org.jetbrains.compose.resources.stringResource
import thread.feature_reader.generated.resources.Res
import thread.feature_reader.generated.resources.label_web_view
import thread.feature_reader.generated.resources.s_4d69dbdf62
import thread.feature_reader.generated.resources.s_76b3e684df

data class ArticleWebViewPage(val articleId: String) : Screen {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val di = localDI()
        val viewModel: ArticleDetailViewModel = rememberScreenModel(tag = articleId) {
            di.direct.factory<String, ArticleDetailViewModel>()(articleId)
        }
        val state by viewModel.state.collectAsState()

        ThreadDetailScaffold(
            title = state.feedSourceName ?: stringResource(Res.string.label_web_view),
            eyebrow = stringResource(Res.string.s_4d69dbdf62),
            subtitle = state.article?.title,
            onBack = navigator::pop,
            actions = {
                ThreadIconButton(
                    icon = Icons.Default.Refresh,
                    contentDescription = stringResource(Res.string.s_76b3e684df),
                    onClick = { viewModel.onEvent(ArticleDetailContract.Event.OnRetry) },
                    variant = ThreadIconButtonVariant.Ghost,
                )
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when {
                    state.isLoading -> ThreadLoadingState()
                    state.error != null -> ThreadErrorState(
                        error = state.error!!.toAppError(),
                        onRetry = { viewModel.onEvent(ArticleDetailContract.Event.OnRetry) },
                    )
                    state.article != null -> ArticleWebContent(state.article!!)
                }
            }
        }
    }
}

@Composable
private fun ArticleWebContent(article: Article) {
    val navigator = rememberWebViewNavigator()
    val rawContent = article.rawContent
    val state = if (rawContent.isNullOrBlank()) {
        rememberWebViewState(article.link)
    } else {
        rememberWebViewStateWithHTMLData(
            data = rawContent,
            baseUrl = article.link,
        )
    }
    WebView(
        state = state,
        navigator = navigator,
        modifier = Modifier.fillMaxSize(),
    )
}
