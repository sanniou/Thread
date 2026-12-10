package ai.saniou.thread.ui.app

import ai.saniou.coreui.components.primitives.LocalThreadImageUrlTransformer
import ai.saniou.thread.domain.repository.SettingsRepository
import ai.saniou.thread.domain.repository.observeValue
import ai.saniou.thread.feature.settings.NetworkSettings
import ai.saniou.thread.feature.settings.NetworkSettingsKeys
import ai.saniou.thread.feature.wiring.imageUrlTransformer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/**
 * Installs the persisted 图片 CDN 加速 setting as the one transformer every
 * [ai.saniou.coreui.components.primitives.ThreadImage] applies.
 *
 * The Settings page writes `IMAGE_CDN` / `IMAGE_CDN_BASE`; this provider observes those
 * same keys, so toggling the switch (or saving a new base) changes the URL the loader
 * requests on the next composition instead of leaving the seam at its identity default.
 * A blank or invalid base still resolves to identity through [imageUrlTransformer].
 */
@Composable
internal fun ThreadImageCdnProvider(
    settingsRepository: SettingsRepository,
    content: @Composable () -> Unit,
) {
    val enabledFlow = remember(settingsRepository) {
        settingsRepository.observeValue<Boolean>(NetworkSettingsKeys.IMAGE_CDN)
    }
    val baseFlow = remember(settingsRepository) {
        settingsRepository.observeValue<String>(NetworkSettingsKeys.IMAGE_CDN_BASE)
    }
    val enabled by enabledFlow.collectAsState(initial = null)
    val base by baseFlow.collectAsState(initial = null)
    val transformer = remember(enabled, base) {
        NetworkSettings(
            imageCdnEnabled = enabled == true,
            imageCdnBase = base.orEmpty(),
        ).imageUrlTransformer()
    }
    CompositionLocalProvider(
        LocalThreadImageUrlTransformer provides transformer,
        content = content,
    )
}
