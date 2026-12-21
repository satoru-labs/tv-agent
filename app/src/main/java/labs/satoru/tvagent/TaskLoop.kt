package labs.satoru.tvagent

internal interface Surface {
    val revision: Int get() = 0
    fun observe(): Screen
    fun soundActive(): Boolean = false
    /** Compare a fresh snapshot with the one the model saw, and use only the fresh node. */
    fun perform(expected: Screen, step: Step): Boolean
}

internal class TaskLoop(private val planner: Planner, private val source: Surface) {
    // In a closed list of choices, never substitute one named item for a missing one.
    // Mixed navigation pages and editable / scrollable surfaces still use the planner.
    private fun grounded(task: Task, screen: Screen, proposed: Step): Step {
        if (proposed.action != "click") return proposed
        val controls = screen.items.filter { it.actions.isNotEmpty() }
        if (controls.size < 2 || controls.any { it.actions != setOf("click") || it.editable }) return proposed
        fun normalized(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
        val name = normalized(screen.items[proposed.id].label)
        val request = normalized(task.goal)
        if (name.isBlank() || name !in request || controls.count { normalized(it.label) == name } != 1)
            return Step("stop", -1)
        return proposed
    }

    fun run(task: Task, guard: () -> Unit, progress: (Int, String) -> Unit): String {
        val history = mutableListOf<String>()
        val issued = mutableSetOf<Pair<Screen, Step>>()
        var last: Screen? = null
        var waits = 0
        var stale = 0
        var initial: Screen? = null
        val playback = Playback.from(task)
        var currentRound = 1
        val surface = ResumingSurface(source, guard) { progress(currentRound, it) }
        var revision = source.revision
        fun propose(screen: Screen): Step = try {
            planner.next(task, screen, history)
        } catch (error: Halt) {
            // A late rejection from the previous screen is stale too.
            guard()
            if (surface.revision == screen.revision) throw error
            Step("wait", -1)
        }
        for (round in 0 until 10) {
            guard()
            currentRound = round + 1
            progress(round + 1, "observe")
            val screen = if (round == 0 && playback != null)
                playback.awaitHome(surface, guard) { progress(1, "loading") }
            else surface.observe()
            guard()
            if (task.openOnly) return "已打开" + task.app.name
            if (screen.revision != surface.revision) continue
            if (screen.revision != revision) {
                revision = screen.revision
                history.clear()
                last = null
                playback?.reorient()
            }
            if (screen.items.isEmpty()) throw Halt("当前界面没有可用控件，请手动操作")
            if (initial == null) initial = screen
            waits = if (screen == last) waits + 1 else 0
            if (waits > 2) throw Halt("界面没有变化，已停止")
            // A single read-only result named literally at the end of the request needs
            // no further model call. It still has to be new and stable on a second read.
            val result = screen.items.singleOrNull()
            val exactResult = issued.isNotEmpty() && result != null &&
                !result.editable && result.actions.isEmpty() && result.label.length >= 3 &&
                !Privacy.risky(result.label) && !Privacy.sensitive(result.label) &&
                task.goal.trimEnd('。', '！', '!').endsWith(result.label)
            val card = playback?.pick(screen)
            val step = when {
                card != null -> card
                playback != null -> playback.navigate(screen) ?: run {
                    // A proposed scroll may expose another title. A model-selected
                    // lookalike must never bypass the explicit playback matcher.
                    val proposed = propose(screen)
                    if (proposed.action in setOf("scroll_forward", "scroll_backward", "wait")) proposed
                    else Step("stop", -1)
                }
                exactResult -> Step("done", 0)
                else -> grounded(task, screen, propose(screen))
            }
            guard()
            if (surface.revision != screen.revision) continue
            progress(round + 1, step.action)
            when (step.action) {
                "stop" -> throw Halt(if (playback != null) "没有找到影片或可用的搜索入口，请手动继续"
                    else "当前界面无法继续，请手动操作")
                "wait" -> {
                    last = screen
                    continue
                }
                "done" -> {
                    val evidence = screen.items[step.id]
                    if (surface.observe() != screen) {
                        if (++stale > 2) throw Halt("界面持续变化，无法确认结果")
                        continue
                    }
                    guard()
                    if (issued.isEmpty() || initial.items.any { it.label == evidence.label && it.selected == evidence.selected })
                        throw Halt("未能确认结果，请查看屏幕")
                    return "当前界面显示「" + evidence.label.take(22) + "」"
                }
                else -> {
                    if (issued.size >= 7 || screen to step in issued)
                        throw Halt("操作重复或步骤过多，已停止")
                    guard()
                    val wasActive = card != null && surface.soundActive()
                    if (!surface.perform(screen, step)) {
                        if (++stale > 2) throw Halt("控件已变化，已停止")
                        continue
                    }
                    if (card != null) return playback.verify(surface, screen, wasActive, guard)
                    playback?.applied(screen, step)
                    issued.add(screen to step)
                    last = screen
                    history += step.action + " " + screen.items[step.id].label +
                        if (step.action == "input") " " + step.value else ""
                }
            }
        }
        throw Halt("未能在限定步数内确认结果")
    }
}
