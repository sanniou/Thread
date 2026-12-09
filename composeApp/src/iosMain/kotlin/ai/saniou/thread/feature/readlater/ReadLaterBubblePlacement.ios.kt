package ai.saniou.thread.feature.readlater

import platform.Foundation.NSUserDefaults

/**
 * iOS store: the app's own `NSUserDefaults` domain.
 *
 * Doubles are stored directly; `doubleForKey` returns 0 for an unwritten key, which is
 * exactly the default placement (bottom-end anchor).
 */
class UserDefaultsReadLaterBubblePlacementStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : ReadLaterBubblePlacementStore {

    override fun read(): ReadLaterBubblePlacement = ReadLaterBubblePlacement(
        xTravel = defaults.doubleForKey(KEY_TRAVEL_X).toFloat(),
        yTravel = defaults.doubleForKey(KEY_TRAVEL_Y).toFloat(),
    )

    override fun write(placement: ReadLaterBubblePlacement) {
        defaults.setDouble(placement.xTravel.toDouble(), forKey = KEY_TRAVEL_X)
        defaults.setDouble(placement.yTravel.toDouble(), forKey = KEY_TRAVEL_Y)
    }
}

private const val KEY_TRAVEL_X = "thread.readlater.bubble.travel_x"
private const val KEY_TRAVEL_Y = "thread.readlater.bubble.travel_y"

actual fun defaultReadLaterBubblePlacementStore(): ReadLaterBubblePlacementStore =
    UserDefaultsReadLaterBubblePlacementStore()
