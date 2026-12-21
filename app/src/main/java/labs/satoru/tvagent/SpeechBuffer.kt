package labs.satoru.tvagent

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Capture little-endian PCM, then consume it once on the local decoder worker. */
internal class SpeechBuffer {
    private val data = ByteBuffer.allocate(RATE * 10 * 2).order(ByteOrder.LITTLE_ENDIAN)
    val bytes: ByteArray get() = data.array()
    val size: Int get() = data.position()
    val usable: Boolean get() = size >= RATE / 2

    fun append(samples: ShortArray, count: Int) {
        for (i in 0 until minOf(count, data.remaining() / 2)) data.putShort(samples[i])
    }

    fun consumeSamples(edgePadding: Int = 0): FloatArray {
        try {
            if (!usable) throw Halt("说话时间太短，请再试一次")
            val samples = FloatArray(size / 2 + 2 * edgePadding)
            for (i in 0 until size / 2) samples[edgePadding + i] = data.getShort(i * 2) / 32768f
            if (samples.none { kotlin.math.abs(it) >= 0.004f }) {
                samples.fill(0f)
                throw Halt("没有听清，请再试一次")
            }
            return samples
        } finally {
            erase()
        }
    }

    fun erase() {
        bytes.fill(0)
        data.clear()
    }
}
