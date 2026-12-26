package com.google.ai.edge.gallery.ui.common.asr

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.gallery.R

internal data class BubbleLine(val user: Boolean, val text: String)

internal fun bubbleLines(history: List<BubbleLine>, draft: String, expanded: Boolean): List<BubbleLine> {
    val lines = history.filter { it.text.isNotBlank() } +
        if (draft.isBlank()) emptyList() else listOf(BubbleLine(true, draft))
    if (expanded) return lines
    val start = lines.indexOfLast { it.user }.coerceAtLeast(0)
    return lines.drop(start).takeLast(2)
}

internal class JarvisBubble(context: Context, private val dismiss: () -> Unit) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private fun dp(n: Int) = (n * root.resources.displayMetrics.density).toInt()
    private val root = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val cyan = Color.rgb(90, 232, 255)
    private val title = TextView(context)
    private val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context)
    private val preview = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var expanded = false
    private var history = emptyList<BubbleLine>()
    private var draft = ""
    private val params = WindowManager.LayoutParams(
        0, 0, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_SECURE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.RIGHT
        x = dp(12)
        y = dp(24)
    }

    init {
        root.background = GradientDrawable().apply {
            setColor(Color.rgb(5, 18, 35))
            cornerRadius = dp(20).toFloat()
            setStroke(dp(1), cyan)
        }
        root.setPadding(dp(12), dp(4), dp(8), dp(10))
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        title.setTextColor(cyan)
        title.gravity = Gravity.CENTER_VERTICAL
        title.setOnClickListener { toggle() }
        title.setCompoundDrawables(context.getDrawable(R.drawable.jarvis_themed)?.apply {
            setTint(cyan)
            setBounds(0, 0, dp(44), dp(44))
        }, null, null, null)
        header.addView(title, LinearLayout.LayoutParams(0, dp(48), 1f))
        header.addView(TextView(context).apply {
            text = "×"
            textSize = 24f
            gravity = Gravity.CENTER
            contentDescription = "Close conversation bubble"
            setTextColor(Color.WHITE)
            setOnClickListener { dismiss() }
        }, dp(48), dp(48))
        root.addView(header)
        preview.setOnClickListener { toggle() }
        root.addView(preview)
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        resize()
    }

    private fun resize() {
        val bounds = wm.currentWindowMetrics.bounds
        params.width = minOf(dp(if (expanded) 470 else 310), bounds.width() - dp(32))
        params.height = if (expanded) bounds.height() * 2 / 3 else -2
        preview.visibility = if (expanded) View.GONE else View.VISIBLE
        scroll.visibility = if (expanded) View.VISIBLE else View.GONE
    }

    private fun toggle() {
        expanded = !expanded
        resize()
        runCatching { wm.updateViewLayout(root, params) }.onFailure { dismiss(); return }
        render(true)
    }

    fun show() = runCatching { wm.addView(root, params) }.isSuccess
    fun close() { runCatching { wm.removeViewImmediate(root) } }

    fun update(messages: List<BubbleLine>, live: String) {
        if (messages == history && live == draft && title.text.isNotEmpty()) return
        history = messages
        draft = live
        render(!scroll.canScrollVertically(1))
    }

    private fun render(follow: Boolean) {
        title.text = if (expanded) "JARVIS  •  Collapse" else "JARVIS  •  Expand"
        val container = if (expanded) body else preview
        val lines = bubbleLines(history, draft, expanded)
        while (container.childCount > lines.size) container.removeViewAt(container.childCount - 1)
        lines.forEachIndexed { index, line ->
            val label = container.getChildAt(index) as? TextView ?: TextView(root.context).apply {
                setPadding(dp(6), dp(5), dp(8), dp(5))
                if (!expanded) {
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                }
                container.addView(this)
            }
            label.setTextColor(if (line.user) cyan else Color.WHITE)
            val content = (if (line.user) "You   " else "JARVIS   ") + line.text
            if (label.text != content) label.text = content
        }
        if (expanded && follow) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }
}
