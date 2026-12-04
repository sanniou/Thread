package ai.saniou.thread.domain.di

import ai.saniou.thread.domain.usecase.bookmark.AddBookmarkUseCase
import ai.saniou.thread.domain.usecase.bookmark.GetBookmarksUseCase
import ai.saniou.thread.domain.usecase.bookmark.GetTagsUseCase
import ai.saniou.thread.domain.usecase.bookmark.IsBookmarkedUseCase
import ai.saniou.thread.domain.usecase.bookmark.RemoveBookmarkUseCase
import ai.saniou.thread.domain.usecase.channel.GetFavoriteChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelDetailUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelNameUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelsUseCase
import ai.saniou.thread.domain.usecase.channel.GetChannelTopicsPagingUseCase
import ai.saniou.thread.domain.usecase.channel.GetForumRulesUseCase
import ai.saniou.thread.domain.usecase.channel.SignChannelUseCase
import ai.saniou.thread.domain.usecase.channel.SignFavoriteChannelsUseCase
import ai.saniou.thread.domain.usecase.block.AddContentBlockUseCase
import ai.saniou.thread.domain.usecase.block.ObserveContentBlocksUseCase
import ai.saniou.thread.domain.usecase.block.RemoveContentBlockUseCase
import ai.saniou.thread.domain.usecase.history.AddHistoryUseCase
import ai.saniou.thread.domain.usecase.history.GetHistoryUseCase
import ai.saniou.thread.domain.usecase.feed.GetTimelineUseCase
import ai.saniou.thread.domain.usecase.feed.RefreshTimelineUseCase
import ai.saniou.thread.domain.usecase.feed.GetAggregatedFeedUseCase
import ai.saniou.thread.domain.usecase.notice.GetNoticeUseCase
import ai.saniou.thread.domain.usecase.notice.MarkNoticeAsReadUseCase
import ai.saniou.thread.domain.usecase.post.CreateReplyUseCase
import ai.saniou.thread.domain.usecase.post.CreateThreadUseCase
import ai.saniou.thread.domain.usecase.post.GetReferenceUseCase
import ai.saniou.thread.domain.usecase.post.ToggleFavoriteUseCase
import ai.saniou.thread.domain.usecase.post.UpvoteTopicUseCase
import ai.saniou.thread.domain.usecase.post.DownvoteTopicUseCase
import ai.saniou.thread.domain.usecase.post.SubmitNotInterestedUseCase
import ai.saniou.thread.domain.usecase.user.FollowUserUseCase
import ai.saniou.thread.domain.usecase.user.GetUserRelationProfileUseCase
import ai.saniou.thread.domain.usecase.user.UnfollowUserUseCase
import ai.saniou.thread.domain.usecase.user.UpdateUserProfileUseCase
import ai.saniou.thread.domain.usecase.user.UploadUserPortraitUseCase
import ai.saniou.thread.domain.usecase.post.GetPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.SavePostDraftUseCase
import ai.saniou.thread.domain.usecase.post.DiscardPostDraftUseCase
import ai.saniou.thread.domain.usecase.post.ObservePostDraftsUseCase
import ai.saniou.thread.domain.usecase.activity.ObserveActivityCenterUseCase
import ai.saniou.thread.domain.usecase.activity.ExecuteProductActionUseCase
import ai.saniou.thread.domain.usecase.activity.ClearCompletedActivitiesUseCase
import ai.saniou.thread.domain.usecase.settings.GetSettingsUseCase
import ai.saniou.thread.domain.usecase.settings.SaveSettingsUseCase
import ai.saniou.thread.domain.usecase.source.GetAvailableSourcesUseCase
import ai.saniou.thread.domain.usecase.source.ObserveSourceDescriptorsUseCase
import ai.saniou.thread.domain.usecase.source.RemoveSourceDescriptorUseCase
import ai.saniou.thread.domain.usecase.source.SetSourceEnabledUseCase
import ai.saniou.thread.domain.usecase.source.UpsertSourceDescriptorUseCase
import ai.saniou.thread.domain.usecase.subscription.GetSubscriptionFeedUseCase
import ai.saniou.thread.domain.usecase.subscription.GetActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.IsSubscribedUseCase
import ai.saniou.thread.domain.usecase.subscription.ObserveActiveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.SaveSubscriptionKeyUseCase
import ai.saniou.thread.domain.usecase.subscription.SyncLocalSubscriptionsUseCase
import ai.saniou.thread.domain.usecase.subscription.ToggleSubscriptionUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicDetailUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicImagesUseCase
import ai.saniou.thread.domain.usecase.thread.FetchTopicImagePageUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicCommentsUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastAccessTimeUseCase
import ai.saniou.thread.domain.usecase.thread.UpdateTopicLastReadCommentIdUseCase
import ai.saniou.thread.domain.usecase.reader.AddFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.GetArticlesUseCase
import ai.saniou.thread.domain.usecase.reader.DeleteFeedSourceUseCase
import ai.saniou.thread.domain.usecase.reader.*
import ai.saniou.thread.domain.usecase.thread.GetSubCommentsUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicCommentsPagerUseCase
import ai.saniou.thread.domain.usecase.thread.GetTopicMetadataUseCase
import ai.saniou.thread.domain.usecase.user.LoginSourceUseCase
import ai.saniou.thread.domain.usecase.refresh.ObserveRefreshDiagnosticsUseCase
import ai.saniou.thread.domain.usecase.sync.*
import ai.saniou.thread.domain.usecase.social.*
import ai.saniou.thread.domain.usecase.search.SearchLocalContentUseCase
import ai.saniou.thread.domain.usecase.operations.ClearSourceDiagnosticUseCase
import ai.saniou.thread.domain.usecase.operations.ObserveOperationsUseCase
import ai.saniou.thread.domain.usecase.operations.ExportDiagnosticUseCase
import ai.saniou.thread.domain.usecase.operations.BuildProductCommandsUseCase
import ai.saniou.thread.domain.usecase.workspace.ObserveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.SaveWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.UpdateWorkspaceSessionUseCase
import ai.saniou.thread.domain.usecase.workspace.ValidateRestorableContentUseCase
import org.kodein.di.DI
import org.kodein.di.bindProvider
import org.kodein.di.instance

