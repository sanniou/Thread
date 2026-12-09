package ai.saniou.thread.feature.settings

import ai.saniou.coreui.v2.theme.ThreadThemeStyleStoreV2
import ai.saniou.thread.domain.model.settings.AppearancePreferences

/**
 * Applies the persisted font family and accent hue to the theme channel.
 *
 * The composition root already passes theme mode, density, type scale and reduced
 * motion into `ThreadThemeV2` from the observed state; the accent hue and font
 * family travel through [ThreadThemeStyleStoreV2] instead, so a change repaints the
 * theme that is already installed instead of waiting for the root to forward a new
 * parameter. One place decodes the domain values; the repository stays the truth.
 */
object SettingsThemeChannel {

    /** Installs the style encoded in [preferences]; called once per repository emission. */
    fun install(preferences: AppearancePreferences) {
        ThreadThemeStyleStoreV2.install(SettingsAppearanceMapper.themeStyle(preferences))
    }

    /** Restores the stock tokens; hosts and tests call it after disposing a store. */
    fun reset() {
        ThreadThemeStyleStoreV2.reset()
    }
}
