package labs.satoru.tvagent

internal enum class Phase { IDLE, CONNECTING, LISTENING, MUTED, NO_SOUND, PROCESSING, PREVIEW, RESULT, LOCAL, ERROR }
internal enum class Sheet(val title: String, val icon: Int) {
    EXAMPLES("指令示例", R.drawable.ic_examples),
    GUIDE("按键指南", R.drawable.ic_remote),
    LEVELS("语音诊断", R.drawable.ic_wave)
}

/** The UI never receives PCM, just this rolling level history and the current session. */
internal class VoiceDisplay {
    var configured = false
    var phase = Phase.IDLE
        private set
    var trigger = ""
        private set
    var frame: Frame? = null
        private set
    var elapsed = 0L
        private set
    var peak = Level.FLOOR
        private set
    var tap = false
        private set
    var control = false
        private set
    private var status = ""
    private var detail = ""
    private val history = FloatArray(128)
    private var cursor = 0

    val recording get() = when (phase) {
        Phase.CONNECTING, Phase.LISTENING, Phase.MUTED, Phase.NO_SOUND -> true
        else -> false
    }
    val warning get() = phase == Phase.ERROR || phase == Phase.MUTED || phase == Phase.NO_SOUND
    val title get() = when (phase) {
        Phase.IDLE -> "想让我做什么？"
        Phase.CONNECTING -> "正在连接遥控器"
        Phase.LISTENING -> "可以说话了"
        Phase.MUTED -> "麦克风已静音"
        Phase.NO_SOUND -> "没有收到声音"
        else -> status
    }
    val hint get() = when (phase) {
        Phase.IDLE -> if (configured) "按下遥控器上的语音键，说出你的指令" else "可说「打开」加应用全名，复杂指令请先配置模型"
        Phase.CONNECTING -> "准备好后再说话"
        Phase.MUTED -> "请检查电视的麦克风权限"
        Phase.NO_SOUND -> "请长按语音键重试"
        Phase.LISTENING -> when {
            !control -> "仅检测遥控器音量"
            tap -> "说完自动停止，或再按一次"
            else -> "说完后松开语音键"
        }
        else -> detail
    }

    fun begin(source: String, isTap: Boolean, canSubmit: Boolean) {
        status = ""
        detail = ""
        trigger = source
        tap = isTap
        control = canSubmit
        frame = null
        elapsed = 0
        peak = Level.FLOOR
        history.fill(0f)
        cursor = 0
        phase = Phase.CONNECTING
    }

    fun reset() {
        begin("", false, false)
        phase = Phase.IDLE
    }

    fun push(input: Frame, millis: Long) {
        frame = input
        elapsed = millis
        peak = maxOf(peak, input.level.peak)
        history[cursor] = ((input.level.rms + 72) / 65f).coerceIn(0f, 1f)
        cursor = (cursor + 1) % history.size
        phase = when {
            input.muted == true -> Phase.MUTED
            tap && peak == Level.FLOOR && elapsed > 1000 -> Phase.NO_SOUND
            peak == Level.FLOOR -> Phase.CONNECTING
            else -> Phase.LISTENING
        }
    }

    fun level(offset: Int) = history[(cursor + history.size - 1 - offset) % history.size]

    fun end(reason: String, millis: Long) {
        elapsed = millis
        message(reason, if (control) "按语音键重试" else "仅检测音量", Phase.RESULT)
    }

    fun message(title: String, subtitle: String, next: Phase) {
        phase = next
        status = title
        detail = subtitle
    }
}
