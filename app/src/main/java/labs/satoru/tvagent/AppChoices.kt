package labs.satoru.tvagent

/** Split only explicit launches. The original remainder is carried through a choice verbatim. */
internal class LaunchPhrase private constructor(val name: String, val tail: String) {
    val onlyLaunch get() = tail.isEmpty()
    fun task(app: App) = Task("打开" + app.name + tail, app, onlyLaunch)

    fun fragments(apps: List<App>): List<App> {
        if (name.length < 2) return emptyList()
        return apps.filter { name in fold(it.name) }
    }

    // A near spelling is only a suggestion, never sufficient to launch automatically.
    fun similar(apps: List<App>): List<App> = apps.filter {
        val full = fold(it.name)
        if (name.length < 2 || full.length < 2) return@filter false
        val short = if (name.length <= full.length) name else full
        val long = if (name.length <= full.length) full else name
        var matched = 0
        for (ch in long) if (matched < short.length && short[matched] == ch) matched++
        matched == short.length || (full.length == name.length && name.indices.count { i -> full[i] != name[i] } == 1)
    }

    companion object {
        private fun fold(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
        private val start = Regex("""^(?:(?:请|麻烦|帮我|给我|我想|现在) *)*(?:打开|启动|进入|运行) *(?:一下 *)?""")
        private val action = Regex("""[，,。]|(?:然后|并且|帮我|并)?(?:搜索|搜一下|搜|查找|查询|查一下|播放|观看|查看|点击|进入|切换|找到|打开|浏览|翻页|跳转)""")

        fun parse(goal: String): LaunchPhrase? {
            val prefix = start.find(goal) ?: return null
            val body = goal.drop(prefix.value.length).trimEnd('。', '！', '!', '.')
            val boundary = action.find(body)?.range?.first ?: body.length
            val name = fold(body.take(boundary).trim().removeSuffix("吧"))
            if (name.isBlank() || name.length > 48) return null
            return LaunchPhrase(name, body.drop(boundary))
        }

        // A name spoken on its own is a suggestion, not authorization to start an app.
        fun bare(goal: String, available: List<App>): AppChoices? {
            val name = fold(goal)
            if (name.length !in 2..16 || action.containsMatchIn(goal)) return null
            val phrase = LaunchPhrase(name, "")
            val matches = phrase.fragments(available).filter { app ->
                available.count { it.name.equals(app.name, true) } == 1
            }
            return if (matches.isEmpty()) null else AppChoices(matches.map(phrase::task))
        }
    }
}

internal class AppChoices(val tasks: List<Task>) {
    init { require(tasks.isNotEmpty()) }
    private var index = 0
    val selected get() = tasks[index]
    val hint get() = "${index + 1} / ${tasks.size}    左右选择  ·  确定打开  ·  返回取消"
    fun move(change: Int) { index = Math.floorMod(index + change, tasks.size) }
}
