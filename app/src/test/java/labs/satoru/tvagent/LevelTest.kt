package labs.satoru.tvagent

import org.junit.Assert.assertEquals
import org.junit.Test

class LevelTest {
    @Test fun silence() = assertEquals(Level(-96,-96), Level.measure(ShortArray(640), 640))
    @Test fun fullScaleDoesNotOverflow() =
        assertEquals(Level(0,0), Level.measure(ShortArray(640) { Short.MIN_VALUE }, 640))
    @Test fun partialBuffer() =
        assertEquals(Level(-6,-6), Level.measure(shortArrayOf(16384, -16384, 32767), 2))
    @Test fun peakIsIndependentOfRms() =
        assertEquals(Level(-12,-6), Level.measure(shortArrayOf(16384,0,0,0), 4))
}
