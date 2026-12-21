package labs.satoru.tvagent

import org.junit.Assert.*
import org.junit.Test

class LocalCommandTest {
    @Test fun ipQueryCanBeAnsweredWithoutAnApp() {
        for (query in listOf("我要查看本机的 ip 地址", "我要查看本机的 ib 地址", "本机的 IP 地址是多少？",
            "查看电视IP地址", "我的IP是多少", "查一下本机的 ieb", "显示本机 IP 地址", "电视的局域网ＩＰ是什么")) {
            val answer = LocalCommands.resolve(query, { "192.168.0.8" }) { error("must not call planner") }
            assertEquals("192.168.0.8", (answer as Answer.Local).title)
        }
    }

    @Test fun missingAddressDoesNotFallBackToCloud() {
        val result = LocalCommands.resolve("本机IP", { null }) { error("must not call planner") }
        assertTrue("未找到" in (result as Answer.Local).title)
    }

    @Test fun chineseOnlyQueryRequiresAnExplicitLocalNetworkAddress() {
        for (query in listOf("我要查看本机的局域网地址", "查询电视的局域网地址", "本机的内网地址是多少")) {
            val answer = LocalCommands.resolve(query, { "192.168.0.8" }) { error("must stay local") }
            assertEquals("192.168.0.8", (answer as Answer.Local).title)
        }
        for (query in listOf("我的地址", "本机地址", "打开局域网", "查看局域网", "发送本机的局域网地址",
            "查看公网地址", "取消查询内网地址", "查看本机的局域网地址然后分享")) {
            LocalCommands.resolve(query, { error("must not read address") }) {
                assertEquals(query, it)
                Answer.Failure("not local")
            }
        }
    }

    @Test fun misheardLettersRequireAnExplicitDeviceAddressQuery() {
        for (query in listOf("查看本机的 rp b 地址。", "电视 I P B 地址是多少？")) {
            val result = LocalCommands.resolve(query, { "192.168.0.8" }) { error("must stay local") }
            assertEquals("192.168.0.8", (result as Answer.Local).title)
        }
        for (query in listOf("查看 RPB 地址", "查看本机 RPB", "分享设备 RPB 地址", "取消查看本机的 IPB 地址")) {
            LocalCommands.resolve(query, { error("must not read address") }) { original ->
                assertEquals(query, original)
                Answer.Failure("not local")
            }
        }
    }

    @Test fun onlyReadOnlyLocalIpIsEligible() {
        for (query in listOf("我的家庭地址", "显示公网IP地址", "发送本机的IP地址", "查看本机IP地址然后分享",
            "取消查看本机IP地址", "打开影视", "查看邻居的IP地址", "查看本机的IP地址和密码")) {
            val result = LocalCommands.resolve(query, { error("must not read address") }) { Answer.Failure("not local") }
            assertTrue(result is Answer.Failure)
        }
        assertTrue(Privacy.sensitive("我的家庭地址"))
        assertTrue(Privacy.sensitive("打开浏览器访问 192.168.0.8"))
    }
}
