package labs.satoru.tvagent

import android.Manifest.permission.RECORD_AUDIO
import android.content.Context
import android.content.ContextParams
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** Standard app dictation. Never dispatch transcripts to the assistant or inspect the caller's UI. */
internal open class DictationService : RecognitionService() {
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private class Request(val listener: Callback) {
        val buffer = SpeechBuffer()
        val capture = Capture(ListenMode.TAP, buffer)
        @Volatile var cancelled = false
        @Volatile var stopRequested = false
        var badge: TextView? = null
    }
    private var active: Request? = null

    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        if (active != null) {
            sendError(listener, SpeechRecognizer.ERROR_RECOGNIZER_BUSY)
            return
        }
        if (checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED ||
            checkPermission(RECORD_AUDIO, -1, listener.callingUid) != PERMISSION_GRANTED) {
            sendError(listener, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            return
        }
        val context = try {
            createContext(ContextParams.Builder()
                .setNextAttributionSource(listener.callingAttributionSource).build())
        } catch (_: SecurityException) {
            sendError(listener, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            return
        }
        val request = Request(listener)
        active = request
        request.badge = runCatching { VoiceKeyService.connected?.showBadge("本机听写　·　正在连接遥控器") }.getOrNull()
        Log.i(TAG, "dictation start")
        worker.execute { recognize(context, request) }
    }

    internal open fun listen(context: Context, capture: Capture, receive: (Frame) -> Unit): String =
        capture.run(context, receive)

    private fun recognize(context: Context, r: Request) {
        try {
            var ready = false
            var talking = false
            var nextLevel = 0L
            val reason = listen(context, r.capture) { frame ->
                if (frame.muted == true) return@listen
                if (!ready) {
                    ready = true
                    signal(r) {
                        r.badge?.text = "本机听写　·　请对遥控器说话"
                        readyForSpeech(Bundle())
                        Log.i(TAG, "dictation ready")
                    }
                }
                if (!talking && frame.level.rms >= -53) {
                    talking = true
                    signal(r) { beginningOfSpeech() }
                }
                if (frame.samples >= nextLevel) {
                    nextLevel = frame.samples + RATE / 8
                    val level = ((frame.level.rms + 60) / 4f).coerceIn(0f, 12f)
                    signal(r) { rmsChanged(level) }
                }
            }
            if (r.cancelled) return
            if (!ready || !r.buffer.usable) {
                val error = when {
                    reason == "麦克风未授权" -> SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    reason == "麦克风正在使用" -> SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                    ready || r.stopRequested -> SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                    else -> SpeechRecognizer.ERROR_AUDIO
                }
                finish(r, error = error)
                return
            }
            signal(r) {
                r.badge?.text = "本机听写　·　正在转写"
                endOfSpeech()
            }
            val text = LocalSpeech.transcribe(assets, r.buffer)
            finish(r, text)
        } catch (_: Halt) {
            finish(r, error = SpeechRecognizer.ERROR_NO_MATCH)
        } catch (_: Exception) {
            finish(r, error = SpeechRecognizer.ERROR_AUDIO)
        } finally {
            r.buffer.erase()
        }
    }

    private fun signal(r: Request, event: Callback.() -> Unit) {
        ui.post {
            if (active !== r || r.stopRequested) return@post
            try { r.listener.event() } catch (_: RemoteException) { discard(r) }
        }
    }

    private fun finish(r: Request, text: String? = null, error: Int = 0) {
        ui.post {
            if (active !== r) return@post
            clear(r)
            if (text == null) {
                sendError(r.listener, error)
                if (error == SpeechRecognizer.ERROR_AUDIO)
                    Toast.makeText(this, "未收到遥控器声音，请唤醒遥控器后重试", Toast.LENGTH_SHORT).show()
                return@post
            }
            try {
                r.listener.results(Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(text))
                })
                Log.i(TAG, "dictation result delivered")
            } catch (_: RemoteException) { Log.i(TAG, "dictation caller disconnected") }
        }
    }

    private fun sendError(listener: Callback, error: Int) {
        Log.i(TAG, "dictation error=$error")
        try { listener.error(error) } catch (_: RemoteException) { }
    }

    override fun onStopListening(listener: Callback) {
        active?.takeIf { it.listener === listener }?.let {
            it.stopRequested = true
            it.capture.cancel()
        }
    }

    override fun onCancel(listener: Callback) {
        active?.takeIf { it.listener === listener }?.let(::discard)
    }

    private fun discard(r: Request) {
        r.cancelled = true
        r.capture.cancel()
        clear(r)
        Log.i(TAG, "dictation cancelled")
    }

    private fun clear(r: Request) {
        active = null
        r.badge?.let { badge ->
            runCatching { badge.context.getSystemService(WindowManager::class.java).removeViewImmediate(badge) }
        }
        r.badge = null
    }

    override fun onDestroy() {
        active?.let(::discard)
        worker.shutdown()
        super.onDestroy()
    }
}
