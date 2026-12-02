package ai.saniou.reader.di

import ai.saniou.reader.workflow.articledetail.ArticleDetailViewModel
import ai.saniou.reader.workflow.reader.ReaderViewModel
import kotlin.time.Clock
import org.kodein.di.DI
import org.kodein.di.bindFactory
import org.kodein.di.bindProvider
import org.kodein.di.instance

val readerViewModelModule = DI.Module("readerViewModelModule") {
    bindProvider {
        ReaderViewModel(
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            instance(),
            // Epoch-millis clock for the workspace-session write; the composition root owns it.
            { Clock.System.now().toEpochMilliseconds() },
        )
    }
    bindFactory<String, ArticleDetailViewModel> { articleId: String ->
        ArticleDetailViewModel(
            articleId,
            instance(), // GetArticleUseCase
            instance(), // GetFeedSourceUseCase
            instance(), // ToggleArticleBookmarkUseCase
            instance(), // ContentGraphRepository
            instance()  // UpdateWorkspaceSessionUseCase
        )
    }
}
