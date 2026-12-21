package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class VoiceDisplayTest {
    private val display = VoiceDisplay()
    private fun sample(rms: Int, peak: Int, muted: Boolean = false) =
        Frame(Level(rms, peak), "遥控器", muted, 640)

    @Test fun waitsForAudioAndTracksRealLevels() {
        display.begin("短按", true, true)
        assertEquals(Phase.CONNECTING, display.phase)
        display.push(sample(-96, -96), 1101)
        assertEquals(Phase.NO_SOUND, display.phase)
        display.push(sample(-70, -50), 1181)
        assertEquals(Phase.LISTENING, display.phase)
        assertTrue(display.hint.contains("自动"))
        display.push(sample(-10, -4), 1221)
        assertTrue(display.level(0) > display.level(1))
        display.push(sample(-50, -31), 1261)
        assertEquals(-4, display.peak)
    }

    @Test fun diagnosisAndMuteNeverAskForACommand() {
        display.begin("长按", false, false)
        display.push(sample(-45, -24), 150)
        assertTrue(display.hint.contains("仅检测"))
        display.push(sample(-96, -96, true), 180)
        assertEquals(Phase.MUTED, display.phase)
        assertTrue(display.warning)
    }

    @Test fun resetDropsOldWaveformAndPreviewWithoutLosingKeyState() {
        display.configured = true
        display.begin("长按", false, true)
        display.push(sample(-22, -10), 300)
        assertTrue(display.hint.contains("松开"))
        display.end("松键停止", 550)
        assertFalse(display.recording)
        display.message("打开电视设置", "按返回取消", Phase.PREVIEW)
        display.reset()
        assertEquals(Phase.IDLE, display.phase)
        assertTrue(display.configured)
        assertNull(display.frame)
        assertEquals(0f, display.level(0))
        assertFalse(display.title.contains("电视设置"))
    }

    @Test fun newSessionClearsError() {
        display.message("未执行操作", "请再试一次", Phase.ERROR)
        assertTrue(display.warning)
        display.begin("长按", false, true)
        assertFalse(display.warning)
        assertEquals(Phase.CONNECTING, display.phase)
    }
}
