package labs.satoru.tvagent

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.min
import kotlin.math.roundToInt

/** Keep the four editor rows and the pairing code on screen at the same time. */
internal class SettingsView(context: Context) : FrameLayout(context) {
    private val bounds = context.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
    private val scale = min(bounds.width() / 960f, bounds.height() / 540f)
    private fun px(n: Int) = (n * scale).roundToInt()
    private val muted = Color.LTGRAY
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val rowFill = 0xff161616.toInt()
    private val secondary = 0xff292929.toInt()

    private fun <T : View> place(v: T, x: Int, y: Int, w: Int, h: Int): T {
        addView(v, LayoutParams(px(w), px(h)).apply {
            leftMargin = (bounds.width() - px(960)) / 2 + px(x)
            topMargin = (bounds.height() - px(540)) / 2 + px(y)
        })
        return v
    }

    private fun label(title: String, x: Int, y: Int, w: Int, h: Int, size: Int,
                      color: Int = Color.WHITE, center: Boolean = false) =
        place(TextView(context).apply {
            text = title
            setTextColor(color)
            if (size >= 16) typeface = medium
            includeFontPadding = false
            gravity = if (center) Gravity.CENTER else Gravity.START or Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size * scale)
        }, x, y, w, h)

    private fun shape(radius: Int, fill: Int, focus: Boolean = false) = GradientDrawable().apply {
        cornerRadius = px(radius).toFloat()
        setColor(fill)
        if (focus) setStroke(px(2), Color.WHITE)
    }

    fun dialogBuilder(title: String) = AlertDialog.Builder(context).setCustomTitle(
        TextView(context).apply {
            text = title
            setPadding(px(20), px(18), px(20), px(9))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f * scale)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            isAccessibilityHeading = true
        }
    )

    fun showDialog(dialog: AlertDialog) {
        dialog.window?.apply {
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setBackgroundDrawable(InsetDrawable(shape(22, rowFill), px(9)))
            setDimAmount(.63f)
        }
        dialog.setOnKeyListener { _, key, event ->
            if (key != KeyEvent.KEYCODE_ESCAPE) false else {
                if (event.action == KeyEvent.ACTION_UP) dialog.cancel()
                true
            }
        }
        dialog.show()
        dialog.window?.setLayout(px(534), WindowManager.LayoutParams.WRAP_CONTENT)
        dialog.window?.decorView?.clipToOutline = true
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f * scale)
            setTextColor(0xffebebeb.toInt())
            setLineSpacing(2f * scale, 1.06f)
            setPadding(paddingLeft, paddingTop, paddingRight, px(12))
        }
        dialog.listView?.apply {
            selector = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), shape(9, 0xff525252.toInt(), true))
                addState(intArrayOf(android.R.attr.state_focused), shape(9, secondary, true))
                addState(intArrayOf(), shape(9, Color.TRANSPARENT))
            }
            setPadding(px(14), px(5), px(14), px(10))
        }
        for (which in listOf(AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE)) {
            val button = dialog.getButton(which) ?: continue
            if (button.visibility != VISIBLE) continue
            button.backgroundTintList = null
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, 16f * scale)
            button.minHeight = px(44)
            button.minWidth = px(94)
            button.setPadding(px(16), 0, px(16), 0)
            button.setDefaultFocusHighlightEnabled(false)
            val focus = intArrayOf(android.R.attr.state_focused)
            val pressed = intArrayOf(android.R.attr.state_pressed)
            button.background = StateListDrawable().apply {
                addState(pressed, shape(12, Color.LTGRAY))
                addState(focus, shape(12, Color.WHITE))
                addState(intArrayOf(), shape(12, Color.TRANSPARENT))
            }
            button.setTextColor(ColorStateList(arrayOf(pressed, focus, intArrayOf()),
                intArrayOf(Color.BLACK, Color.BLACK, Color.WHITE)))
        }
        if (dialog.listView == null) {
            val cancel = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            val approve = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            if (cancel?.visibility == VISIBLE && approve?.visibility == VISIBLE) {
                cancel.nextFocusRightId = approve.id
                approve.nextFocusLeftId = cancel.id
                cancel.post { cancel.requestFocus() }
            } else approve?.post { approve.requestFocus() }
        }
    }

    private fun button(title: String, x: Int, y: Int, w: Int, fill: Int = secondary,
                       small: Boolean = false) =
        place(Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            id = generateViewId()
            isAllCaps = false
            text = title
            isFocusable = true
            includeFontPadding = false
            stateListAnimator = null
            gravity = Gravity.CENTER
            typeface = medium
            setPadding(0, 0, 0, 0)
            backgroundTintList = null
            setDefaultFocusHighlightEnabled(false)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, scale * if (small) 16 else 17)
            fun highlight(focused: Boolean) {
                background = shape(if (small) 10 else 13, if (focused) Color.WHITE else fill)
                setTextColor(if (focused) Color.BLACK else Color.WHITE)
                val zoom = if (focused && ValueAnimator.areAnimatorsEnabled()) 1.04f else 1f
                animate().cancel()
                if (ValueAnimator.areAnimatorsEnabled()) animate().scaleX(zoom).scaleY(zoom).setDuration(150).start()
                else { scaleX = zoom; scaleY = zoom }
            }
            onFocusChangeListener = OnFocusChangeListener { _, focused -> highlight(focused) }
            highlight(false)
        }, x, y, w, if (small) 44 else 50)

    init {
        setBackgroundColor(Color.BLACK)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.fjord)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setRenderEffect(RenderEffect.createBlurEffect(25 * scale, 25 * scale, Shader.TileMode.CLAMP))
            foreground = ColorDrawable(0xbd000000.toInt())
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        label("设置中心", 56, 29, 158, 52, 34).apply {
            typeface = Typeface.DEFAULT_BOLD
            isAccessibilityHeading = true
        }
        place(View(context).apply { background = shape(20, rowFill) }, 56, 109, 554, 240)
        for (y in listOf(169, 229, 289)) {
            place(View(context).apply { setBackgroundColor(0x3fffffff) }, 76, y, 514, 1)
        }
        place(View(context).apply { setBackgroundColor(0x3fffffff) }, 643, 110, 1, 341)
    }

    private fun field(name: String, hintText: String, y: Int, width: Int, limit: Int,
                      secret: Boolean = false, font: Int = 17): EditText {
        val caption = label(name, 76, y, 94, 46, 16, muted)
        val editor = place(EditText(context).apply {
            id = generateViewId()
            isSaveEnabled = false
            importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            setSingleLine(true)
            val variation = if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_NORMAL
            inputType = InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            if (secret) transformationMethod = PasswordTransformationMethod.getInstance()
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters = arrayOf(InputFilter.LengthFilter(limit))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, font * scale)
            setHintTextColor(muted)
            setTextColor(Color.WHITE)
            hint = hintText
            typeface = Typeface.DEFAULT
            setPadding(px(12), 0, px(12), 0)
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            background = null
            onFocusChangeListener = OnFocusChangeListener { _, focus ->
                background = if (focus) shape(11, Color.BLACK, true) else null
                if (!focus) setSelection(0)
            }
        }, 166, y, width, 46)
        caption.labelFor = editor.id
        return editor
    }

    val profiles = button("切换或新增", 216, 33, 130, small = true)
    val current = label("", 365, 32, 539, 46, 16, muted).apply {
        gravity = Gravity.END or Gravity.CENTER_VERTICAL
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
    }
    val nameField = field("提供商", "输入提供商名称", 116, 432, 40)
    val endpointField = field("API 地址", "https://api.example.com/v1", 176, 432, 512, font = 15)
    val keyField = field("API Key", "输入密钥", 236, 317, 512, secret = true)
    val reveal = button("显示", 493, 237, 104, small = true)
    val modelField = field("模型名称", "手动输入模型 ID", 296, 317, 160)
    val choose = button("选择模型", 493, 297, 104, small = true)
    val hint = label("", 60, 351, 550, 50, 15, muted).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val test = button("测试连接", 56, 406, 158)
    val save = button("保存并启用", 228, 406, 210, fill = 0xff404040.toInt())
    val clear = button("清除密钥", 452, 406, 158, Color.TRANSPARENT)
    val phoneTitle = label("手机输入", 662, 109, 248, 41, 24, center = true).apply {
        isAccessibilityHeading = true
    }
    val image = place(ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setImageResource(R.drawable.ic_scan)
    }, 681, 153, 210, 196)
    val phoneHint = label(context.getString(R.string.pair_hint), 660, 348, 252, 53, 15, muted, true)
    val pair = button("生成二维码", 670, 406, 232)
    val footer = label(context.getString(R.string.provider_notice), 57, 476, 700, 36, 14, muted)
    val qrSize get() = px(192)

    init {
        label("按返回键关闭", 773, 476, 130, 36, 14, muted).gravity = Gravity.END or Gravity.CENTER_VERTICAL
        profiles.nextFocusDownId = nameField.id
        profiles.nextFocusRightId = pair.id
        pair.nextFocusLeftId = clear.id
        pair.nextFocusUpId = profiles.id
        reveal.nextFocusLeftId = keyField.id
        reveal.nextFocusUpId = endpointField.id
        reveal.nextFocusDownId = choose.id
        reveal.nextFocusRightId = pair.id
        choose.nextFocusLeftId = modelField.id
        choose.nextFocusRightId = pair.id
        choose.nextFocusUpId = reveal.id
        choose.nextFocusDownId = clear.id
        test.nextFocusUpId = modelField.id
        test.nextFocusRightId = save.id
        save.nextFocusLeftId = test.id
        save.nextFocusRightId = clear.id
        clear.nextFocusLeftId = save.id
        clear.nextFocusRightId = pair.id
        save.nextFocusUpId = modelField.id
        clear.nextFocusUpId = choose.id
    }
}
