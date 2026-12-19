package eu.lelaps.feature.messages

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import eu.lelaps.core.common.Log

/**
 * Phase 30: red banner at the top of the screen when the app that got a dangerous message opens.
 * Same look as the bank-call panel. Touches outside it reach the app; "OK" closes it for good.
 */
object MessageBanner {
    private const val TAG = "MessageBanner"
    private const val DANGER = 0xFFB3261E.toInt()
    private val main = Handler(Looper.getMainLooper())
    private var shown: View? = null

    fun show(
        context: Context,
        senders: List<String>,
        onOk: () -> Unit,
    ) {
        main.post {
            val wm = context.getSystemService(WindowManager::class.java) ?: return@post
            remove(wm)
            val panel =
                build(context, senders) {
                    remove(wm)
                    onOk()
                }
            val params =
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                    PixelFormat.TRANSLUCENT,
                ).apply { gravity = Gravity.TOP }
            try {
                wm.addView(panel, params)
                shown = panel
                panel.announceForAccessibility(context.getString(R.string.banner_title))
            } catch (e: WindowManager.BadTokenException) {
                Log.w(TAG, "banner not allowed", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "banner not allowed", e)
            }
        }
    }

    fun hide(context: Context) {
        main.post { context.getSystemService(WindowManager::class.java)?.let(::remove) }
    }

    private fun remove(wm: WindowManager) {
        shown?.let {
            try {
                wm.removeView(it)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "banner already gone", e)
            }
        }
        shown = null
    }

    private fun build(
        context: Context,
        senders: List<String>,
        onOk: () -> Unit,
    ): LinearLayout {
        val dp = { v: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v.toFloat(),
                context.resources.displayMetrics,
            ).toInt()
        }
        val panel = LinearLayout(context)
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(20), dp(16), dp(20), dp(16))
        panel.background =
            GradientDrawable().apply {
                setColor(DANGER)
                val r = dp(24).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }

        fun text(
            value: String,
            sizeSp: Float,
            bold: Boolean,
        ) = TextView(context).apply {
            text = value
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(8))
        }
        panel.addView(text(context.getString(R.string.banner_title), 20f, true))
        panel.addView(text(context.getString(R.string.banner_text, senders.distinct().joinToString(", ")), 17f, false))
        panel.addView(
            Button(context).apply {
                setText(R.string.banner_ok)
                isAllCaps = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTextColor(DANGER)
                background =
                    GradientDrawable().apply {
                        setColor(Color.WHITE)
                        cornerRadius = dp(24).toFloat()
                    }
                setOnClickListener { onOk() }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52)),
        )
        return panel
    }
}
