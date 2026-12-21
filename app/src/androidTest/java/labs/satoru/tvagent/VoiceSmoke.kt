package labs.satoru.tvagent

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Runs only packaged synthetic audio. The optional planning check uses a fictional screen. */
class VoiceSmoke : Instrumentation() {
    private var speechOnly = false
    private var speechSuite = "mixed"
    private var checkPlanner = false
    private var settings = false
    private var push = false
    private var lanCheck = false
    private var playbackFixture: String? = null
    private var interruptionTarget: String? = null
    private var destination: String? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        speechOnly = arguments?.getString("asrOnly") == "true"
        speechSuite = arguments?.getString("speechSuite") ?: "mixed"
        checkPlanner = arguments?.getString("checkPlanner") == "true"
        settings = arguments?.getString("settings") == "true"
        push = arguments?.getString("push") == "true"
        lanCheck = arguments?.getString("lanCheck") == "true"
        playbackFixture = arguments?.getString("playbackFixture")
        interruptionTarget = arguments?.getString("interruptionTarget")
        destination = arguments?.getString("destination")
        start()
    }

    override fun onStart() {
        val report = Bundle()
        val result = runCatching {
            if (interruptionTarget != null) {
                checkInterruption(report, requireNotNull(interruptionTarget), requireNotNull(destination))
            } else if (playbackFixture != null) {
                checkPlaybackJourney(report, requireNotNull(playbackFixture))
            } else if (lanCheck) {
                checkLan(report)
            } else if (settings) {
                checkSettings(push, report)
            } else if (speechOnly || checkPlanner) {
                check(speechSuite == "zh" || speechSuite == "mixed") { "Unknown speech suite" }
                val chinese = speechSuite == "zh"
                report.putString("speechSuite", speechSuite)
                val preload = SpeechModel.read(targetContext.assets).preload
                report.putBoolean("preload", preload)
                val start = SystemClock.elapsedRealtime()
                LocalSpeech.prepare(targetContext.assets, background = preload)
                report.putLong("prepareMs", SystemClock.elapsedRealtime() - start)
                checkSpeech("settings", listOf("打开", "设置"), report)
                val ipGoal = if (chinese) checkSpeech("lanzh", listOf("电视", "局域网地址"), report)
                    else checkSpeech("localip", listOf("本机", "地址"), report)
                val answer = LocalCommands.resolve(ipGoal) { error("unexpected app or model request") }
                check(answer is Answer.Local)
                report.putString("lan", if ("未找到" in answer.title) "NO_ADDRESS" else "AVAILABLE")
                val sample = listOf("观星日历", "观星地图").map { App(it, it, "", "") }
                val picker = Planner { _, _ -> error("unexpected app model") }.resolve("打开观星", sample)
                check(picker is Answer.Choose)
                picker.choices.move(1)
                check(picker.choices.selected.app == sample[1])
                report.putString("localRouting", "PASS")
                val goal = checkSpeech("navigation", listOf("星空图鉴", "天文馆", "木星"), report)
                val spoken = checkSpeech(if (chinese) "playzh" else "mixed", listOf("打开", "播放", "武林外传"), report)
                val spokenName = requireNotNull(LaunchPhrase.parse(spoken)).name
                val player = App(if (chinese) "银河影视" else "OK影视", "fictional", "fictional", "")
                check(spokenName == player.name.lowercase()) { "Unexpected app name in $speechSuite speech" }
                val local = Planner { _, _ -> """{"mode":"task","id":0}""" }
                val playback = local.select(spoken, listOf(player))
                check(playback.app == player && !playback.openOnly && "武林外传" in playback.goal)
                check(local.select(spoken.substringBefore("播放"), listOf(player)).openOnly)
                check(Privacy.risky("OK") && Privacy.risky("点击OK"))
                val target = Playback.from(playback) ?: error("Playback goal lost")
                val cards = Screen(1, listOf(
                    Element("武林外传续集", setOf("click"), "similar"),
                    Element("高清 第2集 武林外传", setOf("click"), "match", parts = listOf("高清", "第2集", "武林外传"))
                ))
                check(target.pick(cards) == Step("click", 1))
                report.putString(speechSuite + "Card", "PASS")
                report.putString(speechSuite + "Speech", "PASS")
                report.putInt("pssKiB", android.os.Debug.getPss().toInt())
                report.putString("offline", "PASS")
                if (checkPlanner && !speechOnly) {
                    val planner = Planner(Assistant(targetContext.filesDir))
                    val app = App("星空图鉴", "fictional", "fictional", "")
                    val task = planner.select(goal, listOf(app))
                    check(!task.openOnly && task.app == app)
                    val page = Screen(1, listOf(
                        Element("天气", setOf("click"), "local1"),
                        Element("天文馆", setOf("click"), "local2")
                    ))
                    check(planner.next(task, page, emptyList()) == Step("click", 1))
                    report.putString("planning", "PASS")
                    // Resolve a real label only in this optional planning check. Never launch it.
                    val installed = Catalog(targetContext).installed().filter {
                        it.name.replace(" ", "").equals(spokenName, ignoreCase = true)
                    }
                    if (installed.isNotEmpty()) {
                        val selected = planner.select(spoken, installed)
                        check(selected.app == installed.single() && !selected.openOnly && "武林外传" in selected.goal)
                        report.putString(speechSuite + "Installed", "PASS")
                    }
                }
            } else checkAssistantUi()
        }
        report.putString("result", result.exceptionOrNull()?.toString() ?: "PASS")
        finish(if (result.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, report)
    }

    private fun checkSpeech(name: String, expected: List<String>, report: Bundle): String {
        val pcm = context.assets.open("$name.pcm").use { it.readBytes() }
        val samples = ShortArray(pcm.size / 2)
        ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        val speech = SpeechBuffer().apply { append(samples, samples.size) }
        val start = SystemClock.elapsedRealtime()
        val text = LocalSpeech.transcribe(targetContext.assets, speech)
        report.putLong(name + "Ms", SystemClock.elapsedRealtime() - start)
        check(speech.size == 0 && speech.bytes.all { it == 0.toByte() })
        check(expected.all { it in text }) { "Unexpected recognition for $name" }
        return text
    }
}
