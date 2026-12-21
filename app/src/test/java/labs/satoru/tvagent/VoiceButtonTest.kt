package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class VoiceButtonTest {
    private val remote = RemoteProfile("Test", 84, 217)
    private val button = VoiceButton(400L)
    @Test fun quickReleaseGeneratesOnlyTap() {
        button.down(5, 100, remote)
        assertEquals(ButtonAction.TAP, button.up(320, false))
        assertNull(button.hold())
        assertNull(button.up(322, false))
    }
    @Test fun longPressDoesNotAlsoTap() {
        button.down(5, 100, remote)
        assertEquals(ButtonAction.HOLD, button.hold())
        assertNull(button.hold())
        assertEquals(ButtonAction.RELEASE, button.up(1220, false))
        assertNull(button.device)
    }
    @Test fun cancellationDoesNotRecord() {
        button.down(5, 100, remote)
        assertEquals(ButtonAction.CANCEL, button.up(104, true))
        assertNull(button.hold())
    }
    @Test fun stalledQueueDoesNotInitiateLateRecording() {
        button.down(5, 100, remote)
        assertEquals(ButtonAction.CANCEL, button.up(500, false))
    }
    @Test fun tapAfterHoldIsIndependent() {
        button.down(5, 100, remote)
        button.hold()
        button.up(1100, false)
        button.down(5, 1300, remote)
        assertEquals(ButtonAction.TAP, button.up(1400, false))
    }
}
