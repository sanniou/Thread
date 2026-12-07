package ai.saniou.thread.v2.settings

import ai.saniou.coreui.v2.content.BodyEmojiSizeV2
import ai.saniou.coreui.v2.theme.ThreadAccentV2
import ai.saniou.coreui.v2.theme.ThreadDensityV2
import ai.saniou.coreui.v2.theme.ThreadFontFamilyV2
import ai.saniou.coreui.v2.theme.ThreadNavLayoutV2
import ai.saniou.coreui.v2.theme.ThreadThemeModeV2
import ai.saniou.thread.domain.model.settings.AppearancePreferences
import ai.saniou.thread.domain.model.consent.ThirdPartyService
import ai.saniou.thread.network.doh.DohHealthSnapshot
import androidx.compose.runtime.Immutable

/** One catalog row in Settings -> Sources. Read-only: no enable toggle is exposed here. */
@Immutable
data class SourceSettingV2(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    /** Human-readable capability labels derived from real [ai.saniou.thread.domain.model.SourceCapabilities]. */
    val capabilities: List<String> = emptyList(),
) {
    init {
        require(id.isNotBlank()) { "Source setting needs an id" }
        require(name.isNotBlank()) { "Source setting needs a name" }
    }
}

/**
 * The appearance values the v2 shell and reading pages actually consume.
 *
 * [themeMode], [density] and [reducedMotion] drive the shell theme;
 * [fontScale] is the persisted type scale handed to `ThreadThemeV2`;
 * [readerWidthDp]/[readerLineHeight] are the persisted reading measure handed to
 * article pages through `LocalReadingMeasureV2`. [fontFamily] and [accent] are the
 * token-set style the theme channel paints ([ThreadThemeStyleStoreV2]). Defaults
 * match the v2 page design (720dp measure, 1.65 line height, stock stacks, indigo)
 * so hosts without a store keep their old look.
 */
@Immutable
data class SettingsAppearanceV2(
    val themeMode: ThreadThemeModeV2 = ThreadThemeModeV2.Paper,
    val density: ThreadDensityV2 = ThreadDensityV2.Comfortable,
    val reducedMotion: Boolean = false,
    val fontScale: Float = 1f,
    val readerWidthDp: Int = 720,
    val readerLineHeight: Float = 1.65f,
    val fontFamily: ThreadFontFamilyV2 = ThreadFontFamilyV2.System,
    val accent: ThreadAccentV2 = ThreadAccentV2.Default,
    /** 导航布局: auto / rail / bottom bar; pane count never follows this. */
    val navLayout: ThreadNavLayoutV2 = ThreadNavLayoutV2.Auto,
    /** Persisted destination ids in the reader's order; empty means the authored order. */
    val navOrder: List<String> = emptyList(),
    /** 阅读 -> 图片 / 视频 / 链接预览 / 表情大小 / 中英空格. */
    val showImages: Boolean = true,
    val showVideo: Boolean = true,
    val showLinkPreviews: Boolean = true,
    val emojiSize: BodyEmojiSizeV2 = BodyEmojiSizeV2.Normal,
    val panguSpacing: Boolean = false,
    /** 行为 -> 树形话题默认展开 / 回复自动加载. */
    val nestedTreeDefaultExpanded: Boolean = false,
    val nestedTreeAutoLoad: Boolean = true,
    /** 导航 -> 快捷键 overrides; empty means the shell table's defaults. */
    val shortcutOverrides: Map<String, String> = emptyMap(),
    /** 外观 -> 窗口不透明度 0.70..1.0; 1.0 paints the opaque window. */
    val windowOpacity: Float = 1f,
) {
    companion object {
        val Default: SettingsAppearanceV2 = SettingsAppearanceV2()
    }
}

/** Immutable pair restored when a save fails. */
@Immutable
data class SettingsSnapshotV2(
    val preferences: AppearancePreferences = AppearancePreferences(),
    val themeSelection: ThemeChoiceV2 = ThemeChoiceV2.System,
)

/** Inline save/reset result; the page renders it as a small banner, never a toast. */
sealed interface SettingsFeedbackV2 {
    val isError: Boolean

    data object Saved : SettingsFeedbackV2 {
        override val isError: Boolean = false
    }

    data object Reset : SettingsFeedbackV2 {
        override val isError: Boolean = false
    }

    data class Failed(val message: String) : SettingsFeedbackV2 {
        override val isError: Boolean = true
    }
}

