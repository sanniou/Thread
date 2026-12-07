package ai.saniou.thread.v2.readlater

import ai.saniou.thread.data.platform.AndroidPlatformContext

/**
 * Android store: `SharedPreferences` in the app's own private directory.
 *
 * `apply()` is used instead of `commit()`: a placement write happens once per finished
 * drag and losing the last one on a hard kill is not worth a frame.
 */
class AndroidReadLaterBubblePlacementStoreV2(
    private val preferencesName: String = "read_later_bubble_v2",
    private val context: () -> android.content.Context = { AndroidPlatformContext.requireContext() },
) : ReadLaterBubblePlacementStoreV2 {

    override fun read(): ReadLaterBubblePlacementV2 = runCatching {
        val preferences = context().getSharedPreferences(preferencesName, 0)
        ReadLaterBubblePlacementV2(
            xTravel = preferences.getFloat(KEY_TRAVEL_X_V2, 0f),
            yTravel = preferences.getFloat(KEY_TRAVEL_Y_V2, 0f),
        )
    }.getOrDefault(ReadLaterBubblePlacementV2.Default)

    override fun write(placement: ReadLaterBubblePlacementV2) {
        runCatching {
            context().getSharedPreferences(preferencesName, 0)
                .edit()
                .putFloat(KEY_TRAVEL_X_V2, placement.xTravel)
                .putFloat(KEY_TRAVEL_Y_V2, placement.yTravel)
                .apply()
        }
    }
}

private const val KEY_TRAVEL_X_V2 = "bubble_travel_x"
private const val KEY_TRAVEL_Y_V2 = "bubble_travel_y"

actual fun defaultReadLaterBubblePlacementStoreV2(): ReadLaterBubblePlacementStoreV2 =
    AndroidReadLaterBubblePlacementStoreV2()
