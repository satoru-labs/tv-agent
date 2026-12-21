package labs.satoru.tvagent

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log

const val TAG = "TvAgent"
const val LIMIT = 10000L
private const val CONNECT_MS = 2400L
private const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
private const val PCM = AudioFormat.ENCODING_PCM_16BIT

data class Frame(val level: Level, val route: String, val muted: Boolean?, val samples: Long)

/** Only remote-submix samples may reach either the assistant or the dictation decoder. */
internal class Capture(private val mode: ListenMode, val speech: SpeechBuffer? = null) {
    private companion object {
        val recording = java.util.concurrent.atomic.AtomicBoolean(false)
    }
    @Volatile private var stopped = false
    var endpointReached = false
        private set
    fun cancel() { stopped = true }

    private fun remoteId(record: AudioRecord): Int? {
        val current = record.routedDevice ?: record.activeRecordingConfiguration?.audioDevice
        return current?.takeIf { it.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX }?.id
    }

    fun run(attribution: Context? = null, receive: (Frame) -> Unit): String {
        if (!recording.compareAndSet(false, true)) return "麦克风正在使用"
        return try { record(attribution, receive) } finally { recording.set(false) }
    }

    @SuppressLint("MissingPermission") // Permission checked by ProbeActivity or RecognitionService.
    private fun record(attribution: Context?, receive: (Frame) -> Unit): String {
        val pcm = ShortArray(RATE / 25)
        var recorder: AudioRecord? = null
        try {
            if (stopped) return "已取消"
            val min = AudioRecord.getMinBufferSize(RATE, CHANNEL, PCM)
            if (min <= 0) return "此设备不支持 16 kHz 输入"
            val record = AudioRecord.Builder().apply {
                if (attribution != null) setContext(attribution)
            }
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE)
                    .setChannelMask(CHANNEL).setEncoding(PCM).build())
                .setBufferSizeInBytes(maxOf(min * 2, 8192)).build()
            recorder = record
            if (stopped) return "已取消"
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) return "录音未启动"
            Log.i(TAG, "record session=${record.audioSessionId} mode=$mode remoteOnly=true")
            return monitor(record, pcm, receive)
        } catch (e: RuntimeException) {
            Log.w(TAG, "AudioRecord error", e)
            return if (e is SecurityException) "麦克风未授权" else "音频设备不可用"
        } finally {
            pcm.fill(0)
            try {
                if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
            } finally {
                recorder?.release()
                Log.i(TAG, "recorder released")
            }
        }
    }

    private fun monitor(record: AudioRecord, pcm: ShortArray, receive: (Frame) -> Unit): String {
        val gate = RemoteGate()
        val endpoint = Endpoint(mode)
        val started = SystemClock.elapsedRealtime()
        var total = 0L
        var signal = false
        var muted: Boolean? = null
        var nextCheck = 0L
        var lastData = started
        while (!stopped) {
            val now = SystemClock.elapsedRealtime()
            if (now - started >= LIMIT) return "已到 10 秒上限"
            val id = remoteId(record)
            when (gate.check(id)) {
                RemoteGate.State.WAIT -> {
                    // VH22 won't rebind an invalidated input track by polling its device alone.
                    // Pump the minimum non-blocking read, erasing it before any processing.
                    if (now - started >= CONNECT_MS) return "未连接遥控器，请长按重试"
                    val probe = record.read(pcm, 0, 1, AudioRecord.READ_NON_BLOCKING)
                    pcm[0] = 0
                    if (probe < 0 && probe != AudioRecord.ERROR_DEAD_OBJECT) return "连接遥控器失败"
                    SystemClock.sleep(20)
                    continue
                }
                RemoteGate.State.LOST -> return "遥控器已断开"
                RemoteGate.State.FLUSH -> {
                    // Discard the transition buffer. No waveform, logging or VAD until confirmed.
                    val skip = ShortArray(record.bufferSizeInFrames)
                    val discarded = record.read(skip, 0, skip.size, AudioRecord.READ_NON_BLOCKING)
                    skip.fill(0)
                    if (discarded < 0) return "遥控器连接中断"
                    lastData = now
                    Log.i(TAG, "remote mix #$id ready after ${now-started} ms")
                    continue
                }
                RemoteGate.State.ACCEPT -> Unit
            }
            val n = record.read(pcm, 0, pcm.size, AudioRecord.READ_NON_BLOCKING)
            if (n < 0) return "读取失败 ($n)"
            if (n == 0) {
                if (now - lastData >= 1400) return "遥控器没有传音"
                SystemClock.sleep(12)
                continue
            }
            lastData = now
            if (stopped) return "已停止"
            if (remoteId(record) != id) return "遥控器已断开"
            if (now >= nextCheck) {
                muted = record.activeRecordingConfiguration?.isClientSilenced
                nextCheck = now + 160
            }
            val level = Level.measure(pcm, n)
            if (muted != true) speech?.append(pcm, n)
            pcm.fill(0)
            total += n
            if (level.peak > Level.FLOOR) signal = true
            if (!signal && total >= RATE * 2) return "未收到声音，请长按试试"
            receive(Frame(level, "遥控器 #$id", muted, total))
            if (endpoint.ended(level.rms, n)) {
                endpointReached = true
                return "说话结束"
            }
            SystemClock.sleep(20)
        }
        return "已停止"
    }
}
