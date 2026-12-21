package labs.satoru.tvagent

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class SettingsActivity : Activity() {
    private lateinit var panel: SettingsView
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    internal var confirmation: AlertDialog? = null
        private set
    internal lateinit var checks: SettingsChecks
        private set
    private var generation = 0
    private var starting = false
    private var pairing: Pairing? = null
    private var saving = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        panel = SettingsView(this)
        setContentView(panel)
        checks = SettingsChecks(this, panel)
        panel.profiles.setOnClickListener { if (!saving) selectProfile() }
        val fields = listOf(panel.nameField, panel.endpointField, panel.keyField, panel.modelField)
        val keyboard = getSystemService(InputMethodManager::class.java)
        fields.forEachIndexed { index, field ->
            fun move(down: Boolean) {
                keyboard.hideSoftInputFromWindow(field.windowToken, 0)
                if (down) (fields.getOrNull(index + 1) ?: panel.save).requestFocus()
                else (fields.getOrNull(index - 1) ?: panel.profiles).requestFocus()
            }
            field.showSoftInputOnFocus = false
            field.setOnClickListener { keyboard.showSoftInput(it, InputMethodManager.SHOW_IMPLICIT) }
            field.setOnKeyListener { v, code, event ->
                if (event.action != KeyEvent.ACTION_DOWN) false else when (code) {
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> {
                        move(code == KeyEvent.KEYCODE_DPAD_DOWN)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val typing = v.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
                        if (typing) false else when (field) {
                            panel.keyField -> panel.reveal.requestFocus()
                            panel.modelField -> panel.choose.requestFocus()
                            else -> false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        keyboard.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT)
                        true
                    }
                    else -> false
                }
            }
            field.setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_DONE) { move(true); true } else false
            }
        }
        panel.pair.setOnClickListener {
            if (pairing != null || starting) stopPairing() else if (!saving) beginPairing()
        }
        panel.save.setOnClickListener {
            if (saving) return@setOnClickListener
            val p = try { form() } catch (e: IllegalArgumentException) {
                panel.hint.text = e.message
                return@setOnClickListener
            }
            val input = panel.keyField.text.toString().trim()
            if (input.isEmpty() && !ModelKey.configured(filesDir, p)) {
                panel.hint.setText(R.string.key_needed)
            } else if (input.isNotEmpty() && !p.accepts(input)) {
                panel.hint.setText(R.string.key_invalid)
            } else {
                stopPairing()
                val commit = { update(p, "已保存并启用 " + p.title) { ModelKey.save(filesDir, p, input) } }
                if (p.endpoint != current()?.endpoint)
                    confirm("启用新的接口？", disclosure(p), "保存并启用", yes = commit)
                else commit()
            }
        }
        panel.clear.setOnClickListener {
            if (saving) return@setOnClickListener
            val p = runCatching { form() }.getOrNull()
            if (p == null || !ModelKey.configured(filesDir, p)) {
                panel.hint.text = "当前接口没有已保存的密钥。"
            } else {
                stopPairing()
                confirm("清除 " + p.host + " 的密钥？", p.endpoint + "\n仅清除该接口的本机密钥，不会撤销云端凭据。", "清除") {
                    update(p, "已清除该接口的密钥") { ModelKey.clear(filesDir, p) }
                }
            }
        }
        val active = current()
        fill(active?.takeIf { ModelKey.configured(filesDir, it) })
        panel.nameField.requestFocus()
    }

    private fun current() = runCatching { ModelKey.active(filesDir) }.getOrNull()

    private fun form() = Provider.create(panel.nameField.text.toString(), panel.endpointField.text.toString(),
        panel.modelField.text.toString())

    private fun fill(p: Provider?, notice: String? = null) {
        val active = current()
        panel.current.text = if (active != null && ModelKey.configured(filesDir, active))
            getString(R.string.active_profile, active.title, active.model) else "当前仅使用本机功能"
        checks.fill(p, notice)
    }

    private fun selectProfile() {
        stopPairing()
        val saved = ModelKey.profiles(filesDir).filter { ModelKey.configured(filesDir, it) }
        val labels = listOf("＋  新增提供商") + saved.map { it.title + "  ·  " + it.model + "\n" + it.host }
        val dialog = panel.dialogBuilder("切换或新增配置")
            .setItems(labels.toTypedArray()) { _, index ->
                fill(saved.getOrNull(index - 1))
                panel.nameField.requestFocus()
            }.create()
        dialog.setOnDismissListener { if (confirmation === dialog) confirmation = null }
        confirmation = dialog
        panel.showDialog(dialog)
    }

    private fun disclosure(p: Provider) = "目标主机  " + p.host + "\n" + p.endpoint +
        "\n提供商  " + p.title + "\n模型  " + p.model +
        "\n启用后将向此地址发送密钥和脱敏任务文字，可能产生费用。"

    private fun update(p: Provider, success: String, write: () -> Unit) {
        if (saving) return
        saving = true
        panel.hint.text = "正在保存…"
        worker.execute {
            val ok = runCatching(write).isSuccess
            main.post {
                saving = false
                if (!isFinishing && !isDestroyed) {
                    if (ok) fill(p, success) else panel.hint.text = "保存失败，请检查密钥并重试。"
                }
            }
        }
    }

    private fun confirm(title: String, message: String, action: String, onDismiss: () -> Unit = {}, yes: () -> Unit) {
        val dialog = panel.dialogBuilder(title).setMessage(message)
            .setNegativeButton("取消", null).setPositiveButton(action) { _, _ -> yes() }.create()
        dialog.setOnDismissListener {
            if (confirmation === dialog) confirmation = null
            onDismiss()
        }
        confirmation = dialog
        panel.showDialog(dialog)
    }

    // Called on the pairing worker. A QR alone is never permission to read a stored secret.
    private fun approveReveal(ticket: Int, code: String): Boolean {
        val done = CountDownLatch(1)
        val approved = AtomicBoolean(false)
        main.post {
            if (ticket != generation || !checks.editing || checks.busy || confirmation != null) {
                done.countDown()
                return@post
            }
            confirm("允许手机显示完整 API Key？",
                "请核对手机确认码   $code\n只有你本人正在查看密钥且确认码一致时，才允许显示。",
                "允许显示", { done.countDown() }) { approved.set(true) }
            val dialog = confirmation
            main.postDelayed({ if (confirmation === dialog) dialog?.dismiss() }, 30000)
        }
        return done.await(30, TimeUnit.SECONDS) && approved.get()
    }

    private fun beginPairing() {
        val ticket = ++generation
        val p = runCatching { form() }.getOrNull()
        starting = true
        panel.pair.text = "取消配对"
        panel.phoneHint.text = "正在生成限时二维码…"
        worker.execute {
            var server: Pairing? = null
            try {
                val address = LocalCommands.lanAddresses().firstOrNull() ?: error("No LAN")
                val bound = p?.takeIf { ModelKey.configured(filesDir, it) }
                val phone = PhoneChecks(bound, { ModelKey.read(filesDir, it) },
                    { code -> approveReveal(ticket, code) }, checks.connection)
                server = Pairing(InetAddress.getByName(address), { name ->
                    assets.open("pair/$name").use { it.readBytes() }
                }, checks = phone)
                val bitmap = qr(server.listen(p), panel.qrSize)
                main.post {
                    if (generation != ticket) {
                        server.close()
                        bitmap.recycle()
                        return@post
                    }
                    starting = false
                    pairing = server
                    panel.image.setImageBitmap(bitmap)
                    panel.phoneTitle.text = "扫码输入"
                    panel.footer.text = "仅在可信家庭网络扫码。请勿转发二维码，推送后需在电视上确认。"
                    updateCountdown.run()
                    worker.execute {
                        val draft = server.receive()
                        main.post { received(ticket, draft) }
                    }
                }
            } catch (_: Exception) {
                server?.close()
                main.post {
                    if (ticket == generation) {
                        stopPairing()
                        panel.phoneHint.setText(R.string.pair_error)
                    }
                }
            }
        }
    }

    private val updateCountdown = object : Runnable {
        override fun run() {
            val session = pairing ?: return
            val seconds = session.seconds
            if (seconds == 0L) {
                stopPairing()
                panel.phoneHint.text = "二维码已过期，请重新生成"
                return
            }
            panel.phoneHint.text = getString(R.string.pair_countdown, seconds)
            main.postDelayed(this, 1000)
        }
    }

    private fun stopPairing() {
        generation++
        starting = false
        main.removeCallbacks(updateCountdown)
        pairing?.close()
        pairing = null
        panel.phoneTitle.text = "手机输入"
        panel.pair.text = "生成二维码"
        panel.phoneHint.setText(R.string.pair_hint)
        panel.image.setImageResource(R.drawable.ic_scan)
        panel.footer.setText(R.string.provider_notice)
    }

    private fun received(ticket: Int, draft: PhoneDraft?) {
        if (ticket != generation || isFinishing || isDestroyed) {
            draft?.close()
            return
        }
        stopPairing()
        if (draft == null) {
            panel.phoneHint.text = "配对已结束，请重新生成"
            return
        }
        val p = draft.provider
        var accepted = false
        val detail = "请核对手机确认码和接口。保存会替换该接口的密钥。\n" + disclosure(p)
        confirm("确认码   " + draft.code, detail, "保存并启用", {
            if (!accepted) draft.close()
            main.removeCallbacks(expireDraft)
        }) {
            accepted = true
            update(p, "已从手机接收并启用 " + p.title) { draft.use { it.applyTo(filesDir) } }
        }
        main.postDelayed(expireDraft, 60000)
    }

    private val expireDraft = Runnable { confirmation?.dismiss() }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode != KeyEvent.KEYCODE_ESCAPE) return super.onKeyUp(keyCode, event)
        finish()
        return true
    }

    override fun onPause() {
        stopPairing()
        confirmation?.dismiss()
        checks.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        checks.resume()
    }

    override fun onDestroy() {
        checks.close()
        worker.shutdown()
        super.onDestroy()
    }

    private fun qr(value: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { index ->
            if (matrix[index % size, index / size]) Color.BLACK else Color.WHITE
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}
