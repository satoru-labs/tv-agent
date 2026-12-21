package labs.satoru.tvagent

import android.content.Context
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Test the Android callbacks and real decoder without a remote or any microphone access. */
internal class LabDictationService : DictationService() {
    override fun listen(context: Context, capture: Capture, receive: (Frame) -> Unit): String {
        check(Build.FINGERPRINT.contains("sdk_"))
        val f = File(filesDir, "dictation.pcm")
        val data = f.readBytes()
        check(f.delete())
        val pcm = ShortArray(data.size / 2)
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm)
        requireNotNull(capture.speech).append(pcm, pcm.size)
        receive(Frame(Level.measure(pcm, pcm.size), "fixture", false, pcm.size.toLong()))
        Thread.sleep(600)
        return "说话结束"
    }
}
