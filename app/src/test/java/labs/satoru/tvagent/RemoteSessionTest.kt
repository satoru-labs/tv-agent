package labs.satoru.tvagent

import labs.satoru.tvagent.RemoteGate.State.*
import org.junit.Assert.*
import org.junit.Test

class RemoteSessionTest {
    @Test fun waitsForRemoteAndFlushesTransition() {
        val gate = RemoteGate()
        assertEquals(WAIT, gate.check(null))
        assertEquals(WAIT, gate.check(null))
        assertEquals(FLUSH, gate.check(33))
        assertEquals(ACCEPT, gate.check(33))
        assertEquals(LOST, gate.check(null))
    }

    @Test fun neverFollowsAChangedMix() {
        val gate = RemoteGate()
        assertEquals(FLUSH, gate.check(87))
        assertEquals(LOST, gate.check(88))
    }

    @Test fun silenceAndClicksDoNotEndTapBeforeSpeech() {
        val tap = Endpoint(ListenMode.TAP)
        repeat(45) { assertFalse(tap.ended(-79, 640)) }
        assertFalse(tap.ended(-16, 640))
        repeat(50) { assertFalse(tap.ended(-80, 640)) }
        assertFalse(tap.heard)
    }

    @Test fun tapStopsAfterSpeechAndContinuousPause() {
        val tap = Endpoint(ListenMode.TAP)
        repeat(8) { assertFalse(tap.ended(-37, 640)) }
        assertTrue(tap.heard)
        repeat(25) { assertFalse(tap.ended(-75, 640)) }
        assertFalse(tap.ended(-48, 320))
        repeat(59) { assertFalse(tap.ended(-79, 320)) }
        assertTrue(tap.ended(-79, 320))
    }

    @Test fun holdIgnoresSilenceEvenAfterSpeech() {
        val hold = Endpoint(ListenMode.HOLD)
        repeat(30) { assertFalse(hold.ended(-30,640)) }
        repeat(100) { assertFalse(hold.ended(-88,640)) }
    }
}
