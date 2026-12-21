package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class RemoteProfileTest {
    @Test fun braviaRequiresBothKeyCodes() {
        val name = "SONY TV VRC 001"
        assertNotNull(RemoteProfile.find(name, 84, 217))
        assertNull(RemoteProfile.find(name, 84, 0))
        assertNull(RemoteProfile.find(name, 23, 217))
    }

    @Test fun unknownDevicesNeverAcquireTheVoiceKey() {
        for (name in listOf(null, "", "SONY TV VRC", "SONY TV VRC 001 extra", "Keyboard"))
            assertNull(RemoteProfile.find(name, 84, 217))
    }

    @Test fun repeatAndReleaseStayBoundToTheOriginalPress() {
        val button = VoiceButton(400)
        button.down(7, 10, RemoteProfile("Test remote", 231, 112))
        assertTrue(button.owns(7, 231, 112))
        assertFalse(button.owns(8, 231, 112))
        assertFalse(button.owns(7, 84, 112))
        assertFalse(button.owns(7, 231, 217))
        assertEquals(ButtonAction.TAP, button.up(110, false))
        assertFalse(button.owns(7, 231, 112))
    }
}
