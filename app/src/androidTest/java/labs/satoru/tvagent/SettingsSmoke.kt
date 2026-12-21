package labs.satoru.tvagent

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import java.io.File

private val custom = Provider.create("家庭模型", "https://example.test/v1", "family/flash-7")

/** Only a fresh, disposable emulator. The TV must never import a test credential. */
internal fun Instrumentation.checkSettings(push: Boolean, report: Bundle) {
    check(Build.MODEL.contains("sdk", true) && Build.HARDWARE in setOf("ranchu", "goldfish"))
    val dir = targetContext.filesDir
    check(ModelKey.profiles(dir).none { ModelKey.configured(dir, it) })
    val monitor = addMonitor(SettingsActivity::class.java.name, null, false)
    val home = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun key(code: Int) {
        sendKeyDownUpSync(code)
        waitForIdleSync()
        Thread.sleep(230)
    }
    fun until(stage: String, duration: Long = 5000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + duration
        while (true) {
            var ok = false
            runOnMainSync { ok = check() }
            if (ok) break
            if (System.currentTimeMillis() > end) error(stage)
            Thread.sleep(120)
        }
    }
    fun draw(view: View, name: String) {
        Thread.sleep(380)
        runOnMainSync {
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(b))
            val tmp = File(targetContext.cacheDir, "view.tmp")
            tmp.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            check(tmp.renameTo(File(targetContext.cacheDir, name + ".png")))
            b.recycle()
        }
    }
    key(KeyEvent.KEYCODE_DPAD_LEFT)
    key(KeyEvent.KEYCODE_DPAD_UP)
    check((home.currentFocus as? TextView)?.text == "设置中心") { "entry focus" }
    draw(home.window.decorView,"home-settings")
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    val activity = waitForMonitorWithTimeout(monitor, 4000) as? SettingsActivity ?: error("settings launch")
    removeMonitor(monitor)
    val view = activity.findViewById<FrameLayout>(android.R.id.content).getChildAt(0) as SettingsView
    until("initial focus") { view.nameField.hasFocus() }
    draw(view, "settings-empty")
    runOnMainSync {
        activity.checks.connection = { p, _, test ->
            if (test) CheckResult(true, "连接成功，模型已回复")
            else CheckResult(true, "已获取 2 个模型，可选择或手动输入", listOf("sample-chat", p.host + "-model"))
        }
        view.nameField.setText(Provider.ZHIPU.title)
        view.endpointField.setText(Provider.ZHIPU.endpoint)
        view.modelField.setText(Provider.ZHIPU.model)
    }
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    check(view.endpointField.hasFocus())
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    check(view.keyField.hasFocus()) { "key focus" }
    val before = "a".repeat(32) + "." + "b".repeat(16)
    runOnMainSync { view.keyField.setText(before) }
    until("automatic lookup") { view.hint.text.startsWith("已获取 2") }
    draw(view, "settings-key")
    check(view.modelField.text.toString() == Provider.ZHIPU.model)
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    check(view.reveal.hasFocus())
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("secret visible") {
        activity.checks.dialog?.findViewById<TextView>(android.R.id.message)?.text.toString() == before
    }
    key(KeyEvent.KEYCODE_BACK)
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    check(view.choose.hasFocus())
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("model picker") { activity.checks.dialog?.listView?.count == 2 }
    draw(activity.checks.dialog!!.window!!.decorView, "settings-picker")
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("selected model") { view.modelField.text.toString() == "sample-chat" }
    key(KeyEvent.KEYCODE_DPAD_LEFT)
    check(view.modelField.hasFocus())
    runOnMainSync { view.modelField.setText(Provider.ZHIPU.model) }
    key(KeyEvent.KEYCODE_DPAD_DOWN)
    key(KeyEvent.KEYCODE_DPAD_LEFT)
    check(view.test.hasFocus())
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("test dialog") { activity.checks.dialog?.isShowing == true }
    draw(activity.checks.dialog!!.window!!.decorView, "settings-probe")
    check(activity.checks.dialog!!.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).hasFocus()) { "cancel by default" }
    key(KeyEvent.KEYCODE_ESCAPE)
    until("dismiss test") { activity.checks.dialog == null }
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("reopen dialog") { activity.checks.dialog?.window?.decorView?.hasWindowFocus() == true }
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("test response") { view.hint.text.startsWith("连接成功") }
    check(!ModelKey.configured(dir))
    // Trigger a probe before the one-second automatic lookup has elapsed.
    runOnMainSync {
        view.keyField.setText(before)
        view.test.performClick()
        activity.checks.dialog!!.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick()
    }
    until("rapid test") { view.hint.text.startsWith("连接成功") && activity.checks.dialog == null }
    runOnMainSync { view.choose.performClick() }
    until("rapid test preserves list") {
        activity.checks.dialog?.listView?.count == 2 && view.hint.text.startsWith("连接成功")
    }
    runOnMainSync { activity.checks.dialog!!.dismiss() }
    report.putString("pickTypeTest", "PASS")
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    check(view.save.hasFocus()) { "save focus" }
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("local save") { view.hint.text.startsWith("已保存") }
    check(ModelKey.read(dir) == before && !File(dir, "zhipu.enc").readBytes().toString(Charsets.ISO_8859_1).contains(before))
    until("masked key") { view.keyField.text.toString() == before && view.keyField.transformationMethod != null }
    until("saved model list") { view.hint.text.startsWith("已获取") }
    draw(view, "settings")
    report.putString("manual", "PASS")
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    check(view.pair.hasFocus()) { "phone focus" }
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("can cancel pairing") { view.phoneTitle.text == "扫码输入" }
    key(KeyEvent.KEYCODE_DPAD_CENTER)
    until("pairing cancelled") { view.phoneTitle.text == "手机输入" }
    if (push) {
        for (round in 1..2) {
            key(KeyEvent.KEYCODE_DPAD_CENTER)
            until("qr") { view.phoneTitle.text == "扫码输入" }
            draw(view, "pair$round")
            until("reveal prompt", 30000) { activity.confirmation?.window?.decorView?.hasWindowFocus() == true }
            val prompt = requireNotNull(activity.confirmation)
            check(prompt.getButton(android.app.AlertDialog.BUTTON_POSITIVE).text == "允许显示")
            if (round == 1) key(KeyEvent.KEYCODE_BACK) else {
                key(KeyEvent.KEYCODE_DPAD_RIGHT)
                key(KeyEvent.KEYCODE_DPAD_CENTER)
            }
            until("confirmation", 30000) { activity.confirmation?.window?.decorView?.hasWindowFocus() == true }
            check(ModelKey.active(dir) == Provider.ZHIPU && ModelKey.read(dir) == before)
            Thread.sleep(400)
            if (round == 1) {
                key(KeyEvent.KEYCODE_BACK)
                until("cancelled") { activity.hasWindowFocus() }
                check(!ModelKey.configured(dir, custom))
                report.putString("cancelled", "PASS")
            } else {
                val dialog = requireNotNull(activity.confirmation)
                report.putBoolean("cancelFocused", dialog.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).hasFocus())
                key(KeyEvent.KEYCODE_DPAD_RIGHT)
                report.putBoolean("saveFocused", dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).hasFocus())
                key(KeyEvent.KEYCODE_DPAD_CENTER)
                report.putBoolean("dialogClosed", activity.confirmation == null)
                report.putBoolean("writeFailed", view.hint.text.startsWith("保存失败"))
                until("remote save") { view.hint.text.startsWith("已从手机") }
                check(ModelKey.active(dir) == custom)
                check(ModelKey.read(dir) == "sk-" + "c".repeat(32))
                check(ModelKey.read(dir, Provider.ZHIPU) == before)
                report.putString("pushed", "PASS")
            }
        }
        fun select(p: Provider) {
            runOnMainSync { view.profiles.performClick() }
            until("list") { activity.confirmation?.window?.decorView?.hasWindowFocus() == true }
            runOnMainSync {
                val list = activity.confirmation!!.listView
                val index = (1 until list.count).single { p.title in list.getItemAtPosition(it).toString() }
                list.performItemClick(list.getChildAt(index), index, list.adapter.getItemId(index))
            }
            until("select profile") { view.nameField.text.toString() == p.title && activity.confirmation == null }
        }
        until("new masked key") { view.keyField.text.length == 35 && view.keyField.transformationMethod != null }
        runOnMainSync { view.endpointField.setText("https://other.test/v1") }
        check(view.keyField.text.isEmpty())
        val other = Provider.create("家庭模型", "https://other.test/v1", "family/flash-7")
        check(!ModelKey.configured(dir, other) && ModelKey.read(dir, other) == null)
        check(runCatching { ModelKey.save(dir, other, "") }.isFailure)
        select(Provider.ZHIPU)
        runOnMainSync { view.save.performClick() }
        until("confirm switch") { activity.confirmation?.window?.decorView?.hasWindowFocus() == true }
        runOnMainSync { activity.confirmation!!.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick() }
        until("switch back") { view.hint.text.startsWith("已保存") }
        check(ModelKey.active(dir) == Provider.ZHIPU && ModelKey.read(dir) == before)
        select(custom)
        runOnMainSync { view.clear.performClick() }
        until("clear dialog") { activity.confirmation?.window?.decorView?.hasWindowFocus() == true }
        runOnMainSync { activity.confirmation!!.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick() }
        until("clear") { view.hint.text.startsWith("已清除") }
        check(!ModelKey.configured(dir, custom) && ModelKey.read(dir) == before)
        runOnMainSync { view.profiles.performClick() }
        until("new profile") { activity.confirmation?.listView?.count == 2 }
        runOnMainSync {
            val list = activity.confirmation!!.listView
            list.performItemClick(list.getChildAt(0), 0, list.adapter.getItemId(0))
        }
        until("cleared new form") { view.nameField.text.isEmpty() && view.keyField.text.isEmpty() }
        check(ModelKey.read(dir) == before)
        report.putString("isolation", "PASS")
    }
    runOnMainSync { activity.finish() }
    waitForIdleSync()
    runOnMainSync { home.finish() }
}

