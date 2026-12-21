package labs.satoru.tvagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors

internal class TaskNavigation {
    @Volatile var paused = false
    @Volatile var revision = 0
    @Volatile var window = -1
    @Volatile var dismissedAt = 0L
}

/** Task lifetime belongs to the service so dismissing the listening panel cannot lose it. */
internal class TaskRunner(private val service: AccessibilityService) {
    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val wm = service.getSystemService(WindowManager::class.java)
    private var badge: TextView? = null
    @Volatile private var active: Task? = null
    private var navigation: TaskNavigation? = null
    private var pressedWindow = -1
    private val cancelHold = Runnable { if (navigation?.paused == true) cancel(notify = true) }
    val running get() = active != null

    fun backDown(holdMillis: Long) {
        val state = navigation ?: return
        state.paused = true
        pressedWindow = state.window
        ui.postDelayed(cancelHold, holdMillis)
    }

    @Suppress("DEPRECATION")
    fun backUp(cancelled: Boolean, held: Boolean) {
        val state = navigation ?: return
        val task = active ?: return
        if (!state.paused) return
        ui.removeCallbacks(cancelHold)
        if (held) {
            cancel(notify = true)
            return
        }
        try {
            if (cancelled) return
            val root = service.rootInActiveWindow ?: return
            try {
                // A prompt may already have closed between DOWN and UP.
                if (task.app.pkg != root.packageName || (pressedWindow >= 0 && root.windowId != pressedWindow) ||
                    SystemClock.uptimeMillis() - state.dismissedAt < 900) return
                if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) {
                    state.revision++
                    badge?.text = service.getString(R.string.task_resume)
                    Log.i(TAG, "task manual back")
                }
            } finally { root.recycle() }
        } catch (_: RuntimeException) {
            finish("无法返回，请手动继续")
        } finally {
            state.paused = false
        }
    }

    fun start(task: Task) {
        cancel()
        val deadline = SystemClock.elapsedRealtime() + 45000L
        val state = TaskNavigation()
        navigation = state
        active = task
        try {
            service.serviceInfo = service.serviceInfo.apply {
                packageNames = arrayOf(task.app.pkg)
                flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_VIEW_SCROLLED or
                    AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED or AccessibilityEvent.TYPE_VIEW_FOCUSED
            }
            badge = service.showBadge(service.getString(R.string.task_launch))
            Catalog(service).launch(task.app)
        } catch (e: Exception) {
            Log.w(TAG, "launch failed " + e.javaClass.simpleName)
            finish("无法启动应用，请检查无障碍服务")
            return
        }
        ui.postDelayed({ if (active === task) finish("任务超时，已停止") }, 45000L)
        worker.execute {
            fun guard() {
                while (true) {
                    if (active !== task || Thread.interrupted() || SystemClock.elapsedRealtime() >= deadline)
                        throw CancellationException()
                    if (!state.paused) return
                    Thread.sleep(20)
                }
            }
            var success = false
            val message = try {
                val loop = TaskLoop(Planner(Assistant(service.filesDir, ::guard)), WindowSurface(service, task, state, ::guard))
                Log.i(TAG, "task playback=" + (Playback.from(task) != null))
                loop.run(task, ::guard) { round, action ->
                    Log.i(TAG, "task round=$round action=$action")
                    ui.post {
                        if (active === task) badge?.text = when (action) {
                            "loading" -> service.getString(R.string.task_loading)
                            "assist" -> service.getString(R.string.task_assist)
                            "dismiss", "resume" -> service.getString(R.string.task_resume)
                            else -> service.getString(R.string.task_step, round)
                        }
                    }
                }.also { success = true }
            } catch (_: CancellationException) {
                return@execute
            } catch (e: Halt) {
                Log.i(TAG, "task stopped " + e.notice.substringBefore('「'))
                e.notice
            } catch (e: Exception) {
                Log.w(TAG, "task error " + e.javaClass.simpleName)
                "任务中断，请手动继续"
            }
            ui.post {
                if (active === task) {
                    Log.i(TAG, "task verified=$success")
                    finish(message)
                }
            }
        }
    }

    fun cancel(notify: Boolean = false) {
        if (running) {
            Log.i(TAG, "task cancelled")
            finish(if (notify) "已取消" else null)
        }
    }

    private fun finish(notice: String?) {
        active = null
        navigation = null
        ui.removeCallbacksAndMessages(null)
        badge?.let { runCatching { wm.removeViewImmediate(it) } }
        badge = null
        runCatching {
            service.serviceInfo = service.serviceInfo.apply {
                eventTypes = 0
                packageNames = null
                flags = flags and android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS.inv()
            }
        }
        if (notice != null) Toast.makeText(service, notice, Toast.LENGTH_LONG).show()
    }

    fun close() {
        cancel()
        worker.shutdownNow()
    }
}

internal fun AccessibilityService.showBadge(title: String): TextView {
    val service = this
    val wm = getSystemService(WindowManager::class.java)
    val density = resources.displayMetrics.density
    fun dp(units: Int) = (density * units).toInt()
    val text = TextView(service).apply {
        text = title
        textSize = 17f
        setTextColor(Color.WHITE)
        setPadding(dp(20), dp(12), dp(20), dp(12))
        compoundDrawablePadding = dp(10)
        val symbol = service.getDrawable(R.drawable.ic_wave)?.mutate()?.apply {
            setTint(Color.WHITE)
            setBounds(0, 0, dp(22), dp(22))
        }
        setCompoundDrawables(symbol, null, null, null)
        background = GradientDrawable().apply {
            setColor(0xf5101010.toInt())
            cornerRadius = dp(16).toFloat()
            setStroke(dp(1), 0x36ffffff)
        }
        importantForAccessibility = TextView.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    val wrap = WindowManager.LayoutParams.WRAP_CONTENT
    wm.addView(text, WindowManager.LayoutParams(wrap, wrap,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT).apply { gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(24) })
    return text
}