val domainModule = DI.Module("domainModule") {

    // Unified feed
    bindProvider { GetTimelineUseCase(instance()) }
    bindProvider { RefreshTimelineUseCase(instance()) }
    bindProvider { ObserveSocialSourcesUseCase(instance()) }
    bindProvider { SaveSocialSourceUseCase(instance()) }
    bindProvider { RemoveSocialSourceUseCase(instance()) }
    bindProvider { LoadOlderSocialTimelineUseCase(instance()) }
    bindProvider { InteractWithSocialPostUseCase(instance()) }
    bindProvider { GetSocialPostUseCase(instance()) }
    bindProvider { GetAggregatedFeedUseCase(instance()) }
    bindProvider { ObserveRefreshDiagnosticsUseCase(instance()) }
    bindProvider { SearchLocalContentUseCase(instance()) }
    bindProvider { ai.saniou.thread.domain.usecase.search.GetSearchSuggestionsUseCase(instance()) }
    bindProvider { ObserveOperationsUseCase(instance()) }
    bindProvider { ClearSourceDiagnosticUseCase(instance()) }
    bindProvider { ExportDiagnosticUseCase(instance()) }
    bindProvider { BuildProductCommandsUseCase() }
    bindProvider { ObserveWorkspaceSessionUseCase(instance()) }
    bindProvider { SaveWorkspaceSessionUseCase(instance()) }
    bindProvider { UpdateWorkspaceSessionUseCase(instance()) }
    bindProvider { ValidateRestorableContentUseCase(instance()) }
    bindProvider { GetPostDraftUseCase(instance()) }
    bindProvider { SavePostDraftUseCase(instance()) }
    bindProvider { DiscardPostDraftUseCase(instance()) }
    bindProvider { ObservePostDraftsUseCase(instance()) }
    bindProvider { ObserveActivityCenterUseCase(instance()) }
    bindProvider { ExecuteProductActionUseCase(instance()) }
    bindProvider { ClearCompletedActivitiesUseCase(instance()) }

    // Reader
    bindProvider { GetFeedSourcesUseCase(instance()) }
    bindProvider { GetArticleUseCase(instance()) }
    bindProvider { GetArticlesUseCase(instance()) }
    bindProvider { AddFeedSourceUseCase(instance()) }
    bindProvider { UpdateFeedSourceUseCase(instance()) }
    bindProvider { DeleteFeedSourceUseCase(instance()) }
    bindProvider { MarkArticleAsReadUseCase(instance()) }
    bindProvider { RefreshFeedSourceUseCase(instance()) }
    bindProvider { RefreshAllFeedsUseCase(instance()) }
    bindProvider { ToggleArticleBookmarkUseCase(instance(), instance()) }
    bindProvider { SetArticleBookmarkUseCase(instance(), instance()) }
    bindProvider { GetFeedSourceUseCase(instance()) }
    bindProvider { ExportReaderSubscriptionsUseCase(instance()) }
    bindProvider { ImportReaderSubscriptionsUseCase(instance()) }
    bindProvider { ObserveReaderSchedulerUseCase(instance()) }
    bindProvider { RefreshDueReaderFeedsUseCase(instance()) }

    // User data sync
    bindProvider { ExportUserDataUseCase(instance()) }
    bindProvider { ImportUserDataUseCase(instance()) }
    bindProvider { ObserveWebDavConfigUseCase(instance()) }
    bindProvider { SaveWebDavConfigUseCase(instance()) }
    bindProvider { BackupToWebDavUseCase(instance()) }
    bindProvider { RestoreFromWebDavUseCase(instance()) }

    // Subscription
    bindProvider { GetSubscriptionFeedUseCase(instance()) }

    // Forum
    bindProvider { GetAvailableSourcesUseCase(instance()) }
    bindProvider { ObserveSourceDescriptorsUseCase(instance()) }
    bindProvider { UpsertSourceDescriptorUseCase(instance()) }
    bindProvider { SetSourceEnabledUseCase(instance()) }
    bindProvider { RemoveSourceDescriptorUseCase(instance()) }
    bindProvider { GetChannelsUseCase(instance()) }
    bindProvider { GetFavoriteChannelsUseCase(instance()) }
    bindProvider { GetChannelTopicsPagingUseCase(instance()) }
    bindProvider { ai.saniou.thread.domain.usecase.channel.SetChannelFallbackModeUseCase(instance()) }
    bindProvider { GetChannelNameUseCase(instance()) }
    bindProvider { GetChannelDetailUseCase(instance()) }
    bindProvider { SignChannelUseCase(instance()) }
    bindProvider { SignFavoriteChannelsUseCase(instance()) }
    bindProvider { GetForumRulesUseCase(instance()) }
    bindProvider { ai.saniou.thread.domain.usecase.channel.GetForumDetailUseCase(instance()) }

    // Thread
    bindProvider { GetTopicDetailUseCase(instance()) }
    bindProvider { GetTopicCommentsPagerUseCase(instance()) }
    bindProvider { GetSubCommentsUseCase(instance()) }
    bindProvider { GetTopicMetadataUseCase(instance()) }
    bindProvider { GetTopicCommentsUseCase(instance()) }
    bindProvider { GetTopicImagesUseCase(instance()) }
    bindProvider { FetchTopicImagePageUseCase(instance()) }
    bindProvider { UpdateTopicLastAccessTimeUseCase(instance(), instance()) }
    bindProvider { UpdateTopicLastReadCommentIdUseCase(instance()) }
    bindProvider { ai.saniou.thread.domain.usecase.thread.GetTopicHubUseCase(instance()) }

    // Post
    bindProvider { CreateThreadUseCase(instance()) }
    bindProvider { CreateReplyUseCase(instance()) }
    bindProvider { GetReferenceUseCase(instance()) }
    bindProvider { ToggleFavoriteUseCase(instance()) }
    bindProvider { UpvoteTopicUseCase(instance()) }
    bindProvider { DownvoteTopicUseCase(instance()) }
    bindProvider { SubmitNotInterestedUseCase(instance()) }
    bindProvider { ai.saniou.thread.domain.usecase.post.PrepareReportUseCase(instance()) }

    // User relation
    bindProvider { GetUserRelationProfileUseCase(instance()) }
    bindProvider { FollowUserUseCase(instance()) }
    bindProvider { UnfollowUserUseCase(instance()) }
    bindProvider { UpdateUserProfileUseCase(instance()) }
    bindProvider { UploadUserPortraitUseCase(instance()) }

    // Bookmark
    bindProvider { GetBookmarksUseCase(instance()) }
    bindProvider { GetTagsUseCase(instance()) }
    bindProvider { AddBookmarkUseCase(instance()) }
    bindProvider { RemoveBookmarkUseCase(instance()) }
    bindProvider { IsBookmarkedUseCase(instance()) }

    // Subscription
    bindProvider { ToggleSubscriptionUseCase(instance()) }
    bindProvider { IsSubscribedUseCase(instance()) }
    bindProvider { SyncLocalSubscriptionsUseCase(instance()) }
    bindProvider { GetActiveSubscriptionKeyUseCase(instance()) }
    bindProvider { SaveSubscriptionKeyUseCase(instance()) }
    bindProvider { ObserveActiveSubscriptionKeyUseCase(instance()) }

    // User
    bindProvider { LoginSourceUseCase(instance()) }

    // Notice
    bindProvider { GetNoticeUseCase(instance()) }
    bindProvider { MarkNoticeAsReadUseCase(instance()) }

    // History
    bindProvider { GetHistoryUseCase(instance()) }
    bindProvider { AddHistoryUseCase(instance()) }

    // Content block (local mute/keyword)
    bindProvider { ObserveContentBlocksUseCase(instance()) }
    bindProvider { AddContentBlockUseCase(instance()) }
    bindProvider { RemoveContentBlockUseCase(instance()) }

    // Settings
    bindProvider { GetSettingsUseCase(instance()) }
    bindProvider { SaveSettingsUseCase(instance()) }

}
