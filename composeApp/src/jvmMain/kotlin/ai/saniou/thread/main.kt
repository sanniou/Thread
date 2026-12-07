package ai.saniou.thread

import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import cafe.adriel.voyager.core.annotation.ExperimentalVoyagerApi
import com.multiplatform.webview.util.addTempDirectoryRemovalHook
import ai.saniou.thread.domain.reader.ReaderRefreshScheduler
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.ReaderRepository
import ai.saniou.thread.domain.inbox.NotificationInboxSync
import ai.saniou.thread.data.source.tieba.TiebaInboxSync
import ai.saniou.thread.domain.source.SourceCatalog
import ai.saniou.thread.data.cache.SourceCache
import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import ai.saniou.thread.db.table.forum.Topic
import ai.saniou.thread.db.table.forum.TopicListing
import ai.saniou.coreui.platform.AppEntryController
import ai.saniou.coreui.platform.AppEntrySource
import ai.saniou.thread.platform.DesktopBackgroundRefreshBridge
import ai.saniou.thread.platform.DesktopShareService
import ai.saniou.thread.platform.DesktopSystemNotificationService
import ai.saniou.thread.platform.DesktopUserDataFileService
import ai.saniou.thread.app.ShellBootstrapDependencies
import ai.saniou.thread.v2.app.PersistedRefreshGateV2
import ai.saniou.thread.v2.app.ThreadV2BackgroundRefreshCycle
import ai.saniou.thread.v2.desktop.DesktopNavTextStoreV2
import ai.saniou.thread.v2.desktop.DesktopWindowStateStoreV2
import ai.saniou.thread.v2.desktop.runThreadV2DesktopWindow
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.kodein.di.direct
import org.kodein.di.instance
import java.io.File

@OptIn(ExperimentalVoyagerApi::class)
fun main(args: Array<String>) {
    if ("--smoke-check" in args) {
        runDesktopStartupProbe()
        return
    }
    if ("--legacy-ui" !in args) {
        runThreadV2Window(args)
        return
    }
    val entryController = AppEntryController()
    enqueueLaunchArgs(entryController, args)
    application {
        addTempDirectoryRemovalHook()
        val windowState = rememberWindowState(
            position = WindowPosition(Alignment.Center),
            size = DpSize(1240.dp, 820.dp),
        )
        val attachmentPicker = remember { DesktopAttachmentPicker() }
        val shareService = remember { DesktopShareService() }
        val userDataFileService = remember { DesktopUserDataFileService() }
        val notificationService = remember { DesktopSystemNotificationService(entryController) }
        Window(
            onCloseRequest = ::exitApplication,
            title = "Thread · Forum & Reader",
            undecorated = false,
            state = windowState
        ) {
            App(
                attachmentPicker = attachmentPicker,
                appEntryController = entryController,
                shareService = shareService,
                userDataFileService = userDataFileService,
                systemNotificationService = notificationService,
                // App-owned bridge reuses the live DI graph for Reader + Social refresh.
                backgroundRefreshBridge = null,
            )
        }
    }
}

private fun runThreadV2Window(args: Array<String>) {
    // Both slots live next to the database in the app storage directory, so the
    // window can be sized before the DI graph and the schema exist.
    //
    // The graph is built here, not inside the window, because the platform refresh
    // bridge ticks the same repositories the composition uses: reader due refresh,
    // the server-notification sync and the Tieba inbox writer. Passing a bridge that
    // is not wired to the graph would be a timer that refreshes nothing.
    val di = createAppDi()
    val entryController = AppEntryController()
    // Same launch-arg grammar as the legacy path: URLs are entries, existing
    // .json/.txt files are import payloads. The controller is a buffered queue,
    // so enqueueing here (before the window composes) is delivered on first frame.
    enqueueLaunchArgs(entryController, args)
    val notificationService = DesktopSystemNotificationService(entryController)
    // The periodic refresh is gated on a persisted last-run timestamp, so a restart
    // does not immediately re-run the refresh the previous session just finished.
    val refreshGate = PersistedRefreshGateV2(
        settings = runCatching { di.direct.instance<SettingsRepository>() }.getOrNull(),
        intervalMillis = ShellBootstrapDependencies.DEFAULT_REFRESH_INTERVAL_MILLIS,
        now = { System.currentTimeMillis() },
    )
    val refreshCycle = ThreadV2BackgroundRefreshCycle(
        readerScheduler = di.direct.instance<ReaderRefreshScheduler>(),
        notificationSync = runCatching { di.direct.instance<NotificationInboxSync>() }.getOrNull(),
        refreshTiebaInbox = runCatching { di.direct.instance<TiebaInboxSync>() }.getOrNull()
            ?.let { sync -> { sync.refresh(maxPages = 1) } },
    )
    runThreadV2DesktopWindow(
        windowStore = DesktopWindowStateStoreV2(),
        navStore = DesktopNavTextStoreV2(),
        di = di,
        systemNotificationService = notificationService,
        backgroundRefreshBridge = DesktopBackgroundRefreshBridge(
            gate = refreshGate,
            onTick = { refreshCycle.refreshOnce() },
        ),
        appEntryController = entryController,
    )
}

