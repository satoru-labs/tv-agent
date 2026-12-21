package labs.satoru.tvagent

/** One DOWN/UP pair generates either TAP or HOLD followed by RELEASE. */
enum class ButtonAction { TAP, HOLD, RELEASE, CANCEL }

internal class VoiceButton(private val threshold: Long) {
    var device: Int? = null
        private set
    private var remote: RemoteProfile? = null
    private var downAt = 0L
    private var holding = false

    fun owns(id: Int, key: Int, scan: Int) = device == id && remote?.matchesKey(key, scan) == true

    fun down(id: Int, time: Long, profile: RemoteProfile) {
        remote = profile
        device = id
        downAt = time
        holding = false
    }

    fun hold(): ButtonAction? {
        if (device == null || holding) return null
        holding = true
        return ButtonAction.HOLD
    }

    fun up(time: Long, canceled: Boolean): ButtonAction? {
        if (device == null) return null
        device = null
        remote = null
        return when {
            canceled -> ButtonAction.CANCEL
            holding -> ButtonAction.RELEASE
            time - downAt in 0 until threshold -> ButtonAction.TAP
            // If the event loop stalled through the threshold, don't start audio after release.
            else -> ButtonAction.CANCEL
        }
    }
}
