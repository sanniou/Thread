package ai.saniou.thread.feature

import ai.saniou.coreui.theme.ThreadTheme
import ai.saniou.thread.createAppDi
import ai.saniou.thread.data.database.createDatabase
import ai.saniou.thread.db.Database
import androidx.compose.runtime.Composable
import androidx.paging.PagingSource
import androidx.paging.PagingState
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.Navigator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.kodein.di.DI
import org.kodein.di.compose.withDI

/**
 * Composition harness for page smoke tests.
 *
 * Builds the production DI graph against an in-memory SQLite database and lets a test
 * replace the repositories the page's use cases resolve. Production screens are then
 * composed unchanged through a real Voyager [Navigator]; no ViewModel/behavior is faked.
 */
internal fun testAppDi(
    overrides: DI.MainBuilder.() -> Unit = {},
): DI {
    val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    Database.Schema.synchronous().create(driver)
    val base = createAppDi(createDatabase(driver))
    return DI {
        extend(base)
        overrides()
    }
}

@Composable
internal fun PageTestHost(
    di: DI,
    page: Screen,
    extra: @Composable () -> Unit = {},
) {
    ThreadTheme(darkTheme = false, reducedMotion = true) {
        withDI(di) {
            Navigator(page) { navigator -> navigator.lastItem.Content() }
            extra()
        }
    }
}

internal class StaticPagingSource<T : Any>(
    private val items: List<T>,
) : PagingSource<Int, T>() {
    override fun getRefreshKey(state: PagingState<Int, T>): Int? = null

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, T> =
        LoadResult.Page(data = items, prevKey = null, nextKey = null)
}

internal fun <T> staticFlow(value: T): Flow<T> = flowOf(value)
