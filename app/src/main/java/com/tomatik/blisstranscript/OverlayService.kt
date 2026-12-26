package com.tomatik.blisstranscript

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/** Кружки поверх приложений: меню шифров и отдельный «перевести». */
class OverlayService : AccessibilityService() {
    private lateinit var prefs: Prefs
    private lateinit var wm: WindowManager
    private var menuBubble: FrameLayout? = null
    private var quickBubble: FrameLayout? = null
    private var panel: FrameLayout? = null
    private var closedAt = 0L

    // для отмены повторным нажатием
    private var lastNode: AccessibilityNodeInfo? = null
    private var lastOriginal = ""
    private var lastResult = ""

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, k ->
        if (k == "bubble" || k == "quick") syncBubbles()
    }

    override fun onServiceConnected() {
        prefs = Prefs(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs.sp.registerOnSharedPreferenceChangeListener(listener)
        syncBubbles()
    }

    // за набором текста не следим: поле читается только по нажатию
    override fun onAccessibilityEvent(event: AccessibilityEvent) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (::prefs.isInitialized) prefs.sp.unregisterOnSharedPreferenceChangeListener(listener)
        listOfNotNull(panel, menuBubble, quickBubble).forEach { wm.removeView(it) }
        panel = null; menuBubble = null; quickBubble = null
        super.onDestroy()
    }

    private fun textOf(n: AccessibilityNodeInfo) = if (n.isShowingHintText) "" else n.text?.toString().orEmpty()

    private fun setText(n: AccessibilityNodeInfo, text: String): Boolean {
        val ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        })
        if (ok) n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, text.length)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, text.length)
        })
        return ok
    }

    private fun focused(): AccessibilityNodeInfo? =
        findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable && !it.isPassword }

    /** Возвращает true, если текст в поле изменился. */
    private fun translateField(decrypt: Boolean): Boolean {
        val n = focused() ?: return fail("Сначала нажми на поле ввода")
        val text = textOf(n)
        if (text.isEmpty()) return fail("Сначала напиши текст")
        // повторное нажатие по уже переведённому возвращает оригинал
        val undo = !decrypt && n == lastNode && text == lastResult
        val res = if (undo) lastOriginal
        else Ciphers.safe(Ciphers.byId(prefs.cipherId), text, prefs.params, decrypt)
            ?: return fail("Это не похоже на выбранный шифр")
        if (!setText(n, res)) return fail("Это приложение не даёт менять текст")
        if (undo || decrypt) lastNode = null
        else { lastNode = n; lastOriginal = text; lastResult = res }
        return true
    }

    // ---------- интерфейс поверх приложений ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun fail(s: String): Boolean {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
        return false
    }
    private fun shape(color: String, radius: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(radius).toFloat()
    }

    private fun params(w: Int, h: Int, extra: Int = 0) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or extra, PixelFormat.TRANSLUCENT
    )

    private fun syncBubbles() {
        if (!prefs.bubble) closePanel()
        menuBubble = sync(menuBubble, prefs.bubble, R.drawable.ic_lock_open, "#192233", 160) {
            when {
                panel != null -> closePanel()
                // это же касание только что закрыло панель как «нажатие мимо»
                SystemClock.uptimeMillis() - closedAt > 350 -> openPanel()
            }
        }
        quickBubble = sync(quickBubble, prefs.quick, R.drawable.ic_swap, "#0E41A3", 230) { icon ->
            if (translateField(false)) {
                icon.rotation = 0f
                icon.animate().rotation(360f).setDuration(450).setInterpolator(DecelerateInterpolator()).start()
            } else {
                icon.translationX = dp(8).toFloat()
                icon.animate().translationX(0f).setDuration(350).setInterpolator(OvershootInterpolator(6f)).start()
            }
        }
    }

    private fun sync(old: FrameLayout?, show: Boolean, res: Int, color: String, top: Int, tap: (View) -> Unit): FrameLayout? {
        if (!show) {
            old?.let { box -> pop(box.getChildAt(0), false) { wm.removeView(box) } }
            return null
        }
        if (old != null) return old
        val icon = ImageView(this)
        icon.setImageResource(res)
        icon.setPadding(dp(13), dp(13), dp(13), dp(13))
        icon.background = shape(color, 28)
        // анимируем вложенный view: корень окна масштабировать нельзя
        val box = FrameLayout(this)
        box.addView(icon, FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER))
        val lp = params(dp(62), dp(62)).apply { gravity = Gravity.TOP or Gravity.START; x = dp(4); y = dp(top) }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        box.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false
                    icon.animate().scaleX(0.85f).scaleY(0.85f).setDuration(90).start()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) { lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt(); wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    icon.animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(OvershootInterpolator(3f)).start()
                    if (!moved && e.action == MotionEvent.ACTION_UP) tap(icon)
                }
            }
            true
        }
        wm.addView(box, lp)
        pop(icon, true)
        return box
    }

    private fun pop(v: View, show: Boolean, end: () -> Unit = {}) {
        if (show) { v.alpha = 0f; v.scaleX = 0.6f; v.scaleY = 0.6f }
        v.animate()
            .alpha(if (show) 1f else 0f).scaleX(if (show) 1f else 0.6f).scaleY(if (show) 1f else 0.6f)
            .setDuration(if (show) 260L else 160L)
            .setInterpolator(if (show) OvershootInterpolator(1.4f) else DecelerateInterpolator())
            .withEndAction { end() }
            .start()
    }

    private fun button(text: String, color: String, click: (TextView) -> Unit) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#D9E5E5"))
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(11), dp(12), dp(11))
        background = shape(color, 16)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        setOnTouchListener { v, e ->
            val down = e.action == MotionEvent.ACTION_DOWN
            if (down || e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                val s = if (down) 0.95f else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(100).start()
            }
            false
        }
        setOnClickListener { click(this) }
    }

    private fun openPanel() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            background = shape("#232323", 24)
        }
        fun quickText() = if (prefs.quick) "Кружок перевода: ВКЛ" else "Кружок перевода: выкл"
        box.addView(button(quickText(), if (prefs.quick) "#34558B" else "#171717") {
            prefs.quick = !prefs.quick
            it.text = quickText()
            it.background = shape(if (prefs.quick) "#34558B" else "#171717", 16)
        })
        box.addView(button("Расшифровать поле", "#1B3E68") { translateField(true); closePanel() })

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rows = mutableMapOf<String, TextView>()
        for (c in Ciphers.all) {
            val row = button(c.name, if (c.id == prefs.cipherId) "#34558B" else "#171717") {
                rows[prefs.cipherId]?.background = shape("#171717", 16)
                prefs.cipherId = c.id
                lastNode = null
                it.background = shape("#34558B", 16)
            }
            rows[c.id] = row
            list.addView(row)
        }
        box.addView(ScrollView(this).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(-1, dp(220)).apply { topMargin = dp(6) }
        })

        val holder = FrameLayout(this)
        holder.setPadding(dp(12), dp(12), dp(12), dp(12))
        holder.addView(box, FrameLayout.LayoutParams(dp(260), -2))
        holder.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_OUTSIDE) { closedAt = SystemClock.uptimeMillis(); closePanel() }
            false
        }
        panel = holder
        wm.addView(holder, params(-2, -2, WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH).apply { gravity = Gravity.CENTER })
        pop(box, true)
    }

    private fun closePanel() {
        val p = panel ?: return
        panel = null
        pop(p.getChildAt(0), false) { if (p.isAttachedToWindow) wm.removeView(p) }
    }
}
