package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class InterruptionTest {
    private val app = App("星海放映厅", "fictional", "", "")
    private val task = Task("打开星海放映厅播放晨报", app, false)
    private fun label(text: String) = Element(text, emptySet(), text)
    private fun button(text: String) = Element(text, setOf("click"), text)
    private val gate = Screen(11, listOf(label("按「返回键」进入首页")))
    private val home = Screen(12, listOf(button("晨报"), button("搜索")))
    private val player = Screen(13, listOf(label("晨报"), button("暂停")), hasPlayer = true)

    private class Flow(vararg val pages: Screen) : Surface {
        val steps = mutableListOf<Step>()
        var reads = 0
        override fun observe(): Screen { reads++; return pages[minOf(steps.size, pages.lastIndex)] }
        override fun perform(expected: Screen, step: Step): Boolean {
            assertEquals(pages[minOf(steps.size, pages.lastIndex)], expected)
            steps += step
            return true
        }
    }

    private fun run(surface: Surface, request: Task = task) =
        TaskLoop(Planner { _, _ -> """{"action":"stop","id":-1}""" }, surface).run(request, {}) { _, _ -> }

    @Test fun explicitBackPromptClosesOnceAndResumesTheOriginalGoal() {
        val flow = Flow(gate, home, player)
        assertEquals("正在播放「晨报」", run(flow))
        assertEquals(listOf(Step("back", -1), Step("click", 0)), flow.steps)
    }

    @Test fun oneUnambiguousAdDismissActionCanLeadToAnotherWindow() {
        val ad = Screen(1, listOf(button("广告详情"), button("跳过广告")))
        val flow = Flow(ad, gate, home, player)
        assertEquals("正在播放「晨报」", run(flow))
        assertEquals(listOf(Step("click", 1), Step("back", -1), Step("click", 0)), flow.steps)
    }

    @Test fun stalledGateNeverSendsAnotherBack() {
        val flow = Flow(gate)
        assertThrows(Halt::class.java) { run(flow) }
        assertEquals(listOf(Step("back", -1)), flow.steps)
        assertTrue(flow.reads < 40)
    }

    @Test fun transientGateDoesNotSendBackIntoTheHomePage() {
        val flow = Flow(home, player)
        val surface = object : Surface by flow {
            var first = true
            override fun observe(): Screen {
                if (!first) return flow.observe()
                first = false
                return gate
            }
        }
        assertEquals("正在播放「晨报」", run(surface))
        assertEquals(listOf(Step("click", 0)), flow.steps)
    }

    @Test fun manualBackDuringInferenceDiscardsActionsAndErrorsFromTheOldPage() {
        for (reply in listOf("""{"action":"click","id":0}""", "invalid")) {
            val surface = object : Surface {
                override var revision = 0
                var clicked = false
                override fun observe(): Screen = when {
                    revision == 0 -> Screen(10, listOf(button("简介")))
                    clicked -> Screen(12, listOf(label("日程详情")), revision = 1)
                    else -> Screen(11, listOf(button("日程")), revision = 1)
                }
                override fun perform(expected: Screen, step: Step): Boolean {
                    assertEquals(11, expected.window)
                    assertEquals(Step("click", 0), step)
                    clicked = true
                    return true
                }
            }
            val planner = Planner { _, _ ->
                if (surface.revision == 0) {
                    surface.revision++
                    reply
                } else """{"action":"click","id":0}"""
            }
            val result = TaskLoop(planner, surface).run(Task("打开星海放映厅查看日程详情", app, false), {}) { _, _ -> }
            assertTrue(result.contains("日程详情"))
            assertTrue(surface.clicked)
        }
    }

    @Test fun exitPromptsAndSensitiveOrAmbiguousButtonsAreNeverDismissedBlindly() {
        for (items in listOf(
            listOf(label("按返回键退出应用")),
            listOf(label("按返回键进入首页并同意协议")),
            listOf(button("登录"), button("同意"), button("跳过")),
            listOf(button("关闭广告"), button("跳过广告")),
            listOf(button("广告详情"), button("关闭")),
            listOf(label("按返回键进入首页"), button("继续支付"))
        )) {
            val flow = Flow(Screen(35, items))
            assertThrows(Halt::class.java) { run(flow) }
            assertTrue(flow.steps.isEmpty())
        }
    }

    @Test fun interruptionsCanOccurAgainWhileVerifyingTheSelectedContent() {
        val flow = Flow(home, gate, player)
        assertEquals("正在播放「晨报」", run(flow))
        assertEquals(listOf(Step("click", 0), Step("back", -1)), flow.steps)
    }

    @Test fun detailPageCanExposeOneExplicitStartAfterDismissal() {
        val details = Screen(15, listOf(label("晨报"), button("立即播放")))
        val flow = Flow(gate, home, details, player)
        assertEquals("正在播放「晨报」", run(flow))
        assertEquals(listOf(Step("back", -1), Step("click", 0), Step("click", 1)), flow.steps)
    }

    @Test fun categoryContentRequiresChoiceAndNeverLaunchesAnArbitraryResult() {
        val category = Screen(15, listOf(label("晨报"), button("晨间天气"), button("本地动态"), button("播放")))
        val flow = Flow(home, category)
        assertTrue(assertThrows(Halt::class.java) { run(flow) }.notice.contains("请选择"))
        assertEquals(listOf(Step("click", 0)), flow.steps)
    }

    @Test fun safeStartDoesNotTogglePlayersOrOpenPaidOrUnrelatedContent() {
        val detail = Screen(15, listOf(label("晨报"), button("播放")))
        for (after in listOf(detail.copy(hasPlayer = true), detail.copy(protectedPrompt = true),
                detail.copy(items = detail.items + label("会员专享")),
                detail.copy(items = listOf(label("晨报精华"), button("播放"))),
                detail.copy(items = listOf(button("晨报"), button("播放"))))) {
            val flow = Flow(home, after)
            assertThrows(Halt::class.java) { run(flow) }
            assertEquals(listOf(Step("click", 0)), flow.steps)
        }
    }
}
