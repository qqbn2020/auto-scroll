package com.autoscroll.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import com.autoscroll.app.util.SwipeSpec

/**
 * 只做两件事：
 * 1. 派发滑动手势（模拟手指上滑）
 * 2. 记录当前前台应用的包名（只取包名，不读取屏幕内容）
 */
class AutoAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: AutoAccessibilityService? = null
            private set

        fun isConnected(): Boolean = instance != null
    }

    @Volatile
    var currentPackage: String? = null
        private set

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            event.packageName?.toString()?.let { currentPackage = it }
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    /** 按给定参数派发一次滑动手势 */
    fun performSwipe(spec: SwipeSpec): Boolean {
        val path = Path().apply {
            moveTo(spec.startX, spec.startY)
            cubicTo(
                spec.control1X, spec.control1Y,
                spec.control2X, spec.control2Y,
                spec.endX, spec.endY
            )
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, spec.durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return try {
            dispatchGesture(gesture, null, null)
        } catch (t: Throwable) {
            false
        }
    }
}