/**
 * Shared launch-arg parsing for both desktop shells.
 *
 * URL arguments become [AppEntrySource.LAUNCH_ARG] entries; an existing
 * `.json`/`.txt` file is read and enqueued as a [AppEntrySource.FILE_IMPORT]
 * payload. The v2 router has no import surface yet, so that source is ignored
 * there with a visible reason instead of being parsed as a URL.
 */
private fun enqueueLaunchArgs(entryController: AppEntryController, args: Array<String>) {
    args.asSequence()
        .filter { it != "--smoke-check" }
        .forEach { arg ->
            when {
                arg.startsWith("thread://") || arg.startsWith("http://") || arg.startsWith("https://") ->
                    entryController.open(arg, AppEntrySource.LAUNCH_ARG)
                arg.endsWith(".json", ignoreCase = true) || arg.endsWith(".txt", ignoreCase = true) -> {
                    val file = File(arg)
                    if (file.isFile) {
                        runCatching { file.readText() }
                            .onSuccess { entryController.open(it, AppEntrySource.FILE_IMPORT) }
                    }
                }
            }
        }
}

internal fun runDesktopStartupProbe() {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    Database.Schema.synchronous().create(driver)
    val database = createDatabase(driver)
    runBlocking { seedOfflineWorkspace(database) }
    val di = createAppDi(database)
    try {
        val catalog = di.direct.instance<SourceCatalog>()
        val sourceIds = catalog.descriptors.value.mapTo(sortedSetOf()) { it.id }
        require(sourceIds.containsAll(listOf("nmb", "tieba", "discourse"))) {
            "Desktop runtime catalog is incomplete: $sourceIds"
        }
        runBlocking {
            val article = requireNotNull(di.direct.instance<ReaderRepository>().getArticle("probe-article"))
            require(article.isRead && article.isBookmarked && article.content == "Available offline")
            val topic = di.direct.instance<SourceCache>().observeTopic("tieba", "probe-topic").first()
            require(topic.title == "Cached forum topic" && topic.content == "Available offline")
        }
        di.direct.instance<ReaderRefreshScheduler>().stop()
        println("Thread Desktop offline startup probe passed: ${sourceIds.joinToString()}")
    } finally {
        driver.close()
    }
}

private suspend fun seedOfflineWorkspace(database: Database) {
    database.keyValueQueries.insertKeyValue("current_source_id", "tieba")
    database.feedSourceQueries.insertFeedSource(
        id = "probe-feed",
        name = "Offline Feed",
        url = "https://fixture.thread.test/feed.xml",
        type = "RSS",
        description = "Seeded by the startup probe",
        iconUrl = null,
        lastUpdate = 1,
        selectorConfig = "{}",
        autoRefresh = 0,
        refreshInterval = 3_600_000,
    )
    database.articleQueries.insertArticle(
        id = "probe-article",
        feedSourceId = "probe-feed",
        title = "Cached reader article",
        description = "Offline summary",
        content = "Available offline",
        link = "https://fixture.thread.test/article",
        author = "Thread",
        publishDate = 2,
        isRead = 1,
        isBookmarked = 1,
        imageUrl = null,
        rawContent = "<p>Available offline</p>",
    )
    database.topicQueries.upsertTopic(
        Topic(
            id = "probe-topic",
            sourceId = "tieba",
            channelId = "probe-channel",
            commentCount = 0,
            authorId = "probe-author",
            authorName = "Thread",
            title = "Cached forum topic",
            content = "Available offline",
            summary = "Offline summary",
            agreeCount = 1,
            disagreeCount = 0,
            isCollected = false,
            createdAt = 1,
            lastReplyAt = 2,
            lastVisitedAt = null,
            lastViewedCommentId = null,
        )
    )
    database.topicQueries.upsertTopicListing(
        TopicListing(
            sourceId = "tieba",
            topicId = "probe-topic",
            listType = "channel",
            listId = "probe-channel",
            page = 1,
            receiveDate = 2,
            receiveOrder = 1,
        )
    )
}
