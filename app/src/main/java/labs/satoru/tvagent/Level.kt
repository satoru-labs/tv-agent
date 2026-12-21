package labs.satoru.tvagent

import kotlin.math.log10

/** A measurement contains no PCM samples. The floor represents digital silence. */
data class Level(val rms: Int, val peak: Int) {
    companion object {
        const val FLOOR = -96
        fun measure(pcm: ShortArray, count: Int): Level {
            require(count in 1..pcm.size)
            var power = 0L
            var crest = 0L
            for (i in 0 until count) {
                val x = pcm[i].toLong()
                val squared = x * x
                power += squared
                crest = maxOf(crest, squared)
            }
            return Level(db(power.toDouble() / count), db(crest.toDouble()))
        }

        private fun db(power: Double) = if (power == 0.0) FLOOR else
            (10 * log10(power / (32768.0 * 32768.0))).toInt().coerceIn(FLOOR, 0)
    }
}
