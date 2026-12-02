package ai.saniou.thread.feature.settings

/**
 * User-facing strings the Sync settings holders need.
 *
 * Holders must stay Compose-free, so they never touch `getString(Res.string...)` directly:
 * the ViewModel (composition root) supplies a resolver that maps these semantic keys onto the
 * generated string resources.
 */
sealed interface SyncSettingsText {
    data object WebDavSaved : SyncSettingsText
    data object WebDavCleared : SyncSettingsText

    data object SmartCollectionSaved : SyncSettingsText
    data object SmartCollectionInvalid : SyncSettingsText
    data class SmartCollectionQueryLabel(val query: String) : SyncSettingsText
    data object SmartCollectionUnreadLabel : SyncSettingsText
    data object SmartCollectionBookmarkedLabel : SyncSettingsText

    data object SocialSourceSaved : SyncSettingsText
    data object SocialSourceInvalid : SyncSettingsText
    data object SocialSourceRemoved : SyncSettingsText

    data object ContentBlockAdded : SyncSettingsText
    data object ContentBlockRemoved : SyncSettingsText

    /** Fallback when a failure carries no message of its own. */
    data object ActionFailed : SyncSettingsText
}

/** Narrow port: resolves one [SyncSettingsText] to the localized string. */
fun interface SyncSettingsTextResolver {
    suspend fun resolve(text: SyncSettingsText): String
}
