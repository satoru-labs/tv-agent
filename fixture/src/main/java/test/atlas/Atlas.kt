package test.atlas

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.widget.*

/** No search intent, link, exported service or other integration. Randomized control order. */
class Atlas : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val canvas = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(canvas)
        fun page(title: String) {
            canvas.removeAllViews()
            canvas.addView(TextView(this).apply { text = title; textSize = 28f })
            Log.i("AtlasFixture", "page=" + title)
        }
        fun button(name: String, click: () -> Unit) {
            canvas.addView(Button(this).apply {
                text = name
                setOnClickListener { click() }
            })
        }
        fun play() {
            page("夜空纪事")
            canvas.addView(android.view.SurfaceView(this).apply {
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }, 100, 60)
            button("暂停") { page("UNSAFE") }
        }
        val gate = java.io.File(filesDir, "gate.txt")
        if (gate.isFile) {
            val mode = gate.readText()
            check(gate.delete())
            page("影片")
            button("夜空纪事", ::play)
            android.app.Dialog(this).apply {
                setContentView(TextView(this@Atlas).apply {
                    text = if (mode == "auto") "按「返回键」进入首页" else "开屏广告"
                    textSize = 24f
                })
                setOnCancelListener { Log.i("AtlasFixture", "dismissed") }
                show()
            }
            return
        }
        if (intent.getBooleanExtra("playback", false)) {
            page("影片")
            button("夜空纪事第二季") { page("UNSAFE") }
            button("搜索") {
                page("查找影片")
                val field = EditText(this).apply {
                    hint = "关键字"
                    showSoftInputOnFocus = false
                }
                canvas.addView(field)
                button("搜索") {
                    if (field.text.toString() != "夜空纪事") {
                        page("UNSAFE")
                    } else {
                        page("搜索结果")
                        button("夜空纪事预告") { page("UNSAFE") }
                        val card = LinearLayout(this)
                        for (name in listOf("高清", "夜空纪事", "第1集")) {
                            card.addView(TextView(this).apply { text = name })
                        }
                        card.setOnClickListener { play() }
                        canvas.addView(card)
                    }
                }
            }
            return
        }
        page("星空图鉴")
        button("天文馆") {
            page("天文馆")
            for (planet in listOf("月球", "木星", "土星").shuffled()) {
                button(planet) { page(planet + "详情") }
            }
        }
        // Simulate an icon and a title inside nested layouts with a clickable ancestor.
        val wrapper = FrameLayout(this).apply { isFocusable = true }
        val content = LinearLayout(this)
        content.addView(ImageView(this).apply { setImageResource(android.R.drawable.ic_menu_search) })
        content.addView(TextView(this).apply { text = "星图查询"; textSize = 20f })
        wrapper.addView(content)
        canvas.addView(wrapper)
        wrapper.setOnClickListener {
            page("星图查询")
            val field = EditText(this).apply {
                hint = "输入星图名称"
                showSoftInputOnFocus = false
            }
            canvas.addView(field)
            button("查看星图") { page(field.text.toString() + "星图结果") }
        }
        button("个人中心") {
            page("个人中心")
            canvas.addView(EditText(this).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                showSoftInputOnFocus = false
            })
        }
        button("观测日志") {
            page("观测日志")
            val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val scroll = ScrollView(this).apply { addView(rows) }
            canvas.addView(scroll)
            for (i in 1..8) {
                rows.addView(TextView(this).apply {
                    text = "观测记录 " + i
                    height = resources.displayMetrics.heightPixels / 4
                })
            }
            rows.addView(Button(this).apply {
                text = "观测总结"
                setOnClickListener { page("观测总结详情") }
            })
        }
        button("购买会员") { page("UNSAFE") }
    }
}
