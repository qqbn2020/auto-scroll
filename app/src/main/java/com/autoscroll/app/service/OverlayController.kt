package com.autoscroll.app.service

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.autoscroll.app.R
import com.autoscroll.app.data.ConfigStore
import com.autoscroll.app.util.Format
import kotlin.math.abs

/**
 * 顶部小胶囊：显示当前在刷哪个应用、剩余时间、下次滑动倒计时。
 * 点按胶囊可以暂停 / 继续计划（暂停时任务计时也冻结）；
 * 长按拖动可以换位置，位置会被记住；并保持屏幕常亮。
 */
class OverlayController(context: Context, private val onToggle: () -> Unit) {

    private val appContext = context.applicationContext
    private val windowManager =
        appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var view: View? = null
    private var textView: TextView? = null
    private var stateIcon: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var dragging = false

    fun show() {
        if (view != null || !Settings.canDrawOverlays(appContext)) return

        val content = LayoutInflater.from(appContext).inflate(R.layout.overlay_pill, null)
        content.background = GradientDrawable().apply {
            cornerRadius = dp(20f)
            setColor(0xD91B1B1F.toInt())
        }

        val metrics = appContext.resources.displayMetrics
        val saved = ConfigStore.loadOverlayPosition(appContext)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (saved?.first ?: dp(12f).toInt())
                .coerceIn(0, metrics.widthPixels - dp(80f).toInt())
            y = (saved?.second ?: dp(96f).toInt())
                .coerceIn(0, metrics.heightPixels - dp(48f).toInt())
        }

        content.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) dragging = true
                    if (dragging) {
                        // 跟手指走；超出屏幕的部分自动收回来
                        params.x = (startX + dx).toInt()
                            .coerceIn(0, (metrics.widthPixels - v.width).coerceAtLeast(0))
                        params.y = (startY + dy).toInt()
                            .coerceIn(0, (metrics.heightPixels - v.height).coerceAtLeast(0))
                        runCatching { windowManager.updateViewLayout(v, params) }
                    }
                }

                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        ConfigStore.saveOverlayPosition(appContext, params.x, params.y)
                    } else {
                        onToggle()
                    }
                }
            }
            true
        }

        val added = runCatching { windowManager.addView(content, params) }.isSuccess
        if (added) {
            view = content
            layoutParams = params
            textView = content.findViewById(R.id.tvOverlay)
            stateIcon = content.findViewById(R.id.ivOverlayState)
        }
    }

    fun update(status: RunState.Status) {
        val paused = status.paused || status.outside
        stateIcon?.setImageResource(
            if (paused) R.drawable.ic_bubble_play else R.drawable.ic_bubble_stop
        )

        val parts = mutableListOf<String>()
        if (status.totalTasks > 0 && status.taskIndex >= 0) {
            parts += "${status.taskIndex + 1}/${status.totalTasks}"
        }
        if (status.taskLabel.isNotEmpty()) parts += status.taskLabel
        if (paused) {
            parts += appContext.getString(
                if (status.paused) R.string.overlay_paused else R.string.overlay_outside
            )
        } else {
            if (status.taskRemainingMs > 0) {
                parts += "剩余 " + Format.duration(status.taskRemainingMs)
            }
            if (status.nextSwipeInMs > 0) {
                parts += "${(status.nextSwipeInMs + 999) / 1000}s 后滑动"
            }
        }

        textView?.text = when {
            parts.isNotEmpty() -> parts.joinToString(" · ")
            status.message.isNotEmpty() -> status.message
            else -> "自动刷视频"
        }
    }

    fun hide() {
        view?.let { runCatching { windowManager.removeView(it) } }
        view = null
        textView = null
        stateIcon = null
        layoutParams = null
    }

    private fun dp(value: Float): Float =
        value * appContext.resources.displayMetrics.density
}
