package labs.satoru.tvagent

import java.net.Inet4Address
import java.net.NetworkInterface
import java.text.Normalizer

internal sealed interface Answer {
    data class Launch(val task: Task) : Answer
    data class Choose(val choices: AppChoices) : Answer
    data class Local(val title: String, val hint: String) : Answer
    data class Failure(val notice: String) : Answer
}

/** Only a complete, read-only utterance can resolve locally. No app lookup or inference. */
internal object LocalCommands {
    private val separators = Regex("[ ，,。？！?!]")
    // Only resolve noisy letter sequences inside an explicit device-address phrase.
    private val spokenIp = Regex("((?:本机|电视|设备)的?)[ir]pb地址")
    private val addressContext = Regex("本机|电视|本地|设备|局域网|内网|网络|wifi|地址|地止|我的")
    private val query = Regex(
        "(?:你好)?(?:请问|请|麻烦)?(?:帮我|给我|我想要|我想|我要|我能)?(?:看一下|查看|查询|显示|查下|查|看看|告诉我|获取|看)?" +
            "(?:一下|下)?(?:我的|这台|当前|现在|我家)?(?:的)?(?:本机|本地|电视机?|设备|这台电视|这台设备|本电视|网络|我)?" +
            "(?:的)?(?:(?:局域网|内网)的?地址|" +
            "(?:局域网|内网|本地|无线|wifi|无线网络|网络)?(?:的)?(?:ip(?:v4|v四)?|ib|ieb|爱批|艾皮|爱皮|爱屁)(?:地址|地止)?)" +
            "(?:是|为|有)?(?:多少|什么|哪个|几个)?(?:吗|呢|啊|吧|谢谢)?"
    )

    fun resolve(raw: String, read: () -> String? = ::localAddress, plan: (String) -> Answer): Answer {
        val text = Normalizer.normalize(Privacy.clean(raw), Normalizer.Form.NFKC)
            .lowercase().replace(separators, "").replace(spokenIp, "$1ip地址")
        if (text.length in 2..64 && query.matches(text) &&
            ("ip" in text || addressContext.containsMatchIn(text))) {
            val address = read()
            return if (address == null) Answer.Local("未找到局域网 IPv4", "请检查电视的 Wi-Fi 或网线连接")
            else Answer.Local(address, "本机局域网 IPv4  ·  按返回键关闭")
        }
        return plan(raw)
    }

    // Read only LAN addresses assigned to physical interfaces. Never request a public IP.
    fun localAddress(): String? = lanAddresses().singleOrNull()

    fun lanAddresses(): List<String> = try {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !it.isVirtual }
            .filter { it.name.startsWith("wlan") || it.name.startsWith("eth") }
            .sortedByDescending { it.name.startsWith("wlan") }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }.mapNotNull { it.hostAddress }.distinct()
    } catch (_: java.net.SocketException) {
        emptyList()
    } catch (_: SecurityException) {
        emptyList()
    }
}
