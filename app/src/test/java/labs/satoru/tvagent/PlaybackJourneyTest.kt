package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class PlaybackJourneyTest {
    private val app = App("星海放映厅", "example", "", "")
    private val title = "夜空纪事"
    private val goal = "打开${app.name}播放$title"
    private val search = Element("搜索", setOf("click"), "entry", hasIcon = true)
    private val other = Element("其他内容", setOf("click"), "other")
    private val card = Element("来源 1 $title", setOf("click"), "card",
        parts = listOf("来源", "1", title))
    private val home = Screen(1, listOf(search, other))
    private val field = Element("关键字", setOf("input", "enter"), "entry-field", editable = true, focused = true)
    private val editor = Screen(2, listOf(field))
    private val term = Element(title, setOf("click"), "history")
    private val results = Screen(4, listOf(card))
    private val player = Screen(3, listOf(Element(title, emptySet(), "name")), hasPlayer = true)
    private val stop = """{"action":"stop","id":-1}"""

    private class Journey(vararg val pages: Screen) : Surface {
        val steps = mutableListOf<Step>()
        override fun observe() = pages[steps.size.coerceAtMost(pages.lastIndex)]
        override fun perform(expected: Screen, step: Step): Boolean {
            assertEquals(observe(), expected)
            steps += step
            return true
        }
        override fun soundActive() = observe().hasPlayer
    }

    private fun run(surface: Journey, utterance: String = goal, response: String = stop): String {
        val planner = Planner { _, text ->
            if ("\"apps\"" in text) """{"mode":"task","id":0}""" else response
        }
        val task = planner.select(utterance, listOf(app))
        return TaskLoop(planner, surface).run(task, {}) { _, _ -> }
    }

    @Test fun exactHomeCardPlaysWithoutSearching() {
        val path = Journey(home.copy(items = home.items + card), player)
        assertEquals("正在播放「$title」", run(path))
        assertEquals(listOf(Step("click", 2)), path.steps)
    }

    @Test fun missingCardUsesVisibleSearchBeforeGivingUp() {
        val path = Journey(home, results, player)
        assertEquals("正在播放「$title」", run(path))
        assertEquals(listOf(Step("click", 0), Step("click", 0)), path.steps)
    }

    @Test fun searchTermIsNotAPlayerCard() {
        val path = Journey(home, editor.copy(items = listOf(term, field)), results, player)
        assertEquals("正在播放「$title」", run(path))
        assertEquals(listOf(Step("click", 0), Step("click", 0), Step("click", 0)), path.steps)
    }

    @Test fun waitForHomeContentBeforeOpeningSearch() {
        val path = object : Surface {
            var reads = 0
            var clicked = false
            override fun observe() = when {
                clicked -> player
                ++reads < 3 -> home
                else -> home.copy(items = home.items + card)
            }
            override fun perform(expected: Screen, step: Step): Boolean {
                assertEquals(Step("click", 2), step)
                clicked = true
                return true
            }
            override fun soundActive() = clicked
        }
        assertEquals("正在播放「$title」",
            TaskLoop(Planner { _, _ -> stop }, path).run(Task(goal,app,false), {}) { _, _ -> })
    }

    @Test fun coldLaunchNonEmptyShellMustNotUseUpTheActionBudget() {
        val shell = Screen(7, listOf(other, Element("准备中", emptySet(), "status"), other.copy(identity="link")))
        val path = object : Surface {
            var reads = 0
            var clicks = 0
            override fun observe() = when {
                clicks > 0 -> player
                ++reads <= 16 -> shell
                else -> home.copy(items = home.items + card)
            }
            override fun perform(expected: Screen, step: Step): Boolean {
                assertEquals(Step("click", 2), step)
                clicks++
                return true
            }
            override fun soundActive() = clicks > 0
        }
        val result = TaskLoop(Planner { _, _ -> stop }, path).run(Task(goal,app,false), {}) { _, _ -> }
        assertEquals("正在播放「$title」", result)
        assertEquals(1, path.clicks)
    }

    @Test fun loadingCanBeCancelledAndNeverExecutesAStaleStep() {
        val shell = Journey(Screen(5, listOf(other)))
        var checks = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            TaskLoop(Planner { _, _ -> stop }, shell).run(Task(goal,app,false), {
                if (++checks > 12) throw java.util.concurrent.CancellationException()
            }) { _, _ -> }
        }
        assertTrue(shell.steps.isEmpty())
    }

    @Test fun playbackNeverSendsTextToAnUnrelatedOrPrefilledEditor() {
        for (input in listOf(field.copy(label="留言"), field.copy(filled=true))) {
            val path = Journey(home, editor.copy(items = listOf(input)))
            assertThrows(Halt::class.java) { run(path) }
            assertEquals(listOf(Step("click", 0)), path.steps)
        }
    }

    @Test fun ambiguousSearchOrResultsNeverTriggerAnArbitrarySelection() {
        val choices = Journey(home.copy(items = listOf(search, search.copy(identity="second"))))
        assertThrows(Halt::class.java) { run(choices) }
        assertTrue(choices.steps.isEmpty())
        val path = Journey(home, results.copy(items=listOf(card, card.copy(identity="second"))))
        assertThrows(Halt::class.java) { run(path) }
        assertEquals(listOf(Step("click", 0)), path.steps)
    }

    @Test fun searchCannotBeRepeatedOnAnUnchangedScreen() {
        val path = Journey(home)
        assertThrows(Halt::class.java) { run(path) }
        assertEquals(listOf(Step("click", 0)), path.steps)
    }

    @Test fun resolvedAliasRetainsSpokenPlaybackTarget() {
        val planner = Planner { _, data -> when {
            "\"items\"" in data -> stop
            "\"apps\"" in data -> """{"mode":"task","id":0}"""
            else -> """{"names":["${app.name}"]}"""
        } }
        val task = planner.select("打开星海影厅播放$title", listOf(app))
        val path = Journey(home.copy(items = listOf(card)), player)
        assertEquals("正在播放「$title」", TaskLoop(planner, path).run(task, {}) { _, _ -> })
        assertEquals(listOf(Step("click", 0)), path.steps)
    }

    @Test fun enterOnlyAfterTheRequestedTitleWasActuallyFilled() {
        val filled = field.copy(filled = true, matchesQuery = true)
        val path = Journey(home, editor, editor.copy(items = listOf(filled)), results, player)
        assertEquals("正在播放「$title」", run(path))
        assertEquals(listOf(Step("click", 0), Step("input", 0, title),
            Step("enter", 0), Step("click", 0)), path.steps)
        val mismatch = Journey(home, editor, editor.copy(items = listOf(filled.copy(matchesQuery = false))))
        assertThrows(Halt::class.java) { run(mismatch) }
        assertEquals(path.steps.take(2), mismatch.steps)
    }

    @Test fun unchangedAfterEnterMaySubmitOneExactSuggestionWithoutCallingItPlayback() {
        val filled = editor.copy(items = listOf(field.copy(filled = true, matchesQuery = true), term))
        val path = Journey(home, editor, filled, filled, results, player)
        assertEquals("正在播放「$title」", run(path))
        assertEquals(listOf("click", "input", "enter", "click", "click"), path.steps.map { it.action })
    }

    @Test fun inputIsAlwaysAnActualSpanOfTheGoal() {
        val path = Journey(home, editor)
        assertThrows(Halt::class.java) { run(path, "打开 ${app.name} 播放 《Star Wars》") }
        assertEquals(Step("input", 0, "Star Wars"), path.steps.last())
    }

    @Test fun emptyPlayerDuringLoadDoesNotTriggerASecondClick() {
        val surface = object : Surface {
            var count = 0
            var clicks = 0
            override fun observe() = when (++count) {
                1 -> home.copy(items = listOf(card))
                2, 3 -> Screen(3, emptyList())
                else -> player
            }
            override fun perform(expected: Screen, step: Step): Boolean {
                clicks++
                return true
            }
            override fun soundActive() = count > 3
        }
        assertEquals("正在播放「$title」", TaskLoop(Planner { _, _ -> stop }, surface)
            .run(Task(goal, app, false), {}) { _, _ -> })
        assertEquals(1, surface.clicks)
    }

    @Test fun noExplicitEntryDoesNotAllowTheModelToPlayAnUnrelatedCard() {
        val path = Journey(home.copy(items = listOf(other)))
        assertThrows(Halt::class.java) { run(path, response = """{"action":"click","id":0}""") }
        assertTrue(path.steps.isEmpty())
    }

    @Test fun appIdentityCardOrderAndTitlePositionDoNotDetermineThePlan() {
        for (index in 0..5) {
            val target = App("自建剧场$index", "fixture.app$index", "Screen$index", "")
            val parts = mutableListOf("高清", "第1集").apply { add(index % 3, title) }
            val match = card.copy(label = parts.joinToString(" "), parts = parts, identity = "node-$index")
            val row = mutableListOf(other.copy(identity = "unrelated-$index")).apply { add(index % 2, match) }
            val path = Journey(Screen(index + 10, row), player)
            val planner = Planner { _, data ->
                assertFalse(target.pkg in data || target.activity in data || "node-" in data)
                if ("\"apps\"" in data) """{"mode":"task","id":0}""" else stop
            }
            val task = planner.select("打开${target.name}播放$title", listOf(app, target))
            assertEquals(target, task.app)
            assertEquals("正在播放「$title」", TaskLoop(planner, path).run(task, {}) { _, _ -> })
            assertEquals(listOf(Step("click", row.indexOf(match))), path.steps)
        }
    }

    @Test fun arbitraryControlIdsNeverMakeAnUnrelatedFieldASearchBox() {
        val path = Journey(Screen(11, listOf(field.copy(label = "留言", identity = "custom:id/search"))))
        assertThrows(Halt::class.java) { run(path) }
        assertTrue(path.steps.isEmpty())
    }
}
