package labs.satoru.tvagent

/** A literal title can identify a card, but opening a card does not prove playback. */
internal class Playback private constructor(val query: String) {
    private val title = compact(query)
    private fun matches(value: String) = compact(value).equals(title, ignoreCase = true)

    private fun isSearch(item: Element) =
        "click" in item.actions && !item.editable && compact(item.label).lowercase() in searchLabels

    /** Some apps expose a clickable splash window for several seconds. Don't send
     * its unrelated buttons to the planner or count passive reads as actions. */
    fun awaitHome(surface: Surface, guard: () -> Unit, loading: () -> Unit): Screen {
        val start = System.nanoTime()
        var screen = surface.observe()
        guard()
        for (attempt in 0 until 22) {
            if (screen.items.any { isSearch(it) || it.editable } || pick(screen) != null) break
            if (System.nanoTime() - start >= 12_000_000_000L) break
            if (attempt == 0) loading()
            guard()
            screen = surface.observe()
            guard()
        }
        return screen
    }

    fun pick(screen: Screen): Step? {
        val searching = screen.items.any { it.editable }
        val matches = screen.items.indices.filter { id ->
            val item = screen.items[id]
            "click" in item.actions && !item.editable &&
                (!searching || item.hasIcon || item.parts.size > 1) &&
                (matches(item.label) || item.parts.count(::matches) == 1)
        }
        if (matches.size > 1) throw Halt("找到多个同名结果，请选择要播放的条目")
        val id = matches.singleOrNull() ?: return null
        val item = screen.items[id]
        if (Privacy.risky(item.label) || Privacy.sensitive(item.label) || restricted.containsMatchIn(item.label))
            throw Halt("无法安全选择这个条目，已停止")
        return Step("click", id)
    }

    private enum class Stage { BROWSE, SEARCH, TYPED, SUBMITTED, TERM }
    private var stage = Stage.BROWSE
    private var polls = 0

    fun reorient() {
        stage = Stage.BROWSE
        polls = 0
    }

    /** Only commit a transition after WindowSurface has rechecked and acted on the same node. */
    fun applied(screen: Screen, step: Step) {
        polls = 0
        stage = when (step.action) {
            "input" -> Stage.TYPED
            "enter" -> Stage.SUBMITTED
            "click" -> when {
                matches(screen.items[step.id].label) -> Stage.TERM
                screen.items.any { it.editable } -> Stage.SUBMITTED
                else -> Stage.SEARCH
            }
            else -> stage
        }
    }

    fun navigate(screen: Screen): Step? {
        fun waitForChange(message: String): Step {
            if (++polls > 2) throw Halt(message)
            return Step("wait", -1)
        }
        if (stage == Stage.TERM) return waitForChange("搜索后未找到唯一匹配的影片，请查看结果")
        val fields = screen.items.indices.filter { screen.items[it].editable }
        val search = screen.items.indices.filter { isSearch(screen.items[it]) }
        if (search.size > 1) throw Halt("有多个搜索入口，请手动选择")
        if (fields.isEmpty()) {
            if (stage == Stage.SEARCH) return waitForChange("搜索页没有可用的输入框，请手动继续")
            if (stage != Stage.BROWSE) return waitForChange("未找到完全匹配的影片，请查看搜索结果")
            // A TV launcher can draw navigation before the asynchronously loaded cards.
            if (search.isNotEmpty() && polls++ < 2) return Step("wait", -1)
            return search.singleOrNull()?.let { Step("click", it) }
        }
        val id = fields.singleOrNull() ?: throw Halt("有多个输入框，请手动选择")
        val field = screen.items[id]
        if (!field.searchField && !isSearchHint(field.label) &&
            !(stage != Stage.BROWSE && field.label == "输入框")) throw Halt("未能确认搜索框，请手动继续")
        if (field.filled && !field.matchesQuery) throw Halt("搜索框已有其他内容，已保留原文")

        // A matching history chip or completion runs a query. It does not prove playback.
        val term = screen.items.indices.singleOrNull {
            val item = screen.items[it]
            !item.editable && !item.hasIcon && item.parts.size <= 1 && "click" in item.actions &&
                matches(item.label) && !restricted.containsMatchIn(item.label)
        }
        if (term != null && (!field.filled || stage == Stage.SUBMITTED)) return Step("click", term)
        if (!field.filled) {
            if (stage == Stage.TYPED || stage == Stage.SUBMITTED)
                return waitForChange("未能确认影片搜索结果，请查看屏幕")
            if ("input" !in field.actions) throw Halt("搜索框不支持文字输入，请手动继续")
            return Step("input", id, query)
        }
        if (stage != Stage.SUBMITTED) {
            search.singleOrNull()?.let { return Step("click", it) }
            if ("enter" in field.actions) return Step("enter", id)
            if (term != null) return Step("click", term)
        }
        return waitForChange("搜索后未显示匹配的影片，请查看结果")
    }