/**
 * One immutable Settings state.
 *
 * [preferences] is the domain truth that is written through
 * [SettingsDependenciesV2.save]. [themeSelection] is the v2 presentation
 * selection; it is derived from [preferences] (including SYSTEM, which
 * [ThemeChoiceV2] persists as `ThemeMode.SYSTEM`).
 *
 * [appearance] cannot resolve [ThemeChoiceV2.System] without the platform
 * preference, so the composition root calls [appearanceFor] with
 * `isSystemInDarkTheme()`. [appearance] alone paints the light palette and exists
 * for previews and slice tests.
 *
 * [lastSaved] is the last snapshot confirmed by the repository. A failed save
 * restores it, so rapid stepper edits cannot leave an unconfirmed value on screen.
 *
 * [network] is the independent network slice (DoH provider, CDN flags). It keeps its
 * own revision, dirty/saving flags and rollback floor: a failed network save must not
 * revert an appearance edit and vice versa.
 *
 * [backup] and [storage] are independent slices for the same reason: a failed WebDAV
 * write or a failed cache clear must not repaint (or roll back) anything else on the
 * page. Their state and events live in SettingsBackupV2.kt / SettingsStorageV2.kt.
 */
@Immutable
data class SettingsStateV2(
    val preferences: AppearancePreferences = AppearancePreferences(),
    val themeSelection: ThemeChoiceV2 = ThemeChoiceV2.System,
    val lastSaved: SettingsSnapshotV2 = SettingsSnapshotV2(),
    val revision: Long = 0L,
    val saving: Boolean = false,
    val loaded: Boolean = false,
    val sources: List<SourceSettingV2> = emptyList(),
    val sourcesLoaded: Boolean = false,
    val sourcesLoading: Boolean = false,
    val sourceError: String? = null,
    val showResetConfirm: Boolean = false,
    val feedback: SettingsFeedbackV2? = null,
    val network: NetworkStateV2 = NetworkStateV2(),
    /** 图片来源 (CDN) slice: consent, per-source hosts and their probe results. */
    val cdn: CdnStateV2 = CdnStateV2(),
    /** 网络诊断 slice: bounded request log, DoH cache, per-source health. */
    val diagnostics: NetworkDiagnosticsV2 = NetworkDiagnosticsV2(),
    /** 备份与恢复 slice: its own revision, rollback floor and banner. */
    val backup: SettingsBackupV2 = SettingsBackupV2(),
    /** 存储 slice: measured sizes plus the in-flight clear. */
    val storage: SettingsStorageV2 = SettingsStorageV2(),
    /** 屏蔽规则 slice: rule list, new-rule draft and the hide mode. */
    val block: SettingsBlockV2 = SettingsBlockV2(),
    /** Hub navigation: the search query and the section shown in the detail pane. */
    val hub: SettingsHubV2 = SettingsHubV2(),
    /** 第三方服务 slice: the catalog, the stored decisions and the pending answer. */
    val consent: SettingsConsentV2 = SettingsConsentV2(),
) {
    val appearance: SettingsAppearanceV2
        get() = appearanceFor(systemDark = false)

    /**
     * The appearance the shell paints. [systemDark] is the platform preference the
     * composition root reads; it only changes the result for [ThemeChoiceV2.System].
     */
    fun appearanceFor(systemDark: Boolean): SettingsAppearanceV2 =
        SettingsAppearanceV2(
            themeMode = themeSelection.resolve(systemDark),
            density = SettingsAppearanceMapperV2.density(preferences.density),
            reducedMotion = SettingsAppearanceMapperV2.reducedMotion(preferences.motionMode),
            fontScale = SettingsAppearanceMapperV2.clampFontScale(preferences.fontScale),
            readerWidthDp = SettingsAppearanceMapperV2.clampReaderWidthDp(preferences.readerWidthDp),
            readerLineHeight =
                SettingsAppearanceMapperV2.clampReaderLineHeight(preferences.readerLineHeight),
            fontFamily = SettingsAppearanceMapperV2.fontFamily(preferences.fontFamily),
            accent = SettingsAppearanceMapperV2.accent(preferences.accent),
        )

    val fontScalePercent: Int
        get() = SettingsAppearanceMapperV2.fontScalePercent(preferences.fontScale)

    val readerWidthDp: Int
        get() = SettingsAppearanceMapperV2.clampReaderWidthDp(preferences.readerWidthDp)

    val readerLineHeightPercent: Int
        get() = SettingsAppearanceMapperV2.readerLineHeightPercent(preferences.readerLineHeight)

    /** Controls stay inert until the first real preference emission lands. */
    val controlsEnabled: Boolean
        get() = loaded
}

