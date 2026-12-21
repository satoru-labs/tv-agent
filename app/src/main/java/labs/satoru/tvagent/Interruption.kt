package labs.satoru.tvagent

/** Local navigation only. The model cannot request a system Back action. */
internal object Interruption {
    private val punctuation = Regex("""[\s「」『』【】《》“”‘’()（）\[\]，,。.!！]""")
    private val backHint = Regex(
        """(?:请)?(?:点击|按下|按|轻按)(?:遥控器(?:上的)?)?返回键(?:即可|可|直接)?(?:进入首页|回到首页|返回首页|跳过广告|关闭广告|关闭弹窗|继续观看)"""
    )
    private val dismiss = setOf("关闭广告", "跳过广告", "跳过开屏广告", "关闭弹窗")
    private val sensitive = Regex("支付|付款|购买|授权|允许|同意|协议|隐私政策|订单|确认退出|退出应用|退出账号|开通会员")
    private val obstacle = Regex("开屏广告|跳过广告|关闭广告|按.*返回键")

    fun protected(text: String) = sensitive.containsMatchIn(text)
    private fun normalized(text: String) = text.replace(punctuation, "")

    fun dismissal(screen: Screen): Step? {
        val items = screen.items
        if (screen.protectedPrompt || items.any { it.editable || protected(it.label) }) return null
        val buttons = items.indices.filter { id ->
            "click" in items[id].actions && normalized(items[id].label) in dismiss
        }
        if (buttons.isNotEmpty()) return buttons.singleOrNull()?.let { Step("click", it) }
        // An instruction must be a whole standalone label on an interstitial.
        if (screen.hasPlayer || items.size > 10) return null
        val hint = items.singleOrNull { it.actions.isEmpty() && backHint.matches(normalized(it.label)) }
        return if (hint != null) Step("back", -1) else null
    }

    fun needsHelp(screen: Screen): Boolean = !screen.hasPlayer && screen.items.size <= 10 &&
        screen.items.any { obstacle.containsMatchIn(it.label) }
}

/** Interstitials may appear at launch, between operations or during playback verification. */
internal class ResumingSurface(
    private val source: Surface,
    private val guard: () -> Unit,
    private val status: (String) -> Unit
) : Surface by source {
    private val handled = mutableSetOf<Int>()

    override fun observe(): Screen {
        var screen = source.observe()
        var prompted = false
        repeat(24) {
            guard()
            if (screen.revision != source.revision) {
                screen = source.observe()
                return@repeat
            }
            val step = Interruption.dismissal(screen)
            if (step == null && !Interruption.needsHelp(screen)) {
                if (prompted) status("resume")
                return screen
            }
            if (step != null && screen.window !in handled && handled.size < 2) {
                // Let transient prompts disappear, then revalidate before dispatch.
                val fresh = source.observe()
                guard()
                if (fresh.window == screen.window && fresh.revision == screen.revision &&
                    Interruption.dismissal(fresh) == step) {
                    status("dismiss")
                    guard()
                    if (source.perform(fresh, step)) handled += fresh.window
                    screen = source.observe()
                } else screen = fresh
            } else {
                if (!prompted) status("assist")
                prompted = true
                screen = source.observe()
            }
        }
        throw Halt("仍有弹窗，请手动处理后重试")
    }
}
