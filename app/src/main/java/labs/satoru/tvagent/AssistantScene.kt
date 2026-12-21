package labs.satoru.tvagent

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import kotlin.math.min

/** Static layout and metering. The wallpaper, clock, orb and focus targets are separate layers. */
internal class AssistantScene @JvmOverloads constructor(
    context: Context,
    private val state: VoiceDisplay = VoiceDisplay(),
    private val compact: Boolean = false
) : View(context) {
    var sheet: Sheet? = null
    var preview: Sheet? = Sheet.EXAMPLES
    private val white = Color.WHITE
    private val soft = 0xffebebeb.toInt()
    private val muted = Color.LTGRAY
    private val semibold = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphs = listOf(R.drawable.ic_wave, R.drawable.ic_tv, R.drawable.ic_mic,
        R.drawable.ic_back, R.drawable.ic_remote, R.drawable.ic_examples, R.drawable.ic_settings).associateWith {
        requireNotNull(context.getDrawable(it)).mutate()
    }
    private val glass = LinearGradient(0f, 0f, 0f, 1f, 0xff202020.toInt(), 0xff090909.toInt(), Shader.TileMode.CLAMP)
    private val shaderMatrix = Matrix()
    private val box = RectF()
    private val headerShade = LinearGradient(0f, 0f, 0f, 132f,
        intArrayOf(0x81000000.toInt(), 0x65000000, Color.TRANSPARENT),
        floatArrayOf(0f, .56f, 1f), Shader.TileMode.CLAMP)

    private val examples = listOf(
        "查询本机" to "查询电视的局域网地址",
        "打开应用" to "打开〈应用名〉",
        "播放影片" to "打开〈应用名〉播放〈片名〉"
    )
    private val instructions = listOf(
        "轻按语音键" to "说完自动停止，也可以再按一次结束。",
        "长按语音键" to "看到「可以说话了」后开口，说完松手。",
        "返回键" to "执行中轻按返回上一页，长按取消任务。",
        "搜索框听写" to "选中麦克风，按确定键，再说关键词。"
    )
    private val prompt get() = when (preview) {
        Sheet.EXAMPLES -> "按一下语音键，试着说"
        Sheet.GUIDE -> "遥控器语音键"
        Sheet.LEVELS -> "遥控器麦克风"
        null -> "设置中心"
    }
    private val heading get() = when (preview) {
        Sheet.EXAMPLES -> "“${examples.first().second}”"
        Sheet.GUIDE -> "按住说话，松开结束"
        Sheet.LEVELS -> "检查收音效果"
        null -> "配置模型服务"
    }
    private val supporting get() = when (preview) {
        Sheet.EXAMPLES -> if (state.configured) "说完会自动停止，也可以再按一次结束。" else "打开应用无需配置模型。更多操作请先进入设置中心。"
        Sheet.GUIDE -> "收音时轻按返回取消，执行中长按返回取消。"
        Sheet.LEVELS -> "查看音量和静音状态。诊断时不识别指令。"
        null -> if (state.configured) "切换模型、测试连接，或用手机更新密钥。" else "在电视上输入，或用手机扫码填写。"
    }

    fun description(): String = when (sheet) {
        Sheet.EXAMPLES -> examples.joinToString("。") { it.second }
        Sheet.GUIDE -> instructions.joinToString("。") { it.first + "，" + it.second }
        Sheet.LEVELS -> "语音诊断，" + state.title
        null -> when (state.phase) {
            Phase.LOCAL -> state.hint
            Phase.IDLE -> "TV Agent，$prompt，$heading，$supporting"
            else -> state.title + "，" + state.hint
        }
    }

    override fun onDraw(canvas: Canvas) = with(canvas) {
        val scale = min(width / 960f, height / 540f)
        save()
        translate((width - 960 * scale) / 2, (height - 540 * scale) / 2)
        scale(scale, scale)
        val page = sheet
        when {
            compact -> overlay()
            page != null -> sheet(page)
            else -> home()
        }
        restore()
    }

    private fun Canvas.text(value: String, x: Float, y: Float, size: Float, color: Int = white,
                            face: Typeface = Typeface.DEFAULT, align: Paint.Align = Paint.Align.CENTER,
                            limit: Float = 840f, shadow: Boolean = false) {
        ink.typeface = face
        ink.textSize = size
        ink.color = color
        ink.textAlign = align
        if (shadow) ink.setShadowLayer(7f, 0f, 1.5f, 0x85000000.toInt()) else ink.clearShadowLayer()
        val label = if (ink.measureText(value) > limit)
            TextUtils.ellipsize(value, ink, limit, TextUtils.TruncateAt.END).toString() else value
        drawText(label, x, y - (ink.ascent() + ink.descent()) * .5f, ink)
    }

    private fun Canvas.icon(id: Int, x: Int, y: Int, size: Int, color: Int = white) {
        val drawable = glyphs.getValue(id)
        drawable.setTint(color)
        drawable.setBounds(x - size / 2, y - size / 2, x + size / 2, y + size / 2)
        drawable.draw(this)
    }

    private fun Canvas.line(x1: Float, y1: Float, x2: Float, y2: Float) {
        paint.color = 0x37ffffff
        paint.strokeWidth = .75f
        drawLine(x1, y1, x2, y2, paint)
    }

    private fun Canvas.panel(left: Float, top: Float, right: Float, bottom: Float, radius: Float) {
        box.set(left, top, right, bottom)
        shaderMatrix.setScale(box.width(), box.height())
        shaderMatrix.postTranslate(left, top)
        glass.setLocalMatrix(shaderMatrix)
        paint.color = Color.WHITE
        paint.shader = glass
        drawRoundRect(box, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .8f
        paint.shader = null
        paint.color = 0x36ffffff
        drawRoundRect(box, radius, radius, paint)
        paint.style = Paint.Style.FILL
        paint.shader = null
    }

    private fun Canvas.wave(x: Float, y: Float, width: Float, height: Float, count: Int) {
        paint.color = white
        val step = width / count
        val r = min(2f, step * .32f)
        for (i in 0 until count) {
            val center = x + (i + .5f) * step
            val value = state.level(count - 1 - i)
            val half = r + (height / 2 - r) * value
            drawRoundRect(center - r, y - half, center + r, y + half, r, r, paint)
        }
    }

    private val seconds get() = (state.elapsed / 1000).toString() + "." + state.elapsed / 100 % 10 + " s"
    private val hintFace get() = if (state.warning) bold else Typeface.DEFAULT

    /** A search title may include up to 48 CJK characters. Keep both ends readable. */
    private fun Canvas.headline(size: Float, live: Boolean = false) {
        val title = state.title
        val x = if (compact) 280f else 480f
        val y = if (compact) 434f else 258f
        val limit = if (!compact) 820f else if (live) 235f else 466f
        val align = if (compact) Paint.Align.LEFT else Paint.Align.CENTER
        ink.typeface = bold
        ink.textSize = size
        if (ink.measureText(title) <= limit) {
            text(title, x, y, size, white, bold, align, limit, shadow = !compact)
            return
        }
        val small = if (compact) 15.5f else 24f
        ink.textSize = small
        val split = ink.breakText(title, true, limit, null)
        text(title.take(split), x, y - small * .69f, small, white, bold, align, limit, shadow = !compact)
        text(title.drop(split), x, y + small * .61f, small, white, bold, align, limit, shadow = !compact)
    }

    private fun Canvas.home() {
        val idle = state.phase == Phase.IDLE
        if (!idle) drawColor(0xa5000000.toInt())
        paint.shader = headerShade
        paint.color = white
        drawRect(0f, 0f, 960f, 132f, paint)
        paint.shader = null
        icon(R.drawable.ic_wave, 72, 50, 28, white)
        text("TV Agent", 96f, 50f, 23f, face = bold, align = Paint.Align.LEFT)
        if (idle) {
            icon(when (preview) {
                Sheet.GUIDE -> R.drawable.ic_remote
                null -> R.drawable.ic_settings
                else -> R.drawable.ic_mic
            }, 73, 204, 22, white)
            text(prompt, 95f, 204f, 18f, white, semibold, Paint.Align.LEFT)
            text(heading, if (preview == Sheet.EXAMPLES) 45f else 60f, 266f,
                43f, white, bold, Paint.Align.LEFT, 520f)
            text(supporting, 64f, 328f, 18f, soft, align = Paint.Align.LEFT, limit = 510f)
            panel(58f, 404f, 562f, 474f, 21f)
            return
        }
        headline(34f)
        text(state.hint, 480f, 313f, 18f, soft, hintFace, shadow = true)
        when {
            state.recording -> {
                wave(344f, 412f, 272f, 62f, 52)
                text(seconds + "   /   10 s", 480f, 471f, 14f, soft, semibold)
            }
            state.phase == Phase.RESULT || state.phase == Phase.LOCAL || state.phase == Phase.ERROR ->
                text("按确定键返回", 480f, 434f, 16f, soft)
        }
    }

    private fun Canvas.overlay() {
        panel(182f, 402f, 778f, 498f, 25f)
        val live = state.recording
        headline(if (state.title.length > 20) 18f else 22f, live)
        text(state.hint, 280f, 470f, 15.5f, soft, hintFace, Paint.Align.LEFT, limit = if (live) 238f else 466f)
        if (live) {
            wave(526f, 450f, 152f, 48f, 28)
            text(seconds, 750f, 450f, 16f, soft, semibold, Paint.Align.RIGHT)
        }
    }

    private fun Canvas.sheet(page: Sheet) {
        drawColor(0x69000000)
        panel(146f, 66f, 814f, 474f, 26f)
        icon(page.icon, 199, 122, 30, white)
        text(page.title, 233f, 122f, 28f, white, bold, Paint.Align.LEFT)
        if (page == Sheet.LEVELS) {
            levels()
        } else {
            if (page == Sheet.EXAMPLES) text("将〈 〉里的内容换成实际名称",
                773f, 122f, 15f, muted, align = Paint.Align.RIGHT)
            val rows = if (page == Sheet.EXAMPLES) examples else instructions
            val spacing = 244f / rows.size
            for ((i, row) in rows.withIndex()) {
                val y = 164f + (i + .5f) * spacing
                line(186f, y - spacing * .5f, 774f, y - spacing * .5f)
                text(row.first, 189f, y, 17f, muted, align = Paint.Align.LEFT)
                text(if (page == Sheet.EXAMPLES) "“" + row.second + "”" else row.second, 339f, y,
                    if (page == Sheet.EXAMPLES) 23f else 19f, white, semibold, Paint.Align.LEFT, 435f)
            }
        }
        icon(R.drawable.ic_back, 415, 436, 18, soft)
        text("按返回键关闭", 497f, 436f, 16f, soft, semibold)
    }

    private fun Canvas.levels() {
        val f = state.frame
        val idle = state.phase == Phase.IDLE
        text(if (idle) "16 kHz   ·   单声道" else state.trigger + "   ·   " + seconds,
            773f, 122f, 16f, muted, align = Paint.Align.RIGHT)
        text(if (idle) "按语音键试麦，只测音量" else state.title, 480f, 195f, 21f, white,
            if (state.warning) bold else semibold, limit = 558f)
        wave(204f, 256f, 552f, 64f, 112)
        line(198f, 304f, 762f, 304f)
        metric("录音设备", f?.route ?: "等待连接", 270f)
        metric("电平  /  dBFS", db(f?.level?.rms), 420f)
        metric("峰值  /  dBFS", db(f?.let { state.peak }), 560f)
        metric("系统静音", when (f?.muted) { true -> "是"; false -> "否"; null -> "待检测" }, 695f)
    }

    private fun Canvas.metric(key: String, value: String, x: Float) {
        text(key, x, 330f, 15f, muted)
        text(value, x, 362f, 18f, white, semibold, limit = 142f)
    }

    private fun db(value: Int?) = when (value) {
        null -> "待检测"
        Level.FLOOR -> "≤ −96"
        else -> value.toString().replace('-', '−')
    }
}
