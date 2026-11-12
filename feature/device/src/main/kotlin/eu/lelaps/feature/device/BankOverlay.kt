package eu.lelaps.feature.device

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import eu.lelaps.core.common.Log

/**
 * Panel over the upper part of the screen when a bank app opens during a call (user design after QA D12):
 * "Did someone on the phone tell you to open your bank app?" Yes → scam warning + "Close the bank app".
 * Needs "Display over other apps"; without it the caller shows a notification instead.
 */
object BankOverlay {
    private const val TAG = "BankOverlay"
    private const val DANGER = 0xFFB3261E.toInt()
    private val main = Handler(Looper.getMainLooper())
    private var shown: View? = null

    fun allowed(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Shows the question. Safe from any thread; one panel at a time. */
    fun show(context: Context) {
        main.post {
            if (shown != null) return@post
            val wm = context.getSystemService(WindowManager::class.java) ?: return@post
            val panel = LinearLayout(context)
            render(context, panel, BankOverlayFlow.Step.QUESTION, wm)
            val params =
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    // Window fits below the status bar (default insets).
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT,
                    // Top: bank apps show their fingerprint / face login at the bottom (user feedback, Fold 3).
                ).apply { gravity = Gravity.TOP }
            try {
                wm.addView(panel, params)
                shown = panel
                panel.announceForAccessibility(context.getString(R.string.bank_overlay_question))
            } catch (e: WindowManager.BadTokenException) {
                Log.w(TAG, "overlay not allowed", e)
            } catch (e: SecurityException) {
                Log.w(TAG, "overlay not allowed", e)
            }
        }
    }

    private fun close(wm: WindowManager) {
        shown?.let {
            try {
                wm.removeView(it)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "overlay already gone", e)
            }
        }
        shown = null
    }

    private fun answer(
        context: Context,
        panel: LinearLayout,
        step: BankOverlayFlow.Step,
        a: BankOverlayFlow.Answer,
        wm: WindowManager,
    ) {
        val r = BankOverlayFlow.next(step, a)
        if (r.step == BankOverlayFlow.Step.CLOSED) {
            close(wm)
            if (r.goHome) {
                context.startActivity(
                    Intent(
                        Intent.ACTION_MAIN,
                    ).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        } else {
            render(context, panel, r.step, wm)
            panel.announceForAccessibility(context.getString(R.string.bank_overlay_warning_title))
        }
    }

    private fun render(
        context: Context,
        panel: LinearLayout,
        step: BankOverlayFlow.Step,
        wm: WindowManager,
    ) {
        val dp = { v: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v.toFloat(),
                context.resources.displayMetrics,
            ).toInt()
        }
        panel.removeAllViews()
        panel.orientation = LinearLayout.VERTICAL
        panel.setPadding(dp(20), dp(20), dp(20), dp(24))
        panel.minimumHeight = context.resources.displayMetrics.heightPixels / 3
        panel.background =
            GradientDrawable().apply {
                setColor(DANGER)
                cornerRadii =
                    floatArrayOf(0f, 0f, 0f, 0f, dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat())
            }

        fun text(
            res: Int,
            sizeSp: Float,
            bold: Boolean,
        ) = TextView(context).apply {
            setText(res)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, dp(12))
        }

        fun button(
            res: Int,
            primary: Boolean,
            onClick: () -> Unit,
        ) = Button(context).apply {
            setText(res)
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(if (primary) DANGER else Color.WHITE)
            background =
                GradientDrawable().apply {
                    cornerRadius = dp(24).toFloat()
                    if (primary) setColor(Color.WHITE) else setStroke(dp(2), Color.WHITE)
                }
            minHeight = dp(52)
            setOnClickListener { onClick() }
        }
        val row =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        val weight = {
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd =
                    dp(8)
            }
        }
        when (step) {
            BankOverlayFlow.Step.QUESTION -> {
                panel.addView(text(R.string.bank_overlay_question, 22f, bold = true))
                panel.addView(text(R.string.bank_overlay_question_hint, 16f, bold = false))
                row.addView(
                    button(R.string.bank_overlay_yes, primary = true) {
                        answer(context, panel, step, BankOverlayFlow.Answer.YES, wm)
                    },
                    weight(),
                )
                row.addView(
                    button(R.string.bank_overlay_no, primary = false) {
                        answer(context, panel, step, BankOverlayFlow.Answer.NO, wm)
                    },
                    weight(),
                )
            }
            else -> {
                panel.addView(text(R.string.bank_overlay_warning_title, 22f, bold = true))
                panel.addView(text(R.string.bank_overlay_warning_text, 16f, bold = false))
                row.orientation = LinearLayout.VERTICAL
                row.addView(
                    button(R.string.bank_overlay_close_bank, primary = true) {
                        answer(context, panel, step, BankOverlayFlow.Answer.CLOSE_BANK_APP, wm)
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
                row.addView(
                    TextView(context).apply {
                        setText(R.string.bank_overlay_continue)
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                        gravity = Gravity.CENTER
                        setPadding(0, dp(14), 0, dp(4))
                        isClickable = true
                        setOnClickListener { answer(context, panel, step, BankOverlayFlow.Answer.CONTINUE, wm) }
                    },
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        }
        panel.addView(row)
    }
}
