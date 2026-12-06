package ai.saniou.thread.data.source.discourse

import ai.saniou.thread.data.contract.CONTRACT_BASE_URL
import ai.saniou.thread.data.contract.FixtureExchange
import ai.saniou.thread.data.contract.KtorfitContract
import ai.saniou.thread.data.contract.discourseKtorfitContract
import ai.saniou.thread.data.paging.PagingFamily
import ai.saniou.thread.data.source.discourse.remote.DiscourseApi
import ai.saniou.thread.data.source.discourse.remote.createDiscourseApi
import ai.saniou.thread.domain.model.source.SourceType

/**
 * Harness shared by the profile-extras contract tests.
 *
 * The follow/pending routes and the plugin-slice routes live in different test classes (one API
 * surface each), but they all need the same context/family wiring, so it is built once here.
 */
internal fun discourseExtrasContract(vararg exchanges: FixtureExchange): KtorfitContract =
    discourseKtorfitContract(*exchanges)

internal val KtorfitContract.extrasApi: DiscourseApi get() = ktorfit.createDiscourseApi()

internal fun KtorfitContract.extrasContext(): DiscourseConnectorContext = DiscourseConnectorContext(
    api = extrasApi,
    sourceId = "forum",
    sourceName = "Forum",
    baseUrl = CONTRACT_BASE_URL,
)

internal fun KtorfitContract.extrasFamily(): PagingFamily =
    PagingFamily.of("forum", SourceType.DISCOURSE)

internal fun KtorfitContract.extrasUserProfile(): DiscourseUserProfileConnector =
    DiscourseUserProfileConnector(context = extrasContext(), family = extrasFamily())

internal fun KtorfitContract.extrasUserRelation(): DiscourseUserRelationConnector =
    DiscourseUserRelationConnector(extrasContext())
