package labs.satoru.tvagent

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo as Node

/** No node references are held while waiting for inference. Never traverse other packages. */
@Suppress("DEPRECATION")
internal class WindowSurface(
    private val service: AccessibilityService,
    private val task: Task,
    private val navigation: TaskNavigation = TaskNavigation(),
    private val guard: () -> Unit
) : Surface {
    override val revision get() = navigation.revision
    private var entered = false
    private val playback = Playback.from(task)
    override fun soundActive(): Boolean =
        service.getSystemService(android.media.AudioManager::class.java).isMusicActive
    private val actions = mapOf(
        "click" to Node.ACTION_CLICK, "focus" to Node.ACTION_FOCUS,
        "input" to Node.ACTION_SET_TEXT, "enter" to Node.AccessibilityAction.ACTION_IME_ENTER.id,
        "scroll_forward" to Node.ACTION_SCROLL_FORWARD, "scroll_backward" to Node.ACTION_SCROLL_BACKWARD
    )

    override fun observe(): Screen {
        // Give the new window and the accessibility cache time to settle.
        Thread.sleep(if (entered) 550 else 350)
        for (attempt in 0..18) {
            guard()
            val screen = snapshot()
            if (screen != null) {
                entered = true
                if (task.openOnly || screen.items.isNotEmpty() || attempt >= 4) return screen
            } else if (entered && attempt >= 6) throw Halt("前台应用已变化，已停止")
            Thread.sleep(250)
        }
        throw Halt("未能确认应用已打开")
    }

    override fun perform(expected: Screen, step: Step): Boolean {
        var performed = false
        snapshot { screen, nodes ->
            if (screen != expected) return@snapshot
            if (step.action == "back") {
                if (Interruption.dismissal(screen) != step) throw Halt("页面没有明确的返回提示")
                guard()
                if (screen.revision != revision) return@snapshot
                navigation.dismissedAt = SystemClock.uptimeMillis()
                performed = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                if (!performed) throw Halt("应用未接受返回，请手动继续")
                return@snapshot
            }
            val node = nodes[step.id]
            if (node.packageName != task.app.pkg || !node.isVisibleToUser || !node.isEnabled ||
                step.action !in screen.items[step.id].actions) throw Halt("目标控件不可用")
            val args = if (step.action == "input") Bundle().apply {
                putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, step.value)
            } else null
            guard()
            if (screen.revision != revision) return@snapshot
            if (step == Interruption.dismissal(screen)) navigation.dismissedAt = SystemClock.uptimeMillis()
            if (!node.performAction(actions.getValue(step.action), args)) throw Halt("应用未接受操作，请手动继续")
            performed = true
        } ?: if (expected.revision == revision) throw Halt("目标窗口已离开，已停止") else return false
        return performed
    }

    private fun snapshot(use: ((Screen, List<Node>) -> Unit)? = null): Screen? {
        guard()
        val version = revision
        val root = service.rootInActiveWindow ?: return null
        val collected = arrayListOf(root)
        try {
            if (root.packageName != task.app.pkg || !root.refresh() || root.packageName != task.app.pkg) return null
            navigation.window = root.windowId
            if (task.openOnly) return Screen(root.windowId, emptyList(), revision = version)
            val frame = Rect().also { root.getBoundsInScreen(it) }
            val items = mutableListOf<Element>()
            val nodes = mutableListOf<Node>()
            var icons = 0
            var player = false
            var protectedPrompt = false
            fun walk(node: Node, path: String, depth: Int): String {
                guard()
                if (node.packageName != task.app.pkg || node.windowId != root.windowId) return ""
                if (depth > 24) throw Halt("页面层级过深，请手动操作")
                if (!node.isVisibleToUser && node !== root) return ""
                val type = node.inputType
                val variation = type and InputType.TYPE_MASK_VARIATION
                val password = when (type and InputType.TYPE_MASK_CLASS) {
                    InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    InputType.TYPE_CLASS_TEXT -> variation in setOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
                        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                    else -> false
                }
                if (node.isPassword || password) throw Halt("涉及密码输入，已停止")
                val resource = node.viewIdResourceName?.substringAfterLast('/').orEmpty()
                if (privateIdentifier.containsMatchIn(resource)) return BLOCKED
                if (node.className?.toString()?.substringAfterLast('.') in playerClasses)
                    player = true
                val editable = node.isEditable
                val previousIcons = icons
                if (node.className?.endsWith("ImageView") == true) icons++
                val own = Privacy.clean(if (editable) node.hintText?.toString().orEmpty()
                    else (node.text?.takeIf { it.isNotBlank() } ?: node.contentDescription)?.toString().orEmpty())
                val children = mutableListOf<String>()
                for (i in 0 until node.childCount) {
                    if (collected.size >= 420) throw Halt("当前页面控件过多，请手动操作")
                    val child = node.getChild(i) ?: continue
                    collected += child
                    val label = walk(child, "$path.$i", depth + 1)
                    if (label.isNotBlank()) children.add(label)
                }
                val description = node.contentDescription?.toString().orEmpty()
                if (Interruption.protected(own) || Interruption.protected(description)) protectedPrompt = true
                if (Privacy.sensitive(description) || Privacy.risky(description)) return BLOCKED
                val ambiguous = BLOCKED in children || children.size > 3
                if (ambiguous && (!node.isScrollable || node.isClickable)) return BLOCKED
                // Layout containers often sit between the actionable ancestor and its label.
                // Propagate unambiguous text through wrappers, but never merge separate controls.
                val group = if (ambiguous) "" else children.joinToString(" ")
                if (own.isBlank() && !editable && !node.isClickable && !node.isFocusable && !node.isScrollable)
                    return group.takeIf { it.length <= 60 } ?: BLOCKED
                val text = own.ifBlank {
                    if (editable) "输入框" else if (node.isClickable || node.isFocusable)
                        group else ""
                }
                if (Privacy.sensitive(text) || Privacy.risky(text) ||
                    (node.isClickable && node.isCheckable)) return BLOCKED
                val supported = node.actionList.map { it.id }
                val allowed = actions.filter { (name, code) ->
                    node.isEnabled && code in supported && when (name) {
                        "input" -> editable
                        "enter" -> editable && node.isFocused
                        "click" -> node.isClickable && !node.isCheckable && text.isNotEmpty()
                        "focus" -> node.isFocusable && !node.isFocused && text.isNotEmpty()
                        else -> node.isScrollable
                    }
                }.keys.toMutableSet()
                // Prefer a direct action when the same control also offers redundant focus.
                if ("click" in allowed || "input" in allowed) allowed.remove("focus")
                if ("input" in allowed) allowed.remove("click")
                if (text.length <= 60 && (allowed.isNotEmpty() || own.isNotBlank()) && node.isVisibleToUser) {
                    val bounds = Rect().also { node.getBoundsInScreen(it) }
                    if (!bounds.isEmpty) {
                        val identity = "$path/$bounds/$resource/" + node.className
                        val band = if (bounds.centerY() < frame.top + frame.height() / 5) "顶部"
                            else if (bounds.centerY() > frame.bottom - frame.height() / 5) "底部" else "中部"
                        val filled = editable && !node.isShowingHintText && !node.text.isNullOrBlank()
                        // IDs are local change detectors and privacy guards, never action hints.
                        val searchField = editable && (node.className?.toString() == android.widget.SearchView::class.java.name ||
                            Playback.isSearchHint(description))
                        items += Element(text.ifBlank { "滚动区域" }, allowed, identity, editable, node.isSelected,
                            node.isFocused, filled,
                            band, icons > previousIcons,
                            if (own.isBlank() && !ambiguous && "click" in allowed) children.toList() else emptyList(),
                            searchField, filled && playback != null && playback.query == node.text?.toString())
                        nodes += node
                    }
                }
                return if (node.isClickable || editable) BLOCKED else text
            }
            walk(root, "0", 0)
            val labeledControls = items.filter { it.actions.isNotEmpty() }.mapTo(hashSetOf()) { it.label }
            val order = items.indices.filter { items[it].actions.isNotEmpty() || items[it].label !in labeledControls }
                .sortedBy { items[it].actions.isEmpty() }.take(56)
            guard()
            if (version != revision) return null
            val screen = Screen(root.windowId, order.map { items[it] }, player, protectedPrompt, version)
            use?.invoke(screen, order.map { nodes[it] })
            return screen
        } finally {
            collected.forEach { it.recycle() }
        }
    }

    private companion object {
        val playerClasses = setOf("SurfaceView", "TextureView", "VideoView", "PlayerView")
        const val BLOCKED = "[已隐藏]"
        val privateIdentifier = Regex(
            "account|avatar|profile|nick_?name|user_?(name|id|info)|email|phone|address|password|auth_?code|qr_?code",
            RegexOption.IGNORE_CASE
        )
    }
}
