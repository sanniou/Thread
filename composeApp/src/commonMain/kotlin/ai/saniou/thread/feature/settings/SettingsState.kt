package ai.saniou.thread.feature.settings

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
data class SourceSetting(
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
 * The appearance values the shell and reading pages actually consume.
 *
 * [themeMode], [density] and [reducedMotion] drive the shell theme;
 * [fontScale] is the persisted type scale handed to `ThreadThemeV2`;
 * [readerWidthDp]/[readerLineHeight] are the persisted reading measure handed to
 * article pages through `LocalReadingMeasureV2`. [fontFamily] and [accent] are the
 * token-set style the theme channel paints ([ThreadThemeStyleStoreV2]). Defaults
 * match the page design (720dp measure, 1.65 line height, stock stacks, indigo)
 * so hosts without a store keep their old look.
 */
@Immutable
data class SettingsAppearance(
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
        val Default: SettingsAppearance = SettingsAppearance()
    }
}

/** Immutable pair restored when a save fails. */
@Immutable
data class SettingsSnapshot(
    val preferences: AppearancePreferences = AppearancePreferences(),
    val themeSelection: ThemeChoice = ThemeChoice.System,
)

/** Inline save/reset result; the page renders it as a small banner, never a toast. */
sealed interface SettingsFeedback {
    val isError: Boolean

    data object Saved : SettingsFeedback {
        override val isError: Boolean = false
    }

    data object Reset : SettingsFeedback {
        override val isError: Boolean = false
    }

    data class Failed(val message: String) : SettingsFeedback {
        override val isError: Boolean = true
    }
}

/**
 * One immutable Settings state.
 *
 * [preferences] is the domain truth that is written through
 * [SettingsDependencies.save]. [themeSelection] is the presentation
 * selection; it is derived from [preferences] (including SYSTEM, which
 * [ThemeChoice] persists as `ThemeMode.SYSTEM`).
 *
 * [appearance] cannot resolve [ThemeChoice.System] without the platform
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
 * page. Their state and events live in SettingsBackup.kt / SettingsStorage.kt.
 */
@Immutable
data class SettingsState(
    val preferences: AppearancePreferences = AppearancePreferences(),
    val themeSelection: ThemeChoice = ThemeChoice.System,
    val lastSaved: SettingsSnapshot = SettingsSnapshot(),
    val revision: Long = 0L,
    val saving: Boolean = false,
    val loaded: Boolean = false,
    val sources: List<SourceSetting> = emptyList(),
    val sourcesLoaded: Boolean = false,
    val sourcesLoading: Boolean = false,
    val sourceError: String? = null,
    val showResetConfirm: Boolean = false,
    val feedback: SettingsFeedback? = null,
    val network: NetworkState = NetworkState(),
    /** 图片来源 (CDN) slice: consent, per-source hosts and their probe results. */
    val cdn: CdnState = CdnState(),
    /** 网络诊断 slice: bounded request log, DoH cache, per-source health. */
    val diagnostics: NetworkDiagnostics = NetworkDiagnostics(),
    /** 备份与恢复 slice: its own revision, rollback floor and banner. */
    val backup: SettingsBackup = SettingsBackup(),
    /** 存储 slice: measured sizes plus the in-flight clear. */
    val storage: SettingsStorage = SettingsStorage(),
    /** 屏蔽规则 slice: rule list, new-rule draft and the hide mode. */
    val block: SettingsBlock = SettingsBlock(),
    /** Hub navigation: the search query and the section shown in the detail pane. */
    val hub: SettingsHub = SettingsHub(),
    /** 第三方服务 slice: the catalog, the stored decisions and the pending answer. */
    val consent: SettingsConsent = SettingsConsent(),
) {
    val appearance: SettingsAppearance
        get() = appearanceFor(systemDark = false)

    /**
     * The appearance the shell paints. [systemDark] is the platform preference the
     * composition root reads; it only changes the result for [ThemeChoice.System].
     */
    fun appearanceFor(systemDark: Boolean): SettingsAppearance =
        SettingsAppearance(
            themeMode = themeSelection.resolve(systemDark),
            density = SettingsAppearanceMapper.density(preferences.density),
            reducedMotion = SettingsAppearanceMapper.reducedMotion(preferences.motionMode),
            fontScale = SettingsAppearanceMapper.clampFontScale(preferences.fontScale),
            readerWidthDp = SettingsAppearanceMapper.clampReaderWidthDp(preferences.readerWidthDp),
            readerLineHeight =
                SettingsAppearanceMapper.clampReaderLineHeight(preferences.readerLineHeight),
            fontFamily = SettingsAppearanceMapper.fontFamily(preferences.fontFamily),
            accent = SettingsAppearanceMapper.accent(preferences.accent),
        )

    val fontScalePercent: Int
        get() = SettingsAppearanceMapper.fontScalePercent(preferences.fontScale)

    val readerWidthDp: Int
        get() = SettingsAppearanceMapper.clampReaderWidthDp(preferences.readerWidthDp)

    val readerLineHeightPercent: Int
        get() = SettingsAppearanceMapper.readerLineHeightPercent(preferences.readerLineHeight)

    /** Controls stay inert until the first real preference emission lands. */
    val controlsEnabled: Boolean
        get() = loaded
}

