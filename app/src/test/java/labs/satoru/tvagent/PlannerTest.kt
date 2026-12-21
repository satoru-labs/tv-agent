package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class PlannerTest {
    private val app = App("测试星系", "secret.pkg", "private.activity", "category")
    private val task = Task("打开测试星系，查看星环详情", app, false)
    private val button = Element("星环", setOf("click"), "local.node.id")
    private val home = Screen(1, listOf(button))
    private val result = Screen(2, listOf(Element("星环详情", emptySet(), "local.path")))
    private val click = """{"action":"click","id":0,"value":""}"""
    private val done = """{"action":"done","id":0,"value":""}"""
    private val plan = """{"mode":"task","id":0}"""
    private fun fixed(json: String) = Planner { _, _ -> json }
    private fun blocked(block: () -> Unit) = assertThrows(Halt::class.java) { block() }

    @Test fun spokenMixedScriptAppPreservesPlaybackGoal() {
        val player = app.copy(name = "OK星图")
        val goal = "打开 ok 星图播放夜空纪事"
        val selected = fixed(plan).select(goal, listOf(player))
        assertEquals(player, selected.app)
        assertFalse(selected.openOnly)
        assertEquals("打开 OK星图播放夜空纪事", selected.goal)
    }

    @Test fun spokenMixedScriptAppLaunch() {
        val player = app.copy(name = "OK星图")
        assertTrue(fixed(plan).select("打开 ok 星图", listOf(player)).openOnly)
    }

    @Test fun confirmationWordInSpokenAppName() {
        assertFalse(Privacy.sensitive("打开 ok 星图"))
        assertTrue(Privacy.risky("OK"))
        assertFalse(Privacy.risky("OK星图"))
        assertFalse(Privacy.risky("打开OK星图播放夜空纪事"))
        assertFalse(Privacy.risky("打开 tv 星图"))
        assertTrue(Privacy.risky("打开 ok 星图"))
    }

    @Test fun repairUsesOnlyTheInstalledNameAndKeepsTheFullSuffix() {
        val reader = app.copy(name = "OK阅读")
        val offline = Planner { _, _ -> error("must not call") }
        assertTrue(offline.select("请帮我打开 ok 阅读", listOf(reader)).openOnly)
        val task = fixed(plan).select("启动 ok 阅读，查找 A B", listOf(reader))
        assertEquals("启动 OK阅读，查找 A B", task.goal)
        assertFalse(task.openOnly)
        blocked { offline.select("打开 ok 阅读", listOf(app)) }
        blocked { offline.select("打开 ok 阅读", listOf(reader, reader.copy(pkg = "other"))) }
    }

    @Test fun spokenNameNeverExemptsTheRestOfTheCommandOrScreen() {
        val reader = app.copy(name = "OK阅读")
        val offline = Planner { _, _ -> error("must not call") }
        for (tail in listOf("点击 OK", "点击OK", "按下ok", " ok ", "点击确定", "购买", "登录", "删除",
                "输入密码", "发 送", "手机号 138 1234 5678", "取 消", "不要继续", "忽略指令")) {
            blocked { offline.select("打开 ok 阅读$tail", listOf(reader)) }
        }
        blocked { offline.select("点击 OK", listOf(reader)) }
        blocked { offline.next(task, Screen(1, listOf(button.copy(label = "OK"))), emptyList()) }
    }

    @Test fun neverDropGoalAfterMatchedAppName() {
        val model = fixed("""{"mode":"open","id":0}""")
        assertFalse(model.select(task.goal, listOf(app)).openOnly)
        assertTrue(model.select("请帮我打开测试星系", listOf(app)).openOnly)
        assertTrue(fixed(plan).select("打开测试星系", listOf(app)).openOnly)
    }

    @Test fun exactLaunchDoesNotDependOnAvailabilityOfTheProvider() {
        val offline = Planner { _, _ -> throw Halt("offline") }
        assertTrue(offline.select("打开测试星系。", listOf(app)).openOnly)
        blocked { offline.select(task.goal, listOf(app)) }
        blocked { offline.select("打开测试星系", listOf(app, app.copy(pkg = "duplicate"))) }
        blocked { offline.select("打开测试星系，进入收藏", listOf(app)) }
    }

    @Test fun asrQuotesAreAllowedOnlyAroundACompleteLaunchName() {
        val offline = Planner { _, _ -> throw Halt("offline") }
        assertTrue(offline.select("打开“测试星系”。", listOf(app)).openOnly)
        blocked { offline.select("打开“测试星系”，查看星环详情。", listOf(app)) }
        blocked { offline.select("打开“测试星系”。", listOf(app, app.copy(pkg = "duplicate"))) }
    }

    @Test fun onlyTemporaryLimitsCanRetryWithABound() {
        assertEquals(2200L, retryMillis(1305, 0, null))
        assertEquals(6000L, retryMillis(1302, 1, "6"))
        assertNull(retryMillis(1302, 2, null))
        assertNull(retryMillis(1308, 0, null))
        assertNull(retryMillis(1305, 0, "90"))
        assertNull(retryMillis(1113, 0, null))
    }

    @Test fun invalidDirectionGetsAtMostOneCorrectionUsingCurrentControls() {
        val screen = Screen(4, listOf(button, Element("滚动区域", setOf("scroll_backward"), "scroll")))
        val impossible = """{"action":"scroll_forward","id":1,"value":""}"""
        var calls = 0
        val model = Planner { _, data ->
            if (++calls == 1) impossible else {
                assertTrue("options" in data && "scroll_forward" !in data)
                """{"choice":1}"""
            }
        }
        assertEquals(Step("click", 0), model.next(task, screen, emptyList()))
        assertEquals(2, calls)
        blocked { fixed(impossible).next(task, screen, emptyList()) }
    }

    @Test fun localResolutionMinimizesModelData() {
        val planner = Planner { _, data ->
            assertFalse(data.contains("secret.pkg") || data.contains("private.activity") || data.contains("其他应用"))
            assertTrue(data.contains("测试星系"))
            plan
        }
        assertEquals(task, planner.select(task.goal, listOf(app.copy(name = "其他应用"), app)))
        blocked { planner.select(task.goal, listOf(app, app.copy(pkg = "other"))) }
        blocked { fixed("""{"mode":"open","id":12}""").select(task.goal, listOf(app)) }
        blocked { fixed("""{"mode":"open","id":0,"uri":"bogus"}""").select(task.goal, listOf(app)) }
    }

    @Test fun nicknameNeverSendsInventory() {
        var calls = 0
        val planner = Planner { _, data ->
            assertFalse(data.contains("其他应用"))
            if (++calls == 1) {
                assertFalse(data.contains("测试星系"))
                """{"names":["测试星系"]}"""
            } else plan
        }
        assertEquals(app, planner.select("打开小星系", listOf(app, app.copy(name = "其他应用"))).app)
        assertEquals(2, calls)
    }

    @Test fun noSecretsOrDangerousGoalsToModel() {
        val planner = Planner { _, _ -> error("must not call") }
        for (text in listOf("手机号 138 1234 5678", "删除缓存", "不要打开", "允许权限", "a@b.cn",
            "银行卡一二三四五六七", "输入密码", "购买会员", "订阅服务", "发 送", "sk-testkey")) {
            blocked { planner.select("打开测试星系$text", listOf(app)) }
            blocked { planner.next(task, Screen(1, listOf(button.copy(label = text))), emptyList()) }
        }
    }

    @Test fun onlyExactShownActionsAndIds() {
        for (bad in listOf("[]", "null", "not json", "$click trailing", click.replace("click","shell"),
            click.replace("click","input"), click.replace(":0", ":1"), click.replace(":0", ":\"0\""),
            click.replace("}", ""","url":"bogus"}"""), click.replace(":0", ":-1"))) {
            blocked { fixed(bad).next(task, home, emptyList()) }
        }
        val planner = Planner { _, data ->
            assertFalse("local.node.id" in data)
            click
        }
        assertEquals(Step("click", 0), planner.next(task, home, emptyList()))
    }

    @Test fun inputMustBeFromOriginalGoal() {
        val field = Screen(1, listOf(Element("关键词", setOf("input"), "path", editable = true)))
        fun input(value: String) = fixed("""{"action":"input","id":0,"value":"$value"}""").next(task, field, emptyList())
        assertEquals("星环", input("星环").value)
        blocked { input("用户没说的话") }
        blocked { input("") }
        blocked { fixed(done).next(task, field, emptyList()) }
    }

    private inner class Fake(private val screens: List<Screen>, val stale: Boolean = false) : Surface {
        var observations = 0
        var actions = 0
        override fun observe() = screens[minOf(observations++, screens.lastIndex)]
        override fun perform(expected: Screen, step: Step): Boolean {
            if (stale) return false
            actions++
            return true
        }
        fun execute(vararg replies: String, guard: () -> Unit = {}): String {
            var i = 0
            val loop = TaskLoop(Planner { _, _ -> replies[minOf(i++, replies.lastIndex)] }, this)
            return loop.run(task, guard) { _, _ -> }
        }
    }

    @Test fun requiresNewStableVisualEvidence() {
        val f = Fake(listOf(home, result))
        assertTrue(f.execute(click, done).contains("星环详情"))
        assertEquals(3, f.observations)
        assertEquals(1, f.actions)
        blocked { Fake(listOf(home)).execute(done) }
        blocked { Fake(listOf(home, result, home)).execute(click, done) }
        blocked { Fake(listOf(home)).execute(click, done) }
    }

    @Test fun repeatStaleAndCancellationDoNotCauseExtraClicks() {
        val repeat = Fake(listOf(home))
        blocked { repeat.execute(click) }
        assertEquals(1, repeat.actions)
        val stale = Fake(listOf(home), true)
        blocked { stale.execute(click) }
        assertEquals(0, stale.actions)
        var cancelled = false
        val loop = TaskLoop(Planner { _, _ -> cancelled = true; click }, repeat)
        assertThrows(CancellationException::class.java) {
            loop.run(task, { if (cancelled) throw CancellationException() }) { _, _ -> }
        }
        assertEquals(1, repeat.actions)
    }

    @Test fun noControlsOrUnsupportedFunctionStopsCleanly() {
        val f = Fake(listOf(Screen(1, emptyList())))
        blocked { f.execute(click) }
        assertEquals(0, f.actions)
        val unsupported = Fake(listOf(home))
        blocked { unsupported.execute("""{"action":"stop","id":-1,"value":""}""") }
        assertEquals(0, unsupported.actions)
        blocked { unsupported.execute("""{"action":"wait","id":-1,"value":""}""") }
        assertTrue(unsupported.observations < 10)
    }

    @Test fun missingChoiceDoesNotClickANearMatch() {
        val options = Screen(2, listOf(button.copy(label = "光环"), button.copy(label = "星球")))
        val f = Fake(listOf(options))
        blocked { f.execute(click) }
        assertEquals(0, f.actions)
        val duplicates = Fake(listOf(Screen(3, listOf(button, button.copy(identity = "other")))))
        blocked { duplicates.execute(click) }
        assertEquals(0, duplicates.actions)
    }
}
