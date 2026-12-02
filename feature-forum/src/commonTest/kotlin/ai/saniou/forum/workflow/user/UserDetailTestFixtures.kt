package ai.saniou.forum.workflow.user

import ai.saniou.thread.domain.model.SourceCapabilities
import ai.saniou.thread.domain.model.feed.AggregatedFeedPage
import ai.saniou.thread.domain.model.forum.Account
import ai.saniou.thread.domain.model.forum.Channel
import ai.saniou.thread.domain.model.forum.Comment
import ai.saniou.thread.domain.model.forum.Topic
import ai.saniou.thread.domain.model.user.LoginStrategy
import ai.saniou.thread.domain.repository.AccountRepository
import ai.saniou.thread.domain.repository.Source
import ai.saniou.thread.domain.repository.SourceRepository
import ai.saniou.thread.domain.repository.UserContentRepository
import ai.saniou.thread.domain.repository.UserRelationRepository
import ai.saniou.thread.domain.source.ProfileEditRequest
import ai.saniou.thread.domain.source.UserRelationProfile
import ai.saniou.thread.domain.usecase.user.FollowUserUseCase
import ai.saniou.thread.domain.usecase.user.GetUserRelationProfileUseCase
import ai.saniou.thread.domain.usecase.user.UnfollowUserUseCase
import ai.saniou.thread.domain.usecase.user.UpdateUserProfileUseCase
import ai.saniou.thread.domain.usecase.user.UploadUserPortraitUseCase
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Instant

internal const val DETAIL_SOURCE_ID = "tieba"
internal const val DETAIL_USER_HASH = "user-1"

internal fun testProfile(
    userId: String = DETAIL_USER_HASH,
    name: String = "bob",
    intro: String? = null,
    isFollowing: Boolean = false,
    sex: Int? = null,
): UserRelationProfile = UserRelationProfile(
    userId = userId,
    name = name,
    intro = intro,
    isFollowing = isFollowing,
    sex = sex,
)

internal class FakeUserContentRepository : UserContentRepository {
    val topicRequests = mutableListOf<Pair<String, String>>()
    val commentRequests = mutableListOf<Pair<String, String>>()

    override fun getUserTopics(sourceId: String, userId: String): Flow<PagingData<Topic>> {
        topicRequests += sourceId to userId
        return flowOf(PagingData.empty())
    }

    override fun getUserComments(sourceId: String, userId: String): Flow<PagingData<Comment>> {
        commentRequests += sourceId to userId
        return flowOf(PagingData.empty())
    }
}

internal class FakeUserRelationRepository : UserRelationRepository {
    var profileResult: Result<UserRelationProfile> = Result.success(testProfile())
    var followResult: Result<String> = Result.success("following")
    var unfollowResult: Result<String> = Result.success("unfollowed")
    var updateResult: Result<String> = Result.success("saved")
    var uploadResult: Result<String> = Result.success("uploaded")

    val profileCalls = mutableListOf<String>()
    val followed = mutableListOf<String>()
    val unfollowed = mutableListOf<String>()
    val updates = mutableListOf<ProfileEditRequest>()
    val uploads = mutableListOf<UploadCall>()

    data class UploadCall(
        val sourceId: String,
        val fileName: String,
        val contentType: String,
        val size: Int,
    )

    override suspend fun getProfile(sourceId: String, userId: String): Result<UserRelationProfile> {
        profileCalls += userId
        return profileResult
    }

    override suspend fun follow(sourceId: String, userId: String): Result<String> {
        followed += userId
        return followResult
    }

    override suspend fun unfollow(sourceId: String, userId: String): Result<String> {
        unfollowed += userId
        return unfollowResult
    }

    override suspend fun updateProfile(
        sourceId: String,
        request: ProfileEditRequest,
    ): Result<String> {
        updates += request
        return updateResult
    }

    override suspend fun uploadPortrait(
        sourceId: String,
        fileName: String,
        bytes: ByteArray,
        contentType: String,
    ): Result<String> {
        uploads += UploadCall(sourceId, fileName, contentType, bytes.size)
        return uploadResult
    }
}