/** Every Settings intent; all mutations go through [SettingsReducerV2]. */
sealed interface SettingsEventV2 {
    data class PreferencesLoaded(val preferences: AppearancePreferences) : SettingsEventV2
    data class PreferencesFailed(val message: String) : SettingsEventV2

    data class ThemeSelected(val theme: ThemeChoiceV2) : SettingsEventV2
    data class DensitySelected(val density: ThreadDensityV2) : SettingsEventV2
    data class MotionSelected(val reducedMotion: Boolean) : SettingsEventV2
    data class FontScaleStep(val direction: Int) : SettingsEventV2
    data class ReaderWidthStep(val direction: Int) : SettingsEventV2
    data class ReaderLineHeightStep(val direction: Int) : SettingsEventV2
    data class FontFamilySelected(val fontFamily: ThreadFontFamilyV2) : SettingsEventV2
    data class AccentSelected(val accent: ThreadAccentV2) : SettingsEventV2

    /** 导航: layout, order and rebindable chords. */
    data class NavLayoutSelected(val layout: ThreadNavLayoutV2) : SettingsEventV2
    data class NavOrderMoved(val destinationId: String, val direction: Int) : SettingsEventV2

    /** 阅读: post content display. */
    data class ShowImagesChanged(val show: Boolean) : SettingsEventV2
    data class ShowVideoChanged(val show: Boolean) : SettingsEventV2
    data class LinkPreviewsChanged(val show: Boolean) : SettingsEventV2
    data class EmojiSizeSelected(val size: BodyEmojiSizeV2) : SettingsEventV2
    data class PanguSpacingChanged(val enabled: Boolean) : SettingsEventV2

    /** 行为: nested-tree defaults. */
    data class NestedTreeDefaultChanged(val expanded: Boolean) : SettingsEventV2
    data class NestedTreeAutoLoadChanged(val enabled: Boolean) : SettingsEventV2

    /**
     * 快捷键: rebind one row. [actionId] is [ai.saniou.thread.v2.shell.WorkbenchShortcutIdV2.stableId];
     * [slot] is the destination slot or null for a whole action; [chordSpec] is
     * `WorkbenchShortcutsV2.encodeV2`. A conflicting chord is rejected by the reducer.
     */
    data class ShortcutRebindRequested(
        val actionId: String,
        val slot: Int?,
        val chordSpec: String,
    ) : SettingsEventV2

    /**
     * Removes overrides for one action (all its slots), one destination slot, or every
     * override when [actionId] is null.
     */
    data class ShortcutResetRequested(
        val actionId: String? = null,
        val slot: Int? = null,
    ) : SettingsEventV2

    /** 外观 -> window opacity; [direction] is +1/-1. */
    data class WindowOpacityStep(val direction: Int) : SettingsEventV2

    data object SourcesRequested : SettingsEventV2
    data class SourcesLoaded(val sources: List<SourceSettingV2>) : SettingsEventV2
    data class SourcesFailed(val message: String) : SettingsEventV2

    /** Network slice: load once, then discrete saves plus explicit text commits. */
    data object NetworkRequested : SettingsEventV2
    data class NetworkLoaded(val settings: NetworkSettingsV2) : SettingsEventV2
    data class NetworkLoadFailed(val message: String) : SettingsEventV2

    data class DohProviderSelected(val provider: NetworkDohProviderV2) : SettingsEventV2
    data class DohCustomUrlChanged(val value: String) : SettingsEventV2
    data object DohCustomUrlCommitted : SettingsEventV2

    data class ImageCdnToggled(val enabled: Boolean) : SettingsEventV2
    data class ImageCdnBaseChanged(val value: String) : SettingsEventV2
    data object ImageCdnBaseCommitted : SettingsEventV2

    data class ProxyTypeSelected(val type: NetworkProxyTypeV2) : SettingsEventV2
    data class ProxyHostChanged(val value: String) : SettingsEventV2
    data class ProxyPortChanged(val value: String) : SettingsEventV2
    data class ProxyUsernameChanged(val value: String) : SettingsEventV2
    data class ProxyPasswordChanged(val value: String) : SettingsEventV2
    data object ProxyCommitted : SettingsEventV2

    data object ProxyTestRequested : SettingsEventV2
    data class ProxyTestSucceeded(val token: Long, val result: ProxyTestResultV2) : SettingsEventV2
    data class ProxyTestFailed(val token: Long, val message: String) : SettingsEventV2

