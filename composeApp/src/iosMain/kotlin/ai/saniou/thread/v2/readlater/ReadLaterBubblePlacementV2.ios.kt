package ai.saniou.thread.v2.readlater

import platform.Foundation.NSUserDefaults

/**
 * iOS store: the app's own `NSUserDefaults` domain.
 *
 * Doubles are stored directly; `doubleForKey` returns 0 for an unwritten key, which is
 * exactly the default placement (bottom-end anchor).
 */
class UserDefaultsReadLaterBubblePlacementStoreV2(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : ReadLaterBubblePlacementStoreV2 {

    override fun read(): ReadLaterBubblePlacementV2 = ReadLaterBubblePlacementV2(
        xTravel = defaults.doubleForKey(KEY_TRAVEL_X_V2).toFloat(),
        yTravel = defaults.doubleForKey(KEY_TRAVEL_Y_V2).toFloat(),
    )

    override fun write(placement: ReadLaterBubblePlacementV2) {
        defaults.setDouble(placement.xTravel.toDouble(), forKey = KEY_TRAVEL_X_V2)
        defaults.setDouble(placement.yTravel.toDouble(), forKey = KEY_TRAVEL_Y_V2)
    }
}

private const val KEY_TRAVEL_X_V2 = "thread.readlater.bubble.travel_x"
private const val KEY_TRAVEL_Y_V2 = "thread.readlater.bubble.travel_y"

actual fun defaultReadLaterBubblePlacementStoreV2(): ReadLaterBubblePlacementStoreV2 =
    UserDefaultsReadLaterBubblePlacementStoreV2()
