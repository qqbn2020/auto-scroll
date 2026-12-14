package com.autoscroll.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.autoscroll.app.util.SwipeSpec

/**
 * 只做两件事：
 * 1. 派发滑动手势（模拟手指上滑）
 * 2. 记录当前前台应用的包名（只取包名，不读取屏幕内容）
 */
class AutoAccessibilityService : AccessibilityService() {

    companion object {
        private const val LIMIT_TEXT_NODES = 120
        private const val MAX_TREE_DEPTH = 25

        @Volatile
        var instance: AutoAccessibilityService? = null
            private set

        fun isConnected(): Boolean = instance != null
    }

    @Volatile
    var currentPackage: String? = null
        private set

    /** 实时前台包名：事件缓存可能过期（例如从本应用切到别的应用时没收到事件） */
    val foregroundPackage: String?
        get() {
            val live = try {
                windows.firstOrNull { it.isActive }?.root?.packageName?.toString()
                    ?: rootInActiveWindow?.packageName?.toString()
            } catch (t: Throwable) {
                null
            }
            return live ?: currentPackage
        }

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

    /**
     * 粗略判断当前界面是不是直播间。
     * 特征：底部「说点什么」输入框 + 礼物/在线人数/观众 这类文案同时出现。
     * 只读控件文字，不截屏、不采集内容。
     */
    fun isLikelyLiveRoom(): Boolean {
        val texts = collectTexts(LIMIT_TEXT_NODES)
        if (texts.isEmpty()) return false
        val hasChat = texts.any {
            it.contains("说点什么") || it.contains("说点什么吧") || it.contains("直播间")
        }
        val hasLiveHint = texts.any {
            it.contains("礼物") || it.contains("送礼") || it.contains("在线") ||
                it.contains("观众") || it.contains("点亮")
        }
        return hasChat && hasLiveHint
    }

    /** 检测到直播间就按返回键退出，返回是否按了返回 */
    fun exitLiveRoomIfNeeded(): Boolean {
        if (!isLikelyLiveRoom()) return false
        performGlobalAction(GLOBAL_ACTION_BACK)
        return true
    }

    private fun collectTexts(limit: Int): List<String> {
        val result = ArrayList<String>(limit)

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || result.size >= limit || depth > MAX_TREE_DEPTH) return
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { result += it }
            if (result.size < limit) {
                node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { result += it }
            }
            for (index in 0 until node.childCount) {
                if (result.size >= limit) break
                val child = try {
                    node.getChild(index)
                } catch (t: Throwable) {
                    null
                }
                walk(child, depth + 1)
            }
        }

        try {
            walk(rootInActiveWindow, 0)
        } catch (t: Throwable) {
            // 读取窗口内容失败时按“不是直播间”处理
        }
        return result
    }
}
