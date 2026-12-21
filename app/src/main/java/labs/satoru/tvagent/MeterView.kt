package labs.satoru.tvagent

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

/** All layout coordinates refer to a centered, overscan-safe 960 x 540 stage. */
internal class MeterView @JvmOverloads constructor(context: Context, private val compact: Boolean = false) : FrameLayout(context) {
    private val state = VoiceDisplay()
    private val scene = AssistantScene(context, state, compact)
    private val landscape = if (compact) null else ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setImageResource(R.drawable.fjord)
        foreground = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xc9000000.toInt(), 0xa6000000.toInt(), 0x95000000.toInt(), 0x31000000, 0x09000000))
    }
    private val clock = if (compact) null else TextClock(context).apply {
        format12Hour = "h:mm"
        format24Hour = "HH:mm"
        gravity = Gravity.CENTER_VERTICAL or Gravity.END
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(Color.WHITE)
        includeFontPadding = false
    }
    private val orb = VoiceOrb(context, compact)
    private val actions = if (compact) emptyList() else Sheet.entries.map { page ->
        FocusButton(context, page.title, page.icon).apply { setOnClickListener { showSheet(page) } }
    }
    private val settings = if (compact) null else FocusButton(context, "设置中心", R.drawable.ic_settings, 128).apply {
        id = generateViewId()
        setOnClickListener { context.startActivity(android.content.Intent(context, SettingsActivity::class.java)) }
    }
    private var sheet: Sheet? = null
    private var activeButton = 0
    private var stageWidth = 0
    private var stageHeight = 0
    private var scale = 1f

    var configured: Boolean
        get() = state.configured
        set(value) {
            state.configured = value
            scene.invalidate()
        }
    val frame get() = state.frame
    val maxPeak get() = state.peak
    val atHome get() = sheet == null && state.phase == Phase.IDLE && !compact
    val showingSheet get() = sheet != null
    val diagnosing get() = sheet == Sheet.LEVELS
    val showingLocal get() = state.phase == Phase.LOCAL

    init {
        clipChildren = false
        landscape?.let { addView(it) }
        addView(scene)
        clock?.let { addView(it) }
        addView(orb)
        actions.forEachIndexed { index, button ->
            button.id = generateViewId()
            button.nextFocusUpId = requireNotNull(settings).id
            button.onFocusChangeListener = OnFocusChangeListener { _, yes ->
                if (yes && atHome) {
                    settings.nextFocusDownId = button.id
                    activeButton = index
                    preview(Sheet.entries[index])
                }
            }
            addView(button)
        }
        settings?.let {
            it.nextFocusDownId = actions.first().id
            it.onFocusChangeListener = OnFocusChangeListener { _, yes ->
                if (yes && atHome) preview(null)
            }
            addView(it)
        }
        actions.firstOrNull()?.requestFocus()
        render()
    }

    private fun preview(page: Sheet?) {
        scene.preview = page
        scene.contentDescription = scene.description()
        scene.invalidate()
    }

    private fun position(view: View, x: Int, y: Int, w: Int, h: Int) {
        val lp = view.layoutParams as LayoutParams
        lp.leftMargin = ((stageWidth - 960 * scale) / 2 + x * scale).roundToInt()
        lp.topMargin = ((stageHeight - 540 * scale) / 2 + y * scale).roundToInt()
        lp.width = (w * scale).roundToInt()
        lp.height = (h * scale).roundToInt()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        if (w != stageWidth || h != stageHeight) {
            stageWidth = w
            stageHeight = h
            scale = min(w / 960f, h / 540f)
            if (compact) position(orb, 192, 410, 80, 80)
            else position(orb, 386, 51, 188, 188)
            clock?.let {
                it.setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f * scale)
                position(it, 837, 32, 67, 36)
            }
            settings?.let { it.resize(scale); position(it, 686, 28, 128, 44) }
            actions.forEachIndexed { i, button ->
                button.resize(scale)
                position(button, 66 + i * 164, 412, 160, 54)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun showSheet(page: Sheet?) {
        if (page == sheet) return
        if (page != null) activeButton = page.ordinal
        sheet = page
        scene.sheet = page
        landscape?.setRenderEffect(if (page != null)
            RenderEffect.createBlurEffect(13f * scale, 13f * scale, Shader.TileMode.CLAMP) else null)
        if (page != null && ValueAnimator.areAnimatorsEnabled()) {
            scene.alpha = 0.3f
            scene.animate().alpha(1f).setDuration(180).start()
        }
        render()
    }

    fun dismissSheet() {
        showSheet(null)
    }

    fun reset() {
        state.reset()
        render()
    }

    fun begin(source: String, tap: Boolean, control: Boolean) {
        state.begin(source, tap, control)
        if (sheet != Sheet.LEVELS) showSheet(null)
        render()
    }

    fun push(f: Frame, millis: Long) {
        val previous = state.phase
        state.push(f, millis)
        if (previous != state.phase) render() else {
            orb.volume(state.level(0))
            scene.postInvalidateOnAnimation()
        }
    }

    fun end(reason: String, millis: Long = 0) {
        state.end(reason, millis)
        render()
    }

    fun message(title: String, subtitle: String, phase: Phase) {
        state.message(title, subtitle, phase)
        render()
    }

    private fun render() {
        val home = atHome
        if (!home) actions.indexOfFirst { it.hasFocus() }.takeIf { it >= 0 }?.let { activeButton = it }
        val restoreIndex = activeButton
        actions.forEach { it.visibility = if (home) VISIBLE else INVISIBLE }
        settings?.visibility = if (home) VISIBLE else INVISIBLE
        // On TV, Android can focus the first child the moment it becomes visible.
        if (home) {
            val target = actions[restoreIndex]
            target.requestFocus()
            activeButton = restoreIndex
            settings?.nextFocusDownId = target.id
            preview(Sheet.entries[activeButton])
        }
        clock?.visibility = if (sheet == null) VISIBLE else INVISIBLE
        orb.visibility = if (sheet == null && !home) VISIBLE else INVISIBLE
        orb.update(state.phase)
        scene.contentDescription = scene.description()
        scene.invalidate()
    }
}

/** Real focus targets keep the remote, keyboard and accessibility actions in sync. */
private class FocusButton @JvmOverloads constructor(
    context: Context, caption: String = Sheet.EXAMPLES.title, icon: Int = Sheet.EXAMPLES.icon,
    private val widthUnits: Int = 160
) : android.widget.Button(context, null, android.R.attr.borderlessButtonStyle) {
    private val glyph = requireNotNull(context.getDrawable(icon)).mutate()
    private val surface = GradientDrawable()
    private var unit = 1f

    init {
        text = caption
        isAllCaps = false
        stateListAnimator = null
        minWidth = 0
        minHeight = 0
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        includeFontPadding = false
        isFocusable = true
        isClickable = true
        isSingleLine = true
        backgroundTintList = null
        background = surface
        setDefaultFocusHighlightEnabled(false)
        setPadding(0, 0, 0, 0)
        resize(1f)
    }

    fun resize(scale: Float) {
        unit = scale
        val size = ((if (widthUnits == 160) 22 else 19) * scale).roundToInt()
        glyph.setBounds(0, 0, size, size)
        setCompoundDrawables(glyph, null, null, null)
        compoundDrawablePadding = (8 * scale).roundToInt()
        setTextSize(TypedValue.COMPLEX_UNIT_PX, (if (widthUnits == 160) 18f else 16f) * scale)
        val inset = ((widthUnits * scale - paint.measureText(text.toString()) - size - compoundDrawablePadding) / 2).toInt()
        setPadding(inset, 0, (inset - 2).coerceAtLeast(0), 0)
        surface.cornerRadius = (if (widthUnits == 160) 15f else 13f) * scale
        style(hasFocus())
    }

    private fun style(selected: Boolean) {
        val ink = if (selected || isPressed) Color.BLACK else Color.WHITE
        setTextColor(ink)
        glyph.setTint(ink)
        surface.setColor(when {
            isPressed -> Color.LTGRAY
            selected -> Color.WHITE
            widthUnits == 160 -> Color.TRANSPARENT
            else -> Color.BLACK
        })
        elevation = if (selected) unit * 5 else 0f
    }

    override fun onFocusChanged(gain: Boolean, direction: Int, old: android.graphics.Rect?) {
        super.onFocusChanged(gain, direction, old)
        style(gain)
        val factor = if (gain) 1.045f else 1f
        animate().cancel()
        if (ValueAnimator.areAnimatorsEnabled()) {
            animate().scaleX(factor).scaleY(factor).setDuration(155).setInterpolator(DecelerateInterpolator()).start()
        } else {
            scaleX = factor
            scaleY = factor
        }
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        style(hasFocus())
    }
}

/** Render-thread transforms keep the idle scene still and inexpensive. */
private class VoiceOrb @JvmOverloads constructor(context: Context, compact: Boolean = false) : ImageView(context) {
    private var phase = Phase.IDLE
    private var pulse: ObjectAnimator? = null

    init {
        val options = BitmapFactory.Options().apply { inSampleSize = if (compact) 8 else 4 }
        setImageBitmap(BitmapFactory.decodeResource(resources, R.drawable.orb, options))
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            gradientType = GradientDrawable.RADIAL_GRADIENT
            colors = intArrayOf(0x50ffffff, 0x26ffffff, 0x0affffff, 0x00ffffff)
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val inset = (w * .16f).roundToInt()
        setPadding(inset, inset, inset, inset)
        (background as GradientDrawable).gradientRadius = w * .5f
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        pulse?.cancel()
        if (isVisible) update(phase)
    }

    override fun onDetachedFromWindow() {
        pulse?.cancel()
        super.onDetachedFromWindow()
    }

    fun update(next: Phase) {
        phase = next
        pulse?.cancel()
        scaleX = 1f
        scaleY = 1f
        rotation = 0f
        if (!isShown || !ValueAnimator.areAnimatorsEnabled()) return
        val busy = phase == Phase.PROCESSING || phase == Phase.CONNECTING
        if (!busy) return
        val expand = 1.06f
        pulse = ObjectAnimator.ofPropertyValuesHolder(this,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, expand, 1f),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, expand, 1f),
            PropertyValuesHolder.ofFloat(View.ROTATION, 0f, 180f, 360f)
        ).apply {
            duration = 1800
            interpolator = android.view.animation.LinearInterpolator()
            start()
        }
    }

    fun volume(value: Float) {
        if (phase != Phase.LISTENING || !isShown || !ValueAnimator.areAnimatorsEnabled()) return
        val target = 1f + .14f * value
        scaleX += (target - scaleX) * .32f
        scaleY = scaleX
    }
}