    data class ConnectTimeoutSelected(val millis: Long) : SettingsEventV2
    data class RequestTimeoutSelected(val millis: Long) : SettingsEventV2
    data class SourceTimeoutSelected(val sourceId: String, val millis: Long) : SettingsEventV2
    data class RateConcurrencySelected(val value: Int) : SettingsEventV2
    data class RateWindowSelected(val value: Int) : SettingsEventV2

    /** Emitted by the store from the shared resolver's health flow, not by the page. */
    data class EngineHealthChanged(val snapshot: DohHealthSnapshot) : SettingsEventV2

    data object TestDohRequested : SettingsEventV2
    data class TestDohSucceeded(val token: Long, val result: DohTestResult) : SettingsEventV2
    data class TestDohFailed(val token: Long, val message: String) : SettingsEventV2

    data class NetworkSaveSucceeded(
        val revision: Long,
        val saved: NetworkSettingsV2,
    ) : SettingsEventV2

    data class NetworkSaveFailed(val revision: Long, val message: String?) : SettingsEventV2

    data object DismissNetworkFeedback : SettingsEventV2

    data object RequestReset : SettingsEventV2
    data object CancelReset : SettingsEventV2
    data object ConfirmReset : SettingsEventV2

    data class SaveSucceeded(
        val revision: Long,
        val saved: SettingsSnapshotV2,
    ) : SettingsEventV2

    data class SaveFailed(val revision: Long, val message: String?) : SettingsEventV2

    data class ResetSucceeded(
        val revision: Long,
        val saved: SettingsSnapshotV2,
    ) : SettingsEventV2

    /** Emitted by the store after a reset also wrote the network defaults. */
    data class NetworkResetApplied(val settings: NetworkSettingsV2) : SettingsEventV2

    data class ResetFailed(val revision: Long, val message: String?) : SettingsEventV2

    data object DismissFeedback : SettingsEventV2

    /** Copies a text the page built from real state (About -> 诊断信息). */
    data class CopyTextRequested(val text: String) : SettingsEventV2

    /** A link the platform refused to open; shown as an inline banner, never swallowed. */
    data class ExternalOpenFailed(val message: String? = null) : SettingsEventV2
}

/** One-shot side effects executed by [SettingsStoreV2]. */
sealed interface SettingsEffectV2 {
    data class Save(
        val preferences: AppearancePreferences,
        val themeSelection: ThemeChoiceV2,
        val revision: Long,
    ) : SettingsEffectV2

    data class Reset(
        val preferences: AppearancePreferences,
        val themeSelection: ThemeChoiceV2,
        val revision: Long,
    ) : SettingsEffectV2

    data object LoadSources : SettingsEffectV2

    data object LoadNetwork : SettingsEffectV2

    data class SaveNetwork(
        val settings: NetworkSettingsV2,
        val revision: Long,
    ) : SettingsEffectV2

    data class TestDoh(
        val provider: NetworkDohProviderV2,
        val customUrl: String,
        val token: Long,
    ) : SettingsEffectV2

    data class TestProxy(val proxy: ai.saniou.thread.network.HttpProxyConfig, val token: Long) : SettingsEffectV2

    data object LoadCdn : SettingsEffectV2

    data class SaveCdn(val settings: CdnSettingsV2, val revision: Long) : SettingsEffectV2

    data class ProbeCdn(val url: String, val token: Long) : SettingsEffectV2

    data object LoadDohCache : SettingsEffectV2

    data object ClearDohCache : SettingsEffectV2

    /** Measured edge ordering: read the live cache, drop it, or scan adapters for the VPN guard. */
    data object LoadEdgeOrders : SettingsEffectV2
    data object ClearEdgeOrders : SettingsEffectV2
    data object RefreshVpnGuard : SettingsEffectV2

    data object ClearRequestLog : SettingsEffectV2

    data class CopyText(val text: String) : SettingsEffectV2

    data class RefreshSource(
        val sourceId: String,
        val kind: ai.saniou.thread.domain.model.operations.ContentSourceKind,
    ) : SettingsEffectV2

    data class ClearSourceDiagnostic(val sourceId: String) : SettingsEffectV2

    data object LoadBlocks : SettingsEffectV2

    data class BlockWrite(val write: SettingsBlockEffectV2) : SettingsEffectV2

    /* ---- 第三方服务 ---- */

    data object LoadConsent : SettingsEffectV2

    data class SaveConsent(
        val service: ThirdPartyService,
        val consented: Boolean,
        val revision: Long,
    ) : SettingsEffectV2
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SettingsReductionV2(
    val state: SettingsStateV2,
    val effects: List<SettingsEffectV2> = emptyList(),
)
