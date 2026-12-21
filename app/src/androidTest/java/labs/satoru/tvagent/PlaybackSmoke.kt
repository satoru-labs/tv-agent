package labs.satoru.tvagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Instrumentation
import android.app.UiAutomation
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent

private fun Instrumentation.reader(auto: UiAutomation): AccessibilityService {
    auto.serviceInfo = auto.serviceInfo.apply {
        flags = (flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS) and
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv()
    }
    return object : AccessibilityService() {
        init { attachBaseContext(targetContext) }
        override fun getRootInActiveWindow() = auto.rootInActiveWindow
        override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
        override fun onInterrupt() = Unit
    }
}

/** Explicitly scoped test. Allow one confirmed Back, never dispatch a click or contact a provider. */
internal fun Instrumentation.checkInterruption(report: Bundle, pkg: String, destination: String) {
    val target = Catalog(targetContext).installed().single { it.pkg == pkg }
    val task = Task("打开${target.name}播放$destination", target, false)
    val playback = checkNotNull(Playback.from(task))
    val auto = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    check(auto.rootInActiveWindow?.packageName == target.pkg)
    val window = WindowSurface(reader(auto), task) {}
    val restricted = object : Surface by window {
        var sent = false
        override fun perform(expected: Screen, step: Step): Boolean {
            check(!sent && step == Step("back", -1))
            check(window.observe() == expected && Interruption.dismissal(expected) == step)
            check(auto.rootInActiveWindow?.let { it.packageName == pkg && it.windowId == expected.window } == true)
            sent = true
            check(auto.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK))
            report.putBoolean("back", true)
            return true
        }
    }
    val surface = ResumingSurface(restricted, {}) { report.putString("phase", it) }
    val screen = playback.awaitHome(surface, {}) {}
    check(restricted.sent) { "No explicit Back instruction" }
    check(playback.pick(screen)?.action == "click") { "No unique destination" }
    report.putBoolean("destinationAvailable", true)
}

/** Drive a separate app with the same snapshot, dispatch and verification code as the TV. */
internal fun Instrumentation.checkPlaybackJourney(report: Bundle, fixturePackage: String) {
    check(android.os.Build.FINGERPRINT.contains("sdk_"))
    val auto = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    val adapter = reader(auto)
    val target = Catalog(targetContext).installed().single { it.pkg == fixturePackage }
    check(auto.rootInActiveWindow?.packageName == target.pkg)
    val planner = Planner { _, data ->
        check("\"apps\"" in data)
        """{"mode":"task","id":0}"""
    }
    val task = planner.select("打开${target.name}播放夜空纪事", listOf(target))
    val steps = mutableListOf<String>()
    val result = TaskLoop(planner, WindowSurface(adapter, task) {}).run(task, {}) { _, action ->
        if (action != "observe") steps += action
        report.putString("steps", steps.joinToString())
    }
    check(result == "正在播放「夜空纪事」")
    check(steps.filterNot { it == "wait" } == listOf("click", "input", "click", "click"))
}
