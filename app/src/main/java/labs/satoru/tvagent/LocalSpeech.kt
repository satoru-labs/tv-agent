package labs.satoru.tvagent

import android.content.res.AssetManager
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Only the worker that owns the utterance calls this. The native model is shared briefly,
 * never its audio streams. The idle timer cannot release the decoder in the middle of a call. */
internal object LocalSpeech {
    private const val IDLE_SECONDS = 180L
    private val timer = ScheduledThreadPoolExecutor(1).apply { removeOnCancelPolicy = true }
    private var release: ScheduledFuture<*>? = null
    private var recognizer: OfflineRecognizer? = null
    private var generation = 0L
    private var selected: SpeechModel? = null

    private fun profile(assets: AssetManager) = selected ?: SpeechModel.read(assets).also { selected = it }

    private fun load(assets: AssetManager): OfflineRecognizer {
        return OfflineRecognizer(assets, OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = RATE, featureDim = 80),
            modelConfig = profile(assets).config()
        ))
    }

    // Queue this on the inference worker when the user starts a real recording. No PCM
    // is read until capture has finished. Cancelled recordings still release the model.
    @Synchronized fun prepare(assets: AssetManager, background: Boolean = false) {
        release?.cancel(false)
        val ticket = ++generation
        try {
            if (recognizer == null && (!background || profile(assets).preload)) {
                val start = SystemClock.elapsedRealtime()
                recognizer = load(assets)
                Log.i(TAG, "on-device ASR prepareMs=" + (SystemClock.elapsedRealtime() - start))
            }
        } catch (_: LinkageError) {
            Log.w(TAG, "ASR library unavailable")
        } catch (e: Exception) {
            Log.w(TAG, "ASR prepare failed " + e.javaClass.simpleName)
        } finally {
            release = timer.schedule({ unload(ticket) }, IDLE_SECONDS, TimeUnit.SECONDS)
        }
    }

    @Synchronized fun transcribe(assets: AssetManager, speech: SpeechBuffer): String {
        var samples: FloatArray? = null
        release?.cancel(false)
        val ticket = ++generation
        val start = SystemClock.elapsedRealtime()
        try {
            samples = speech.consumeSamples(edgePadding = profile(assets).edgeSamples)
            val engine = recognizer ?: load(assets).also { recognizer = it }
            val loaded = SystemClock.elapsedRealtime()
            val stream = engine.createStream()
            try {
                stream.acceptWaveform(samples, RATE)
                engine.decode(stream)
                val text = engine.getResult(stream).text.trim()
                Log.i(TAG, "on-device ASR loadMs=" + (loaded - start) +
                    " decodeMs=" + (SystemClock.elapsedRealtime() - loaded) + " recognized=" + text.isNotBlank())
                return text.ifBlank { throw Halt("没有听清，请再试一次") }
            } finally {
                stream.release()
            }
        } catch (e: LinkageError) {
            throw Halt("此设备无法加载语音识别库")
        } catch (e: Halt) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "on-device ASR failed " + e.javaClass.simpleName)
            throw Halt("电视本地语音识别失败")
        } finally {
            if (samples == null) speech.erase() else samples.fill(0f)
            release = timer.schedule({ unload(ticket) }, IDLE_SECONDS, TimeUnit.SECONDS)
        }
    }

    @Synchronized private fun unload(ticket: Long) {
        if (ticket != generation) return
        recognizer?.release()
        recognizer = null
        Log.i(TAG, "on-device ASR released")
    }
}