/** Every Settings intent; all mutations go through [SettingsReducer]. */
sealed interface SettingsEvent {
    data class PreferencesLoaded(val preferences: AppearancePreferences) : SettingsEvent
    data class PreferencesFailed(val message: String) : SettingsEvent

    data class ThemeSelected(val theme: ThemeChoice) : SettingsEvent
    data class DensitySelected(val density: ThreadDensityV2) : SettingsEvent
    data class MotionSelected(val reducedMotion: Boolean) : SettingsEvent
    data class FontScaleStep(val direction: Int) : SettingsEvent
    data class ReaderWidthStep(val direction: Int) : SettingsEvent
    data class ReaderLineHeightStep(val direction: Int) : SettingsEvent
    data class FontFamilySelected(val fontFamily: ThreadFontFamilyV2) : SettingsEvent
    data class AccentSelected(val accent: ThreadAccentV2) : SettingsEvent

    /** 导航: layout, order and rebindable chords. */
    data class NavLayoutSelected(val layout: ThreadNavLayoutV2) : SettingsEvent
    data class NavOrderMoved(val destinationId: String, val direction: Int) : SettingsEvent

    /** 阅读: post content display. */
    data class ShowImagesChanged(val show: Boolean) : SettingsEvent
    data class ShowVideoChanged(val show: Boolean) : SettingsEvent
    data class LinkPreviewsChanged(val show: Boolean) : SettingsEvent
    data class EmojiSizeSelected(val size: BodyEmojiSizeV2) : SettingsEvent
    data class PanguSpacingChanged(val enabled: Boolean) : SettingsEvent

    /** 行为: nested-tree defaults. */
    data class NestedTreeDefaultChanged(val expanded: Boolean) : SettingsEvent
    data class NestedTreeAutoLoadChanged(val enabled: Boolean) : SettingsEvent

    /**
     * 快捷键: rebind one row. [actionId] is [ai.saniou.thread.feature.shell.WorkbenchShortcutId.stableId];
     * [slot] is the destination slot or null for a whole action; [chordSpec] is
     * `WorkbenchShortcuts.encode`. A conflicting chord is rejected by the reducer.
     */
    data class ShortcutRebindRequested(
        val actionId: String,
        val slot: Int?,
        val chordSpec: String,
    ) : SettingsEvent

    /**
     * Removes overrides for one action (all its slots), one destination slot, or every
     * override when [actionId] is null.
     */
    data class ShortcutResetRequested(
        val actionId: String? = null,
        val slot: Int? = null,
    ) : SettingsEvent

    /** 外观 -> window opacity; [direction] is +1/-1. */
    data class WindowOpacityStep(val direction: Int) : SettingsEvent

    data object SourcesRequested : SettingsEvent
    data class SourcesLoaded(val sources: List<SourceSetting>) : SettingsEvent
    data class SourcesFailed(val message: String) : SettingsEvent

    /** Network slice: load once, then discrete saves plus explicit text commits. */
    data object NetworkRequested : SettingsEvent
    data class NetworkLoaded(val settings: NetworkSettings) : SettingsEvent
    data class NetworkLoadFailed(val message: String) : SettingsEvent

    data class DohProviderSelected(val provider: NetworkDohProvider) : SettingsEvent
    data class DohCustomUrlChanged(val value: String) : SettingsEvent
    data object DohCustomUrlCommitted : SettingsEvent

    data class ImageCdnToggled(val enabled: Boolean) : SettingsEvent
    data class ImageCdnBaseChanged(val value: String) : SettingsEvent
    data object ImageCdnBaseCommitted : SettingsEvent

    data class ProxyTypeSelected(val type: NetworkProxyType) : SettingsEvent
    data class ProxyHostChanged(val value: String) : SettingsEvent
    data class ProxyPortChanged(val value: String) : SettingsEvent
    data class ProxyUsernameChanged(val value: String) : SettingsEvent
    data class ProxyPasswordChanged(val value: String) : SettingsEvent
    data object ProxyCommitted : SettingsEvent

