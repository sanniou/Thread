package ai.saniou.thread.feature.readlater

import ai.saniou.thread.data.platform.AndroidPlatformContext

/**
 * Android store: `SharedPreferences` in the app's own private directory.
 *
 * `apply()` is used instead of `commit()`: a placement write happens once per finished
 * drag and losing the last one on a hard kill is not worth a frame.
 */
class AndroidReadLaterBubblePlacementStore(
    private val preferencesName: String = "read_later_bubble_v2",
    private val context: () -> android.content.Context = { AndroidPlatformContext.requireContext() },
) : ReadLaterBubblePlacementStore {

    override fun read(): ReadLaterBubblePlacement = runCatching {
        val preferences = context().getSharedPreferences(preferencesName, 0)
        ReadLaterBubblePlacement(
            xTravel = preferences.getFloat(KEY_TRAVEL_X, 0f),
            yTravel = preferences.getFloat(KEY_TRAVEL_Y, 0f),
        )
    }.getOrDefault(ReadLaterBubblePlacement.Default)

    override fun write(placement: ReadLaterBubblePlacement) {
        runCatching {
            context().getSharedPreferences(preferencesName, 0)
                .edit()
                .putFloat(KEY_TRAVEL_X, placement.xTravel)
                .putFloat(KEY_TRAVEL_Y, placement.yTravel)
                .apply()
        }
    }
}

private const val KEY_TRAVEL_X = "bubble_travel_x"
private const val KEY_TRAVEL_Y = "bubble_travel_y"

actual fun defaultReadLaterBubblePlacementStore(): ReadLaterBubblePlacementStore =
    AndroidReadLaterBubblePlacementStore()