internal fun detailTestSource(
    supportsUserFollow: Boolean = true,
    supportsProfileEdit: Boolean = true,
): Source = object : Source {
    override val id: String = DETAIL_SOURCE_ID
    override val name: String = "Tieba"
    override val isInitialized: Flow<Boolean> = flowOf(true)
    override val capabilities: SourceCapabilities = SourceCapabilities(
        supportsUserFollow = supportsUserFollow,
        supportsProfileEdit = supportsProfileEdit,
    )
    override val loginStrategy: LoginStrategy = LoginStrategy.Api(title = "test")

    override fun observeChannels(): Flow<List<Channel>> = flowOf(emptyList())
    override suspend fun fetchChannels(): Result<Unit> = Result.success(Unit)
    override suspend fun getTopicDetail(threadId: String, page: Int): Result<Topic> =
        Result.failure(UnsupportedOperationException("not used"))

    override fun getChannel(channelId: String): Flow<Channel?> = flowOf(null)
}

internal class FakeDetailSourceRepository(private val source: Source?) : SourceRepository {
    override suspend fun getAggregatedFeed(
        page: Int,
        sourceIds: Set<String>?,
    ): Result<AggregatedFeedPage> = Result.failure(UnsupportedOperationException("not used"))

    override fun getAvailableSources(): List<Source> = listOfNotNull(source)

    override fun observeAvailableSources(): Flow<List<Source>> = flowOf(getAvailableSources())

    override fun getSource(sourceId: String): Source? = source?.takeIf { it.id == sourceId }
}

internal class FakeDetailAccountRepository(private val current: Account?) : AccountRepository {
    override fun getCurrentAccounts(): Flow<List<Account>> = flowOf(listOfNotNull(current))

    override fun getAccounts(sourceId: String): Flow<List<Account>> = flowOf(listOfNotNull(current))

    override fun getCurrentAccount(sourceId: String): Flow<Account?> = flowOf(current)

    override suspend fun addAccount(account: Account) = Unit

    override suspend fun updateAccount(account: Account) = Unit

    override suspend fun deleteAccount(id: String) = Unit

    override suspend fun switchAccount(sourceId: String, id: String) = Unit
}

internal fun detailTestAccount(uid: String?): Account = Account(
    id = "account-1",
    sourceId = DETAIL_SOURCE_ID,
    alias = null,
    value = "cookie",
    uid = uid,
    avatar = null,
    extraData = null,
    sort = 0,
    isCurrent = true,
    lastUsedAt = Instant.fromEpochMilliseconds(0),
    createdAt = Instant.fromEpochMilliseconds(0),
)

internal fun relationDependencies(
    source: Source? = detailTestSource(),
    currentAccount: Account? = detailTestAccount(DETAIL_USER_HASH),
    relationRepository: FakeUserRelationRepository = FakeUserRelationRepository(),
): UserDetailRelationDependencies = UserDetailRelationDependencies(
    sourceId = DETAIL_SOURCE_ID,
    userHash = DETAIL_USER_HASH,
    sourceRepository = FakeDetailSourceRepository(source),
    accountRepository = FakeDetailAccountRepository(currentAccount),
    getProfile = GetUserRelationProfileUseCase(relationRepository),
    follow = FollowUserUseCase(relationRepository),
    unfollow = UnfollowUserUseCase(relationRepository),
)

internal fun profileDependencies(
    relationRepository: FakeUserRelationRepository = FakeUserRelationRepository(),
): UserDetailProfileDependencies = UserDetailProfileDependencies(
    sourceId = DETAIL_SOURCE_ID,
    updateProfile = UpdateUserProfileUseCase(relationRepository),
    uploadPortrait = UploadUserPortraitUseCase(relationRepository),
)

/** Seeded, editable state without any holder running. */
internal fun editableStore(
    profile: UserRelationProfile? = testProfile(),
): UserDetailStore = UserDetailStore(
    UserDetailUiState(
        userHash = DETAIL_USER_HASH,
        supportsProfileEdit = true,
        isSelf = true,
        profile = profile,
    ),
)
