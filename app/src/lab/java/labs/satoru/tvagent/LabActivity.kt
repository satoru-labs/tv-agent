package labs.satoru.tvagent

import android.app.Activity
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Emulator only. Consume a private one-shot fixture provided by the host, never intent data. */
class LabActivity : Activity() {
    private var started = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || started) return
        started = true
        check(android.os.Build.FINGERPRINT.contains("sdk_"))
        val service = checkNotNull(VoiceKeyService.connected)
        Thread {
            try {
                val playbackGoal = File(filesDir, "playback-goal.txt")
                val client = if (playbackGoal.isFile) Model { _, data ->
                    check("\"apps\"" in data)
                    """{"mode":"task","id":0}"""
                } else Assistant(filesDir)
                val pcm = File(filesDir, "synthetic.pcm")
                val input = File(filesDir, "goal.txt")
                val goal = if (playbackGoal.isFile) playbackGoal.readText().also { check(playbackGoal.delete()) }
                else if (pcm.isFile) {
                    val data = pcm.readBytes()
                    check(pcm.delete())
                    val shorts = ShortArray(data.size / 2)
                    ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
                    LocalSpeech.transcribe(assets, SpeechBuffer().apply { append(shorts, shorts.size) })
                } else input.readText().also { check(input.delete()) }
                val task = Planner(client).select(goal, Catalog(this).installed())
                runOnUiThread {
                    if (!isFinishing && hasWindowFocus()) service.tasks.start(task)
                    else Log.w(TAG, "lab failed lost focus")
                    finish()
                }
            } catch (e: Exception) {
                Log.w(TAG, "lab failed " + ((e as? Halt)?.notice ?: e.javaClass.simpleName))
                runOnUiThread { finish() }
            }
        }.start()
    }
}