    data object ProxyTestRequested : SettingsEvent
    data class ProxyTestSucceeded(val token: Long, val result: ProxyTestResult) : SettingsEvent
    data class ProxyTestFailed(val token: Long, val message: String) : SettingsEvent

    data class ConnectTimeoutSelected(val millis: Long) : SettingsEvent
    data class RequestTimeoutSelected(val millis: Long) : SettingsEvent
    data class SourceTimeoutSelected(val sourceId: String, val millis: Long) : SettingsEvent
    data class RateConcurrencySelected(val value: Int) : SettingsEvent
    data class RateWindowSelected(val value: Int) : SettingsEvent

    /** Emitted by the store from the shared resolver's health flow, not by the page. */
    data class EngineHealthChanged(val snapshot: DohHealthSnapshot) : SettingsEvent

    data object TestDohRequested : SettingsEvent
    data class TestDohSucceeded(val token: Long, val result: DohTestResult) : SettingsEvent
    data class TestDohFailed(val token: Long, val message: String) : SettingsEvent

    data class NetworkSaveSucceeded(
        val revision: Long,
        val saved: NetworkSettings,
    ) : SettingsEvent

    data class NetworkSaveFailed(val revision: Long, val message: String?) : SettingsEvent

    data object DismissNetworkFeedback : SettingsEvent

    data object RequestReset : SettingsEvent
    data object CancelReset : SettingsEvent
    data object ConfirmReset : SettingsEvent

    data class SaveSucceeded(
        val revision: Long,
        val saved: SettingsSnapshot,
    ) : SettingsEvent

    data class SaveFailed(val revision: Long, val message: String?) : SettingsEvent

    data class ResetSucceeded(
        val revision: Long,
        val saved: SettingsSnapshot,
    ) : SettingsEvent

    /** Emitted by the store after a reset also wrote the network defaults. */
    data class NetworkResetApplied(val settings: NetworkSettings) : SettingsEvent

    data class ResetFailed(val revision: Long, val message: String?) : SettingsEvent

    data object DismissFeedback : SettingsEvent

    /** Copies a text the page built from real state (About -> 诊断信息). */
    data class CopyTextRequested(val text: String) : SettingsEvent

    /** A link the platform refused to open; shown as an inline banner, never swallowed. */
    data class ExternalOpenFailed(val message: String? = null) : SettingsEvent
}

/** One-shot side effects executed by [SettingsStore]. */
sealed interface SettingsEffect {
    data class Save(
        val preferences: AppearancePreferences,
        val themeSelection: ThemeChoice,
        val revision: Long,
    ) : SettingsEffect

    data class Reset(
        val preferences: AppearancePreferences,
        val themeSelection: ThemeChoice,
        val revision: Long,
    ) : SettingsEffect

    data object LoadSources : SettingsEffect

    data object LoadNetwork : SettingsEffect

    data class SaveNetwork(
        val settings: NetworkSettings,
        val revision: Long,
    ) : SettingsEffect

    data class TestDoh(
        val provider: NetworkDohProvider,
        val customUrl: String,
        val token: Long,
    ) : SettingsEffect

    data class TestProxy(val proxy: ai.saniou.thread.network.HttpProxyConfig, val token: Long) : SettingsEffect

    data object LoadCdn : SettingsEffect

    data class SaveCdn(val settings: CdnSettings, val revision: Long) : SettingsEffect

    data class ProbeCdn(val url: String, val token: Long) : SettingsEffect

    data object LoadDohCache : SettingsEffect

    data object ClearDohCache : SettingsEffect

    /** Measured edge ordering: read the live cache, drop it, or scan adapters for the VPN guard. */
    data object LoadEdgeOrders : SettingsEffect
    data object ClearEdgeOrders : SettingsEffect
    data object RefreshVpnGuard : SettingsEffect

    data object ClearRequestLog : SettingsEffect

    data class CopyText(val text: String) : SettingsEffect

    data class RefreshSource(
        val sourceId: String,
        val kind: ai.saniou.thread.domain.model.operations.ContentSourceKind,
    ) : SettingsEffect

    data class ClearSourceDiagnostic(val sourceId: String) : SettingsEffect

    data object LoadBlocks : SettingsEffect

    data class BlockWrite(val write: SettingsBlockEffect) : SettingsEffect

    /* ---- 第三方服务 ---- */

    data object LoadConsent : SettingsEffect

    data class SaveConsent(
        val service: ThirdPartyService,
        val consented: Boolean,
        val revision: Long,
    ) : SettingsEffect
}

/** Reducer result; effects run after the state is committed. */
@Immutable
data class SettingsReduction(
    val state: SettingsState,
    val effects: List<SettingsEffect> = emptyList(),
)
