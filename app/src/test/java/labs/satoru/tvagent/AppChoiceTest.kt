package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class AppChoiceTest {
    private val player = App("星海影视", "one", "main", "cat")
    private val music = App("星海音乐", "two", "main", "cat")
    private val other = App("工具箱", "three", "main", "cat")
    private val apps = listOf(player, music, other)
    private val offline = Planner { _, _ -> error("no network") }

    @Test fun speakingOnlyTheNicknameRequiresAChoice() {
        val suggestions = offline.resolve("星海", apps) as Answer.Choose
        assertEquals(listOf(player, music), suggestions.choices.tasks.map { it.app })
        assertTrue(suggestions.choices.selected.openOnly)
        assertThrows(Halt::class.java) { offline.select("影视", apps) }
    }

    @Test fun aFinalPeriodFromDictationKeepsBareNamesAsSuggestions() {
        val answer = offline.resolve("星海。", apps) as Answer.Choose
        assertEquals(listOf(player, music), answer.choices.tasks.map { it.app })
        assertNull(LaunchPhrase.bare("星海。工具箱", apps))
    }

    @Test fun uniquePartialLaunchIsResolvedLocally() {
        val task = offline.select("打开影视", apps)
        assertEquals(player, task.app)
        assertTrue(task.openOnly)
    }

    @Test fun multipleMatchesRequireExplicitChoiceAndPreserveTheTitle() {
        val choices = (offline.resolve("帮我打开星海播放《夜空纪事》", apps) as Answer.Choose).choices
        assertEquals(listOf(player, music), choices.tasks.map { it.app })
        assertEquals("打开星海影视播放《夜空纪事》", choices.selected.goal)
        assertFalse(choices.selected.openOnly)
        choices.move(-1)
        assertEquals(music, choices.selected.app)
        choices.move(1)
        assertEquals(player, choices.selected.app)
        assertThrows(Halt::class.java) { offline.select("打开星海", apps) }
    }

    @Test fun narrowedSearchDoesNotBecomeALaunchOrSendTheInventory() {
        val planner = Planner { _, data ->
            assertFalse("星海音乐" in data || "工具箱" in data)
            """{"mode":"open","id":0}"""
        }
        val task = planner.select("打开影视搜索火星", apps)
        assertEquals("打开星海影视搜索火星",task.goal)
        assertFalse(task.openOnly)
    }

    @Test fun unrecognizedAndAmbiguousAliasesOfferLocalChoicesOnly() {
        val aliases = Planner { _, data ->
            assertFalse("星海音乐" in data || "工具箱" in data)
            """{"names":["星海"]}"""
        }
        val named = aliases.resolve("打开海星", apps) as Answer.Choose
        assertEquals(2, named.choices.tasks.size)
        val absent = Planner { _, _ -> """{"names":[]}""" }
        val unknown = absent.resolve("打开完全陌生的名字", apps) as Answer.Choose
        assertEquals(apps, unknown.choices.tasks.map { it.app })
        val similar = absent.resolve("打开星海影市", apps) as Answer.Choose
        assertEquals(player, similar.choices.tasks.single().app)
    }

    @Test fun sensitiveOrCancelledUtterancesCannotTriggerThePicker() {
        for (goal in listOf("不要打开星海", "打开星海发送消息", "打开星海查看家庭地址", "取消打开工具")) {
            assertThrows(Halt::class.java) { offline.resolve(goal, apps) }
        }
    }
}
