package labs.satoru.tvagent

import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import java.util.concurrent.Executors

class MainActivity : ProbeActivity()
class VoiceActivity : ProbeActivity()
class ButtonActivity : ProbeActivity()

private val inference = Executors.newSingleThreadExecutor()

abstract class ProbeActivity : Activity() {
    private val overlay get() = this !is MainActivity
    private val ui = Handler(Looper.getMainLooper())
    private val audio = Executors.newSingleThreadExecutor()
    private lateinit var meter: MeterView
    private var capture: Capture? = null
    @Volatile private var pendingCommand: Capture? = null
    private var choosing: AppChoices? = null
    private val abandonChoice = Runnable {
        if (choosing != null) back()
    }
    private fun clearChoice() {
        ui.removeCallbacks(abandonChoice)
        choosing = null
    }

    internal fun showChoice(options: AppChoices) {
        choosing = options
        meter.message(options.selected.app.name, options.hint, Phase.PREVIEW)
        ui.removeCallbacks(abandonChoice)
        ui.postDelayed(abandonChoice, 30000)
    }
    private var globalRequest = false
    private var pressed = false
    private var resumed = false
    private var started = 0L
    private var lastLog = 0L
    private val close = Runnable { if (overlay && capture == null && pendingCommand == null) finish() }
    private val hideLocal = Runnable { if (overlay) finish() else meter.reset() }
    private val timeout = Runnable { stop("已到 10 秒上限") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        meter = MeterView(this, overlay)
        meter.configured = ModelKey.configured(filesDir)
        setContentView(meter)
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, ::back
            )
        }
        globalRequest = this is VoiceActivity && savedInstanceState == null &&
            intent.action == Intent.ACTION_SEARCH_LONG_PRESS
        Log.i(TAG, "open overlay=$overlay longPress=$globalRequest")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (this is VoiceActivity && intent.action == Intent.ACTION_SEARCH_LONG_PRESS) {
            globalRequest = true
            if (resumed) acceptRequest()
        }
    }

    override fun onResume() {
        super.onResume()
        meter.configured = ModelKey.configured(filesDir)
        resumed = true
        ButtonPanel.foreground = this
        acceptRequest()
    }

    private fun acceptRequest() {
        val pending = if (this is ButtonActivity) ButtonPanel.take() else null
        if (pending != null) {
            onButton(pending)
        } else if (globalRequest) {
            globalRequest = false
            start("全局长按")
        } else if (this is ButtonActivity && capture == null) {
            finish()
        } else if (overlay && capture == null) {
            ui.postDelayed(close, 2500)
        }
    }

    override fun onPause() {
        resumed = false
        clearChoice()
        ui.removeCallbacks(hideLocal)
        if (ButtonPanel.foreground === this) ButtonPanel.foreground = null
        pressed = false
        if (pendingCommand != null || meter.showingLocal) meter.reset()
        pendingCommand = null
        ui.removeCallbacks(close)
        stop("已取消")
        super.onPause()
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        audio.shutdown()
        super.onDestroy()
    }

    @android.annotation.SuppressLint("GestureBackNavigation") // API 33+ uses the registered callback in onCreate.
    @Deprecated("Android TV 12 uses the legacy back callback")
    override fun onBackPressed() = back()

    private fun back() {
        clearChoice()
        ui.removeCallbacks(hideLocal)
        when {
            overlay -> {
                pendingCommand = null
                stop("已取消")
                finish()
            }
            capture != null || pendingCommand != null -> {
                pendingCommand = null
                stop("已取消")
                meter.reset()
            }
            meter.showingSheet -> {
                meter.dismissSheet()
                if (!meter.atHome) meter.reset()
            }
            !meter.atHome -> meter.reset()
            else -> finish()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (event.action == KeyEvent.ACTION_UP) back()
            return true
        }
        val down = event.action == KeyEvent.ACTION_DOWN
        val options = choosing
        if (options != null) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (down) {
                        options.move(if (event.keyCode == KeyEvent.KEYCODE_DPAD_LEFT ||
                            event.keyCode == KeyEvent.KEYCODE_DPAD_UP) -1 else 1)
                        showChoice(options)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (down && event.repeatCount == 0) {
                        clearChoice()
                        pendingCommand?.let { acceptAnswer(it, Answer.Launch(options.selected)) }
                    }
                    return true
                }
            }
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_ASSIST, KeyEvent.KEYCODE_VOICE_ASSIST -> {
                if (capture?.speech != null || pendingCommand != null) return true
                if (event.repeatCount == 0) {
                    Log.i(TAG, "key=${event.keyCode} scan=${event.scanCode} down=$down canceled=${event.isCanceled}")
                    pressed = down
                    if (down) start("遥控器按下") else stop(if (event.isCanceled) "系统取消" else "松键停止")
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                if (meter.atHome) return super.dispatchKeyEvent(event)
                if (down && event.repeatCount == 0) {
                    if (capture != null) stop("手动停止", submit = true) else {
                        ui.removeCallbacks(hideLocal)
                        pendingCommand = null
                        if (overlay) finish() else {
                            meter.dismissSheet()
                            meter.reset()
                        }
                    }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun onButton(action: ButtonAction) {
        when (action) {
            ButtonAction.TAP -> if (capture != null) stop("再次短按停止", submit = true)
                else start("遥控器短按", ListenMode.TAP, physical = true)
            ButtonAction.HOLD -> {
                if (capture != null) stop("切换遥控器")
                pressed = true
                start("遥控器长按", physical = true)
            }
            ButtonAction.RELEASE, ButtonAction.CANCEL -> {
                pressed = false
                val released = action == ButtonAction.RELEASE
                if (!released && pendingCommand != null) {
                    pendingCommand = null
                    if (overlay) finish() else meter.reset()
                }
                stop(if (released) "松键停止" else "已取消", submit = released)
            }
        }
    }

    private fun start(trigger: String, mode: ListenMode = ListenMode.HOLD, physical: Boolean = false) {
        if (!resumed || capture != null) return
        clearChoice()
        ui.removeCallbacks(hideLocal)
        pendingCommand = null
        ui.removeCallbacks(close)
        if (checkSelfPermission(RECORD_AUDIO) != PERMISSION_GRANTED) {
            meter.end("授权后请再按一次")
            requestPermissions(arrayOf(RECORD_AUDIO), 1)
            return
        }
        meter.configured = ModelKey.configured(filesDir)
        // The diagnostics sheet and exported SEARCH_LONG_PRESS never retain or decode audio.
        val canSubmit = physical && !meter.diagnosing
        val session = Capture(mode, if (canSubmit) SpeechBuffer() else null)
        capture = session
        if (canSubmit) {
            val assets = applicationContext.assets
            inference.execute { LocalSpeech.prepare(assets) }
        }
        started = SystemClock.elapsedRealtime()
        lastLog = 0L
        meter.begin(trigger, mode == ListenMode.TAP, session.speech != null)
        Log.i(TAG, "begin trigger=$trigger overlay=$overlay")
        ui.postDelayed(timeout, LIMIT)
        audio.execute {
            val result = session.run { frame ->
                ui.post {
                    if (capture === session) {
                        val now = SystemClock.elapsedRealtime()
                        meter.push(frame, now - started)
                        if (now - lastLog >= 400) {
                            Log.i(TAG, "level t=${now-started} rms=${frame.level.rms} peak=${frame.level.peak} route=${frame.route} muted=${frame.muted}")
                            lastLog = now
                        }
                    }
                }
            }
            ui.post { if (capture === session) stop(result, submit = session.endpointReached) }
        }
    }

    private fun stop(reason: String, submit: Boolean = false) {
        val session = capture ?: return
        capture = null
        session.cancel()
        ui.removeCallbacks(timeout)
        val elapsed = SystemClock.elapsedRealtime() - started
        meter.end(reason, elapsed)
        Log.i(TAG, "end reason=$reason elapsed=$elapsed samples=${meter.frame?.samples ?: 0} maxPeak=${meter.maxPeak} keyHeld=$pressed")
        val speech = session.speech
        if (submit && resumed && speech != null) {
            pendingCommand = session
            meter.message("正在本机识别", "按返回键取消", Phase.PROCESSING)
            // Queue behind the last read so that decoding starts only after recorder.release().
            audio.execute {
                inference.execute plan@{
                    try {
                        if (pendingCommand === session) {
                            val answer = try {
                                val goal = LocalSpeech.transcribe(applicationContext.assets, speech)
                                if (pendingCommand !== session) return@plan
                                LocalCommands.resolve(goal) { text ->
                                    ui.post {
                                        if (pendingCommand === session)
                                            meter.message("正在选择应用", "按返回键取消", Phase.PROCESSING)
                                    }
                                    val catalog = Catalog(applicationContext).installed()
                                    if (pendingCommand !== session) throw Halt("已取消")
                                    val planner = Planner(Assistant(filesDir) {
                                        if (pendingCommand !== session) throw Halt("已取消")
                                    })
                                    planner.resolve(text, catalog)
                                }
                            } catch (e: Halt) {
                                Answer.Failure(e.notice)
                            } catch (e: Exception) {
                                Log.w(TAG, "planning failed " + e.javaClass.simpleName)
                                Answer.Failure("无法识别目标，请重试")
                            }
                            ui.post { acceptAnswer(session, answer) }
                        }
                    } finally {
                        speech.erase()
                    }
                }
            }
        } else {
            if (speech != null) audio.execute { speech.erase() }
            if (overlay && resumed) ui.postDelayed(close, 2200)
        }
    }

    private fun acceptAnswer(session: Capture, answer: Answer) {
        if (pendingCommand !== session || !resumed || isFinishing) return
        val task = when (answer) {
            is Answer.Choose -> {
                showChoice(answer.choices)
                return
            }
            is Answer.Local -> {
                pendingCommand = null
                meter.message(answer.title, answer.hint, Phase.LOCAL)
                ui.postDelayed(hideLocal, 12000)
                return
            }
            is Answer.Failure -> {
                pendingCommand = null
                meter.message("未执行操作", answer.notice, Phase.ERROR)
                if (overlay) ui.postDelayed(close, 3400)
                return
            }
            is Answer.Launch -> answer.task
        }
        meter.message(task.goal, "即将打开 " + task.app.name + "，按返回键取消", Phase.PREVIEW)
        ui.postDelayed({
            if (pendingCommand === session && resumed && !isFinishing) {
                pendingCommand = null
                val service = VoiceKeyService.connected
                if (service != null) {
                    service.tasks.start(task)
                    if (overlay) finish() else meter.reset()
                } else {
                    meter.message("请启用 TV Agent 无障碍服务", "未执行操作", Phase.ERROR)
                    if (overlay) ui.postDelayed(close, 3400)
                }
            }
        }, 1500)
    }
}
