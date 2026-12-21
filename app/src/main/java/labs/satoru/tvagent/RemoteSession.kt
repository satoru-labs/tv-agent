package labs.satoru.tvagent

internal enum class ListenMode { TAP, HOLD }

/** Negative or missing routes are never accepted. Lock to one remote device per session. */
internal class RemoteGate {
    enum class State { WAIT, FLUSH, ACCEPT, LOST }
    private var id: Int? = null

    fun check(remoteId: Int?): State {
        if (id != null) return if (id == remoteId) State.ACCEPT else State.LOST
        if (remoteId == null) return State.WAIT
        id = remoteId
        return State.FLUSH
    }
}

/** Energy-based endpointing, driven by sample counts, not scheduling latency.
 * Require sustained activity and ignore isolated clicks. HOLD ends only by user action or timeout.
 */
internal class Endpoint(private val mode: ListenMode) {
    private var onset = 0
    private var quiet = 0
    var heard = false
        private set

    fun ended(rms: Int, samples: Int): Boolean {
        if (mode == ListenMode.HOLD) return false
        if (!heard) {
            onset = if (rms >= -53) onset + samples else maxOf(0, onset - samples)
            heard = onset >= RATE * 120 / 1000
            return false
        }
        quiet = if (rms >= -59) 0 else quiet + samples
        return quiet >= RATE * 1200 / 1000
    }
}

internal const val RATE = 16000
