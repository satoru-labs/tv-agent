package labs.satoru.tvagent

import android.view.KeyEvent

/** Verified global voice keys. Local diagnostics and the system long-press intent are separate. */
internal data class RemoteProfile(val name: String, val keyCode: Int, val scanCode: Int) {
    fun matchesKey(key: Int, scan: Int) = keyCode == key && scanCode == scan

    companion object {
        private val supported = listOf(
            RemoteProfile("SONY TV VRC 001", KeyEvent.KEYCODE_SEARCH, 217)
        )

        fun find(deviceName: String?, key: Int, scan: Int): RemoteProfile? =
            supported.singleOrNull { it.name == deviceName && it.matchesKey(key, scan) }
    }
}
