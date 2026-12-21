package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class SpeechBufferTest {
    @Test fun consumesOnlyCurrentSamplesAndErasesAudioEvenOnFailure() {
        val speech = SpeechBuffer()
        val input = ShortArray(RATE / 4)
        speech.append(input, input.size)
        assertThrows(Halt::class.java) { speech.consumeSamples() }
        assertEquals(0, speech.size)
        input[0] = Short.MIN_VALUE
        input[1] = 16384
        speech.append(input, input.size)
        val samples = speech.consumeSamples()
        assertEquals(input.size, samples.size)
        assertEquals(-1f, samples[0])
        assertEquals(.5f, samples[1])
        assertEquals(0, speech.size)
        assertTrue(speech.bytes.all { it == 0.toByte() })
    }
    @Test fun paddingPreservesBothEdgesAndDoesNotCountAsSpeech() {
        val speech = SpeechBuffer()
        val pad = RATE / 4
        val input = ShortArray(pad).apply {
            this[0] = 8192
            this[lastIndex] = -16384
        }
        speech.append(input, input.size - 1)
        assertThrows(Halt::class.java) { speech.consumeSamples(edgePadding = pad) }
        assertEquals(0, speech.size)
        speech.append(input, input.size)
        val samples = speech.consumeSamples(edgePadding = pad)
        val expected = FloatArray(input.size + pad * 2)
        expected[pad] = .25f
        expected[pad + input.lastIndex] = -.5f
        assertArrayEquals(expected, samples, 0f)
        assertTrue(speech.bytes.all { it == 0.toByte() })
    }

    @Test fun bufferLittleEndianNoStaleSamples() {
        val speech = SpeechBuffer()
        speech.append(shortArrayOf(0x1234, -1, 1), 2)
        assertEquals(4, speech.size)
        assertFalse(speech.usable)
        assertArrayEquals(byteArrayOf(0x34, 0x12, -1, -1), speech.bytes.copyOf(4))
        speech.append(ShortArray(RATE * 11) { 1 }, RATE * 11)
        assertTrue(speech.usable)
        assertEquals(320000, speech.size)
        speech.erase()
        assertEquals(0, speech.size)
        assertTrue(speech.bytes.all { it == 0.toByte() })
    }
}
