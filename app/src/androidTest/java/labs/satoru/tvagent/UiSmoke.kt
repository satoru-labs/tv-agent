package labs.satoru.tvagent

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.PixelCopy
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Exercise the TV controls and render a sample overlay without a microphone or network. */
internal fun Instrumentation.checkAssistantUi() {
    val activity = startActivitySync(
        Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    val root = activity.findViewById<FrameLayout>(android.R.id.content)
    val home = root.getChildAt(0) as MeterView
    fun key(code: Int) {
        sendKeyDownUpSync(code)
        waitForIdleSync()
        Thread.sleep(260)
    }
    fun snapshot(name: String) {
        waitForIdleSync()
        Thread.sleep(450)
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val ready = CountDownLatch(1)
        var status = -1
        PixelCopy.request(activity.window, bitmap, {
            status = it
            ready.countDown()
        }, Handler(Looper.getMainLooper()))
        check(ready.await(5, TimeUnit.SECONDS) && status == PixelCopy.SUCCESS) { "PixelCopy $status" }
        File(targetContext.cacheDir, "ui-$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // Sample controls separately from the full-color wallpaper and orb.
        when (name) {
            "home" -> {
                check(bitmap.channelSpread(600, 140, 900, 350) > 30) { "Wallpaper lost its color" }
                check(bitmap.channelSpread(80, 416, 540, 462) <= 1) { "Tinted navigation" }
            }
            "listening" -> check(bitmap.channelSpread(440, 110, 520, 184) > 30) { "Orb lost its color" }
            "overlay" -> check(bitmap.channelSpread(282, 425, 750, 474) <= 1) { "Tinted voice controls" }
        }
        bitmap.recycle()
    }

    runOnMainSync { home.configured = true }
    // Emulators can start in touch mode. A D-pad event hands focus to the first control.
    key(KeyEvent.KEYCODE_DPAD_LEFT)
    snapshot("home")
    for (page in Sheet.entries) {
        if (page.ordinal > 0) key(KeyEvent.KEYCODE_DPAD_RIGHT)
        val current = activity.currentFocus
        check((current as? TextView)?.text == page.title) { "Focus missing on " + page.title }
        if (page != Sheet.EXAMPLES) snapshot("focus-" + page.name.lowercase())
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        check(home.showingSheet && home.diagnosing == (page == Sheet.LEVELS)) { "Wrong page " + page.title }
        snapshot(if (home.diagnosing) "diagnostics" else page.name.lowercase())
        key(KeyEvent.KEYCODE_BACK)
        check(home.atHome && activity.currentFocus === current) { "Lost focus on " + page.title }
    }

    val choices = AppChoices(listOf("观星日历", "观星地图").map { Task("打开观星", App(it, it, "", ""), true) })
    runOnMainSync { (activity as MainActivity).showChoice(choices) }
    key(KeyEvent.KEYCODE_DPAD_RIGHT)
    check(choices.selected.app.name == "观星地图")
    key(KeyEvent.KEYCODE_DPAD_LEFT)
    check(choices.selected.app.name == "观星日历")
    key(KeyEvent.KEYCODE_BACK)
    check(home.atHome)

    runOnMainSync {
        home.begin("遥控器长按", false, true)
        for (i in 0 until 52) {
            val db = -52 + ((i * 19) % 31)
            home.push(Frame(Level(db, db + 5), "模拟", false, (i + 1) * 640L), (i + 1) * 40L)
        }
    }
    snapshot("listening")
    runOnMainSync { home.reset() }

    lateinit var compact: MeterView
    runOnMainSync {
        val layer = FrameLayout(activity)
        layer.addView(ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(R.drawable.fjord)
        })
        compact = MeterView(activity, true)
        layer.addView(compact)
        activity.setContentView(layer)
        compact.begin("遥控器短按", true, true)
        val pattern = listOf(-68,-65,-58,-45,-33,-20,-29,-44,-53,-60,-68,-38,-26,-18,
            -14,-28,-48,-62,-55,-42,-37,-48,-64,-43,-21,-32,-53,-65)
        pattern.forEachIndexed { i, value ->
            compact.push(Frame(Level(value, value + 6), "模拟", false, (i + 1) * 640L), 1200 + i * 40L)
        }
    }
    snapshot("overlay")
    runOnMainSync { compact.message(choices.selected.app.name, choices.hint, Phase.PREVIEW) }
    snapshot("choice")
    runOnMainSync { compact.message("192.0.2.1", "本机局域网 IPv4  ·  按返回键关闭", Phase.LOCAL) }
    snapshot("local-ip")
    runOnMainSync { compact.message("打开应用并进入收藏夹", "即将执行，按返回键取消", Phase.PREVIEW) }
    snapshot("preview")
    runOnMainSync { compact.message("在电视里查找周末想看的电影并打开这部作品的详细介绍，查看演员和导演的其他作品", "按返回键取消", Phase.PREVIEW) }
    snapshot("long")
    runOnMainSync { compact.message("未执行操作", "没有听清，请再试一次", Phase.ERROR) }
    snapshot("error")
    runOnMainSync { activity.finish() }
}

/** Largest RGB channel difference in a region of the centered 960 × 540 stage. */
private fun Bitmap.channelSpread(left: Int, top: Int, right: Int, bottom: Int): Int {
    val scale = minOf(width / 960f, height / 540f)
    val dx = (width - 960 * scale) / 2
    val dy = (height - 540 * scale) / 2
    var peak = 0
    for (y in top until bottom) for (x in left until right) {
        val pixel = getPixel((dx + x * scale).toInt(), (dy + y * scale).toInt())
        val r = Color.red(pixel)
        val g = Color.green(pixel)
        val b = Color.blue(pixel)
        peak = maxOf(peak, maxOf(r, g, b) - minOf(r, g, b))
    }
    return peak
}