/** Disposable transport check. No key is installed or returned to the caller. */
internal fun Instrumentation.checkLan(report: Bundle) {
    val files = targetContext.filesDir
    val provider = ModelKey.active(files)
    val keyPresent = ModelKey.configured(files, provider)
    if (keyPresent) check(!ModelKey.read(files, provider).isNullOrEmpty())
    if (keyPresent && provider == Provider.ZHIPU) {
        val key = requireNotNull(ModelKey.read(files, provider))
        val list = ConnectionCheck.run(provider, key, false)
        report.putString("inventory", list.message)
        report.putString("modelProbe", ConnectionCheck.run(provider, key, true).message)
    }
    val address = requireNotNull(LocalCommands.lanAddresses().firstOrNull())
    Pairing(java.net.InetAddress.getByName(address), { name ->
        targetContext.assets.open("pair/$name").use { it.readBytes() }
    }, checks = PhoneChecks(null, { null }, { false }) { p, _, test ->
        require(p.endpoint == custom.endpoint)
        if (test) CheckResult(true, "连接成功") else CheckResult(true, "已获取模型", listOf(custom.model))
    }).use { server ->
        val link = server.listen(provider)
        sendStatus(1, Bundle().apply { putString("testLink", link) })
        requireNotNull(server.receive()).use {
            check(it.provider == custom)
            report.putString("compare", it.code)
        }
    }
    check(provider == ModelKey.active(files) && keyPresent == ModelKey.configured(files, provider))
    report.putString("existing", if (keyPresent) "PRESERVED" else "NONE")
    report.putString("lanPush", "PASS")
}
