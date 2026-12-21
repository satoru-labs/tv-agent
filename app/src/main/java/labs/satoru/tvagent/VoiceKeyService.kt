package labs.satoru.tvagent

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent

/** Main-thread handoff. A release during cold start invalidates a pending HOLD. */
internal object ButtonPanel {
    var foreground: ProbeActivity? = null
    private var pending: ButtonAction? = null
    private var requestedAt = 0L

    fun dispatch(action: ButtonAction): Boolean {
        val activity = foreground
        if (activity != null) {
            pending = null
            activity.onButton(action)
            return false
        }
        pending = when (action) {
            ButtonAction.HOLD -> action
            ButtonAction.TAP -> if (pending == ButtonAction.TAP) null else action
            else -> null
        }
        requestedAt = SystemClock.elapsedRealtime()
        return pending != null
    }

    fun take(): ButtonAction? {
        val action = pending
        pending = null
        return action?.takeIf { SystemClock.elapsedRealtime() - requestedAt < 2000 }
    }
}

class VoiceKeyService : AccessibilityService() {
    internal companion object {
        @Volatile var connected: VoiceKeyService? = null
            private set
    }
    internal val tasks by lazy { TaskRunner(this) }
    private var consumingBack = false
    private val ui = Handler(Looper.getMainLooper())
    private val threshold by lazy { ViewConfiguration.getLongPressTimeout().toLong() }
    private val backThreshold get() = maxOf(600L, threshold)
    private val button by lazy { VoiceButton(threshold) }
    private val hold = Runnable { button.hold()?.let(::send) }

    override fun onServiceConnected() {
        connected = this
        Thread {
            runCatching { ModelKey.read(filesDir) }.onFailure { Log.w(TAG, "key import failed") }
            // Warm the embedded weights without a microphone or any model API call.
            if (connected === this) LocalSpeech.prepare(applicationContext.assets, background = true)
        }.start()
        Log.i(TAG, "voice key filter ready threshold=$threshold")
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (consumingBack) {
                if (event.action == KeyEvent.ACTION_UP) {
                    consumingBack = false
                    tasks.backUp(event.isCanceled, event.eventTime - event.downTime >= backThreshold)
                }
                return true
            }
            if (tasks.running && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                consumingBack = true
                tasks.backDown(backThreshold)
                return true
            }
            return false
        }
        if (tasks.running && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            tasks.cancel()
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val profile = RemoteProfile.find(event.device?.name, event.keyCode, event.scanCode)
                ?: return false
            if (button.device != null) cancel()
            button.down(event.deviceId, event.eventTime, profile)
            ui.postAtTime(hold, event.eventTime + threshold)
            return true
        }
        if (!button.owns(event.deviceId, event.keyCode, event.scanCode)) return false
        if (event.action == KeyEvent.ACTION_UP) {
            ui.removeCallbacks(hold)
            button.up(event.eventTime, event.isCanceled)?.let(::send)
        }
        return true
    }

    private fun send(action: ButtonAction) {
        Log.i(TAG, "voice button=$action")
        if (!ButtonPanel.dispatch(action)) return
        try {
            startActivity(Intent(this, ButtonActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) {
            ButtonPanel.take()
            Log.w(TAG, "Unable to open panel", e)
        }
    }

    private fun cancel() {
        tasks.cancel()
        ui.removeCallbacks(hold)
        button.up(SystemClock.uptimeMillis(), true)
        send(ButtonAction.CANCEL)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = cancel()
    override fun onUnbind(intent: Intent?): Boolean {
        cancel()
        if (connected === this) connected = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (connected === this) connected = null
        tasks.close()
        super.onDestroy()
    }
}