    // A detail page may require a separate start. Do not choose a recommendation
    // or toggle an already present player. Require a stable title and a sole action.
    private fun startOnDetail(screen: Screen): Step? {
        if (screen.hasPlayer || screen.protectedPrompt || screen.items.any {
                it.editable || restricted.containsMatchIn(it.label) ||
                    Privacy.risky(it.label) || Privacy.sensitive(it.label)
            }) return null
        if (screen.items.none { matches(it.label) && it.actions.isEmpty() }) return null
        val index = screen.items.indices.singleOrNull { screen.items[it].actions.isNotEmpty() } ?: return null
        val button = screen.items[index]
        return if ("click" in button.actions && button.label in startLabels) Step("click", index) else null
    }

    fun verify(surface: Surface, previous: Screen, wasActive: Boolean, guard: () -> Unit): String {
        var last: Screen? = null
        var started = false
        var choice = false
        repeat(12) {
            guard()
            val current = surface.observe()
            guard()
            val titleVisible = current.items.any { matches(it.label) }
            val pause = current.items.any { it.label == "暂停" && "click" in it.actions }
            val playerOpened = current.window != previous.window || (current.hasPlayer && !previous.hasPlayer)
            val sound = surface.soundActive()
            val newSound = !wasActive && sound
            if (playerOpened && titleVisible && (newSound || pause)) return "正在播放「$title」"
            if (playerOpened && current.hasPlayer && newSound) return "已检测到播放器开始播放"
            val changed = current.window != previous.window || current.items != previous.items
            val onTarget = current.items.any { matches(it.label) && (it.actions.isEmpty() || it.selected) }
            choice = changed && !current.hasPlayer && onTarget && current.items.count { "click" in it.actions } > 1
            if (!started && changed && current == last && !sound && !pause &&
                current.revision == previous.revision && surface.revision == current.revision) {
                val start = startOnDetail(current)
                if (start != null) {
                    guard()
                    if (surface.perform(current, start)) started = true
                }
            }
            last = current
        }
        if (choice) throw Halt("已进入「$title」，请选择要播放的内容")
        throw Halt("已选中「$title」，请查看播放状态")
    }

    companion object {
        private val startLabels = setOf("播放", "立即播放", "开始播放")
        private val searchLabels = setOf("搜索", "搜一搜", "查找", "搜索影片", "搜索视频", "站内搜索", "search")
        private val searchHint = Regex("搜索|关键[词字]|查找|片名|search", RegexOption.IGNORE_CASE)
        fun isSearchHint(label: String) = searchHint.containsMatchIn(label)
        private val prefix = Regex("""^(?:请|麻烦|帮我|给我|我想|现在|打开|启动|进入|运行|一下)*$""")
        private val command = Regex("""^[，,。]?(?:并|然后|并且|帮我)?(?:继续)?播放(.+)$""")
        private val restricted = Regex("广告|付费|会员|订阅|解锁|VIP|限免|预告|试看|购买", RegexOption.IGNORE_CASE)
        private fun compact(s: String) = s.replace(" ", "")

        fun from(task: Task): Playback? {
            if (task.openOnly) return null
            val goal = compact(task.goal)
            val name = compact(task.app.name)
            val start = goal.indexOf(name, ignoreCase = true)
            if (name.isBlank()) return null
            // The planner may have resolved a spoken alias. In that case keep the
            // explicit launch boundary, without requiring the installed label twice.
            val tail = if (start >= 0 && prefix.matches(goal.take(start)))
                goal.drop(start + name.length).trimEnd('。', '！', '!', '.')
            else LaunchPhrase.parse(goal)?.tail ?: return null
            val title = command.matchEntire(tail)?.groupValues?.get(1)?.removeSurrounding("《", "》") ?: return null
            if (title.length !in 2..48 || !title.any(Char::isLetter) ||
                Privacy.risky(title) || Privacy.sensitive(title) || restricted.containsMatchIn(title)) return null
            // Preserve spaces in spoken titles. Never synthesize text to type in another app.
            val offsets = task.goal.indices.filter { task.goal[it] != ' ' }
            val first = goal.lastIndexOf(title)
            val query = task.goal.substring(offsets[first], offsets[first + title.length - 1] + 1)
            return if (query.length <= 48) Playback(query) else null
        }
    }
}
