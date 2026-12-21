package labs.satoru.tvagent

import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import java.util.concurrent.Executors

/** Draft-only checks. Neither probing nor picking a model activates a new configuration. */
internal class SettingsChecks(
    private val owner: SettingsActivity,
    private val panel: SettingsView
) {
    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newFixedThreadPool(2)
    private var revision = 0
    private var loading = false
    private var lastAction = 0
    private var pendingChoice = false
    private var models = emptyList<String>()
    internal var dialog: AlertDialog? = null
        private set
    internal var connection: (Provider, String, Boolean) -> CheckResult = { p, key, test ->
        ConnectionCheck.run(p, key, test)
    }
    private val lookup = Runnable { check(false) }
    private var changing = false
    private var paused = false
    private val closeSecret = Runnable { dialog?.dismiss() }

    val editing get() = !paused && !owner.isFinishing && !owner.isDestroyed
    val busy get() = dialog != null

    init {
        panel.endpointField.watch {
            if (!changing) {
                changing = true
                panel.keyField.text.clear()
                changing = false
                changed()
            }
        }
        panel.keyField.watch { if (!changing) changed() }
        panel.modelField.watch {
            if (!changing && !loading) panel.hint.text =
                if (models.isNotEmpty()) summary() else "可手动输入模型 ID 后测试连接"
        }
        panel.reveal.setOnClickListener { reveal() }
        panel.choose.setOnClickListener {
            if (models.isNotEmpty()) choose()
            else {
                pendingChoice = true
                if (!loading) check(false)
            }
        }
        panel.test.setOnClickListener {
            if (panel.modelField.text.isNullOrBlank()) check(false)
            else {
                val p = target(true) ?: return@setOnClickListener
                if (panel.keyField.text.isNullOrBlank()) {
                    panel.hint.setText(R.string.key_needed)
                    return@setOnClickListener
                }
                show(panel.dialogBuilder("测试连接")
                    .setMessage(p.host + "\n模型  " + p.model + "\n将发送一条简短测试请求，可能产生少量费用。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("开始测试") { _, _ -> check(true) }.create())
            }
        }
    }

    private fun EditText.watch(callback: () -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = callback()
        })
    }

    fun fill(p: Provider?, notice: String?) {
        invalidate()
        changing = true
        panel.nameField.setText(p?.title.orEmpty())
        panel.endpointField.setText(p?.endpoint.orEmpty())
        panel.modelField.setText(p?.model.orEmpty())
        panel.keyField.text.clear()
        changing = false
        panel.hint.text = notice ?: "填写接口和密钥后自动获取模型，也可手动输入。"
        if (p != null && !paused) loadKey(p)
    }

    private fun loadKey(p: Provider) {
        if (!ModelKey.configured(owner.filesDir, p)) return
        val ticket = revision
        executor.execute {
            val key = runCatching { ModelKey.read(owner.filesDir, p) }.getOrNull()
            main.post {
                if (!editing || ticket != revision) return@post
                if (key == null) {
                    panel.hint.text = "无法读取已保存的密钥，请重新输入。"
                    return@post
                }
                changing = true
                panel.keyField.setText(key)
                panel.keyField.setSelection(0)
                changing = false
                main.postDelayed(lookup, 1000)
            }
        }
    }

    private fun invalidate() {
        main.removeCallbacks(lookup)
        revision++
        pendingChoice = false
        loading = false
        models = emptyList()
        panel.choose.text = "选择模型"
    }

    private fun changed() {
        invalidate()
        panel.hint.text = "填写接口和密钥后自动获取模型，也可手动输入。"
        if (editing && !panel.keyField.text.isNullOrBlank() && !panel.endpointField.text.isNullOrBlank())
            main.postDelayed(lookup, 1000)
    }

    private fun target(test: Boolean): Provider? = try {
        Provider.create("连接检测", panel.endpointField.text.toString(),
            if (test) panel.modelField.text.toString() else "inventory")
    } catch (e: IllegalArgumentException) {
        panel.hint.text = e.message
        pendingChoice = false
        null
    }

    private fun check(test: Boolean) {
        // A quick test must not cancel a pending inventory or let the list replace its result.
        if (test && main.hasCallbacks(lookup)) check(false)
        if (!test && loading) return
        main.removeCallbacks(lookup)
        val p = target(test) ?: return
        val key = panel.keyField.text.toString().trim()
        if (!p.accepts(key)) {
            panel.hint.setText(R.string.key_needed)
            pendingChoice = false
            return
        }
        val ticket = revision
        val action = ++lastAction
        if (!test) loading = true
        panel.hint.text = if (test) "正在测试模型连接…" else "正在获取模型列表…"
        executor.execute {
            val result = connection(p, key, test)
            main.post {
                if (!editing || ticket != revision) return@post
                if (!test) {
                    loading = false
                    models = result.models
                    panel.choose.text = if (models.isEmpty()) "获取模型" else "选择模型"
                }
                if (action == lastAction) {
                    panel.hint.text = if (test && p.model != panel.modelField.text.toString().trim())
                        "模型已更改，请重新测试" else result.message
                }
                if (!test) {
                    if (pendingChoice && models.isNotEmpty() && !busy && owner.confirmation == null) choose()
                    pendingChoice = false
                }
            }
        }
    }

    private fun summary() = "已获取 " + models.size + " 个模型，可选择或手动输入"
    private fun choose() {
        val list = models
        val selected = list.indexOf(panel.modelField.text.toString())
        show(panel.dialogBuilder("选择模型")
            .setSingleChoiceItems(list.toTypedArray(), selected) { d, index ->
                panel.modelField.setText(list[index])
                panel.modelField.setSelection(0)
                d.dismiss()
            }.setNegativeButton("取消", null).create())
    }

    private fun reveal() {
        val secret = panel.keyField.text.toString()
        if (secret.isEmpty()) {
            panel.hint.setText(R.string.key_needed)
            return
        }
        show(panel.dialogBuilder("API Key · 30 秒后隐藏")
            .setMessage(secret).setPositiveButton("隐藏", null).create())
        main.postDelayed(closeSecret, 30000)
    }

    private fun show(d: AlertDialog) {
        dialog = d
        d.setOnDismissListener {
            main.removeCallbacks(closeSecret)
            if (dialog === d) dialog = null
        }
        panel.showDialog(d)
    }

    fun pause() {
        paused = true
        dialog?.dismiss()
        invalidate()
    }

    fun resume() {
        if (!paused) return
        paused = false
        if (panel.keyField.text.isNotEmpty()) {
            changed()
            return
        }
        val p = runCatching { Provider.create("连接检测", panel.endpointField.text.toString(), "inventory") }.getOrNull()
        if (p != null) loadKey(p)
    }

    fun close() {
        paused = true
        panel.keyField.text.clear()
        main.removeCallbacksAndMessages(null)
        executor.shutdownNow()
    }
}
