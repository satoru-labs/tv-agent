package test.atlas

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import android.widget.EditText

/** An independent client of Android's default SpeechRecognizer, only on a disposable AVD. */
class DictationCheck : Activity(), RecognitionListener {
    private var recognizer: SpeechRecognizer? = null
    private lateinit var input: EditText
    private var ready = false
    private var ended = false
    private var cancelled = false
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        check(Build.FINGERPRINT.contains("sdk_"))
        check(Settings.Secure.getString(contentResolver, "voice_recognition_service")
            ?.startsWith("labs.satoru.tvagent") == true)
        input = EditText(this).apply { showSoftInputOnFocus = false }
        setContentView(input)
    }

    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (!focus || recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(this@DictationCheck)
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {
        ready = true
        Log.i("TestDictation", "ready")
        when (intent.getStringExtra("mode")) {
            "cancel" -> {
                cancelled = true
                recognizer?.cancel()
                input.postDelayed({ Log.i("TestDictation", "cancelled empty=" + input.text.isEmpty()) }, 1800)
            }
            "stop" -> recognizer?.stopListening()
        }
    }
    override fun onEndOfSpeech() { ended = true }
    override fun onResults(results: Bundle) {
        val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        input.setText(text)
        val ok = ready && !cancelled && (ended || intent.getStringExtra("mode") == "stop") &&
            "打开" in input.text && "设置" in input.text
        Log.i("TestDictation", "fieldMatch=$ok")
    }
    override fun onError(error: Int) { Log.i("TestDictation", "error=$error") }
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onDestroy() {
        recognizer?.destroy()
        super.onDestroy()
    }
}
