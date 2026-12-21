package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class PlaybackTest {
    private val app = App("星空剧场", "example", "", "")
    private val goal = "打开星空剧场，播放《夜空纪事》"
    private val title = "夜空纪事"
    private val card = Element(title, setOf("click"), "card")
    private val search = Element("搜索", setOf("click"), "search")
    private val page = Screen(1, listOf(search, card))
    private val stop = """{"action":"stop","id":-1,"value":""}"""

    private class Fake(private val first: Screen, private val second: Screen = first,
                       private val audio: Boolean = false) : Surface {
        override fun soundActive() = audio && steps.isNotEmpty()
        val steps = mutableListOf<Step>()
        override fun observe() = if (steps.isEmpty()) first else second
        override fun perform(expected: Screen, step: Step): Boolean {
            steps += step
            return true
        }
    }

    private fun run(fake: Fake, command: String = goal, reply: String = stop) =
        TaskLoop(Planner { _, _ -> reply }, fake).run(Task(command, app, false), {}) { _, _ -> }

    @Test fun explicitPlaybackSelectsUniqueTitleEvenIfThePlannerWouldStop() {
        val fake = Fake(page)
        assertThrows(Halt::class.java) { run(fake) }
        assertEquals(listOf(Step("click", 1)), fake.steps)
    }

    @Test fun nestedCardUsesFullChildLabelAndChecksThePlayer() {
        val grouped = card.copy(label = "高清 第3集 $title", parts = listOf("高清", "第3集", title))
        val fake = Fake(Screen(1, listOf(search, grouped)),
            Screen(2, listOf(card.copy(actions = emptySet())), hasPlayer = true), audio = true)
        assertEquals("正在播放「$title」", run(fake))
        assertEquals(listOf(Step("click", 1)), fake.steps)
    }

    @Test fun ambiguousOrRestrictedCardsDoNotFallBackToTheModel() {
        for (cards in listOf(listOf(card, card.copy(identity = "another")),
                listOf(card.copy(label = "会员 $title", parts = listOf("会员", title))),
                listOf(card.copy(label = "广告 $title", parts = listOf("广告", title))))) {
            val fake = Fake(Screen(1, cards))
            assertThrows(Halt::class.java) { run(fake, reply = """{"action":"click","id":0}""") }
            assertTrue(fake.steps.isEmpty())
        }
    }

    @Test fun requestsWithoutPlaybackDontSelectCards() {
        for (command in listOf("打开星空剧场搜索夜空纪事",
                "打开星空剧场不要播放夜空纪事", "打开星空剧场查看夜空纪事")) {
            val fake = Fake(page)
            assertThrows(Halt::class.java) { run(fake, command) }
            assertTrue(fake.steps.isEmpty())
        }
    }

    @Test fun anotherSeasonMayBeSearchedButNeverSubstituted() {
        val fake = Fake(page)
        assertThrows(Halt::class.java) { run(fake, "打开星空剧场播放夜空纪事第二季") }
        assertEquals(listOf(Step("click", page.items.indexOf(search))), fake.steps)
    }

    @Test fun unchangedCardAndNewSoundAloneDoNotProvePlayback() {
        for (after in listOf(page, Screen(2, listOf(search)), Screen(1, listOf(card)))) {
            val fake = Fake(page, after, audio = true)
            val err = assertThrows(Halt::class.java) { run(fake) }
            assertTrue("请查看播放状态" in err.notice)
            assertEquals(1, fake.steps.size)
        }
    }
}
