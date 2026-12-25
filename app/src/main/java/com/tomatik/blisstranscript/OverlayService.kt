package com.tomatik.blisstranscript

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/** Кружок поверх приложений и перевод текста в поле ввода на лету. */
class OverlayService : AccessibilityService() {
    private lateinit var prefs: Prefs
    private lateinit var wm: WindowManager
    private var bubble: ImageView? = null
    private var panel: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private var live = false

    // поле = frozen (не трогаем) + out (шифр от original)
    private var node: AccessibilityNodeInfo? = null
    private var frozen = ""
    private var original = ""
    private var out = ""
    private val work = Runnable { translateLive() }

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == "bubble") showBubble() }

    override fun onServiceConnected() {
        prefs = Prefs(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs.sp.registerOnSharedPreferenceChangeListener(listener)
        showBubble()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!live || event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) return
        if (event.packageName == packageName || event.isPassword) return
        val src = event.source ?: return
        if (!src.isEditable || src.isPassword) return
        if (src != node) { reset(); node = src }
        handler.removeCallbacks(work)
        handler.postDelayed(work, prefs.delayMs.toLong())
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacks(work)
        if (::prefs.isInitialized) prefs.sp.unregisterOnSharedPreferenceChangeListener(listener)
        closePanel()
        bubble?.let { wm.removeView(it) }
        bubble = null
        super.onDestroy()
    }

    private fun reset() { frozen = ""; original = ""; out = "" }

    private fun textOf(n: AccessibilityNodeInfo) = if (n.isShowingHintText) "" else n.text?.toString().orEmpty()

    private fun translateLive() {
        val n = node ?: return
        if (!live || !n.refresh()) return
        val cur = textOf(n)
        val shown = frozen + out
        if (cur == shown) return
        when {
            cur.isEmpty() -> { reset(); return }
            cur.startsWith(shown) -> original += cur.substring(shown.length)
            shown.startsWith(cur) && cur.length >= frozen.length && original.isNotEmpty() ->
                original = original.substring(0, original.offsetByCodePoints(original.length, -1))
            else -> { frozen = cur; original = ""; out = ""; return } // правка в середине
        }
        val enc = Ciphers.safe(Ciphers.byId(prefs.cipherId), original, prefs.params, false) ?: return
        if (setText(n, frozen + enc)) out = enc
    }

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

    private fun translateField(decrypt: Boolean) {
        val n = focused() ?: return toast("Сначала нажми на поле ввода")
        val text = textOf(n)
        if (text.isEmpty()) return toast("Поле пустое")
        val res = Ciphers.safe(Ciphers.byId(prefs.cipherId), text, prefs.params, decrypt)
            ?: return toast("Это не похоже на выбранный шифр")
        live = false
        reset()
        if (!setText(n, res)) toast("Это приложение не даёт менять текст")
        paintBubble()
    }

    // ---------- интерфейс поверх приложений ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun shape(color: String, radius: Int) = GradientDrawable().apply {
        setColor(Color.parseColor(color)); cornerRadius = dp(radius).toFloat()
    }

    private fun params(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
    )

    private fun paintBubble() { bubble?.background = shape(if (live) "#0E41A3" else "#192233", 28) }

    private fun showBubble() {
        if (!prefs.bubble) {
            live = false
            closePanel()
            bubble?.let { wm.removeView(it) }
            bubble = null
            return
        }
        if (bubble != null) return
        val view = ImageView(this)
        view.setImageResource(R.drawable.ic_lock_open)
        view.setPadding(dp(13), dp(13), dp(13), dp(13))
        val lp = params(dp(54), dp(54)).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(160) }
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        view.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) { lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt(); wm.updateViewLayout(v, lp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) { if (panel == null) openPanel() else closePanel() }
            }
            true
        }
        bubble = view
        paintBubble()
        wm.addView(view, lp)
    }

    private fun button(text: String, color: String, click: (TextView) -> Unit) = TextView(this).apply {
        this.text = text
        setTextColor(Color.parseColor("#D9E5E5"))
        textSize = 15f
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(11), dp(12), dp(11))
        background = shape(color, 16)
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) }
        setOnClickListener { click(this) }
    }

    private fun openPanel() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(12))
            background = shape("#232323", 24)
        }
        fun liveText() = if (live) "Живой перевод: ВКЛ" else "Живой перевод: выкл"
        box.addView(button(liveText(), if (live) "#34558B" else "#171717") {
            live = !live
            reset()
            node = null
            it.text = liveText()
            it.background = shape(if (live) "#34558B" else "#171717", 16)
            paintBubble()
        })
        box.addView(button("Зашифровать поле", "#1B3E68") { translateField(false); closePanel() })
        box.addView(button("Расшифровать поле", "#1B3E68") { translateField(true); closePanel() })

        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val rows = mutableMapOf<String, TextView>()
        for (c in Ciphers.all) {
            val row = button(c.name, if (c.id == prefs.cipherId) "#34558B" else "#171717") {
                rows[prefs.cipherId]?.background = shape("#171717", 16)
                prefs.cipherId = c.id
                it.background = shape("#34558B", 16)
                // старый шифротекст оставляем как есть, дальше шифруем новым
                frozen += out; original = ""; out = ""
            }
            rows[c.id] = row
            list.addView(row)
        }
        box.addView(ScrollView(this).apply {
            addView(list)
            layoutParams = LinearLayout.LayoutParams(-1, dp(220)).apply { topMargin = dp(6) }
        })
        box.addView(button("Закрыть", "#192233") { closePanel() })
        panel = box
        wm.addView(box, params(dp(260), -2).apply { gravity = Gravity.CENTER })
    }

    private fun closePanel() {
        panel?.let { wm.removeView(it) }
        panel = null
    }
}
