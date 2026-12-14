package com.autoscroll.app.util

import android.util.DisplayMetrics
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** 一次滑动的手势参数（贝塞尔控制点 + 时长） */
data class SwipeSpec(
    val startX: Float,
    val startY: Float,
    val control1X: Float,
    val control1Y: Float,
    val control2X: Float,
    val control2Y: Float,
    val endX: Float,
    val endY: Float,
    val durationMs: Long
)

/**
 * 拟人化参数生成器。
 *
 * 目标：让每次滑动的起止坐标、轨迹弧度、滑动时长、两次滑动之间的间隔都不固定，
 * 并混入「犹豫」「回看」「连划」等人类常见行为，避免出现固定节律。
 */
object Humanizer {

    enum class SwipeAction {
        /** 正常的向上滑动，切换到下一条 */
        NORMAL,

        /** 只滑一点点，像在犹豫 / 手滑 */
        HESITATE,

        /** 往回滑一点，像在回看上一个视频 */
        REWATCH
    }

    /** 随机挑选这一次的行为，大概率是正常上滑 */
    fun pickAction(): SwipeAction {
        val r = Random.nextFloat()
        return when {
            r < 0.07f -> SwipeAction.HESITATE
            r < 0.10f -> SwipeAction.REWATCH
            else -> SwipeAction.NORMAL
        }
    }

    /** 两次滑动之间的随机等待（毫秒） */
    fun intervalMs(minIntervalSec: Int, maxIntervalSec: Int): Long {
        val minSec = minIntervalSec.coerceAtLeast(1)
        val maxSec = max(maxIntervalSec, minSec)
        val low = minSec * 1000L
        val high = maxSec * 1000L
        if (high <= low) return low
        val base = Random.nextLong(low, high)
        // 大约 40% 的情况再叠加一点抖动，让间隔分布更不规则
        val jitter = if (Random.nextFloat() < 0.4f) {
            Random.nextLong(0L, max(500L, base / 2))
        } else {
            0L
        }
        return base + jitter
    }

    /** 生成一次滑动的手势参数 */
    fun swipeSpec(metrics: DisplayMetrics, action: SwipeAction): SwipeSpec {
        val width = metrics.widthPixels.toFloat().coerceAtLeast(1f)
        val height = metrics.heightPixels.toFloat().coerceAtLeast(1f)

        // 起点：屏幕中部偏左。避开右侧点赞/评论/购物车等互动按钮，
        // 以及底部评论输入框和 tab 栏，降低误触进直播间/评论区的概率
        val startX = width * (0.16f + Random.nextFloat() * 0.26f)
        val startY = height * (0.56f + Random.nextFloat() * 0.16f)

        val distance = when (action) {
            SwipeAction.NORMAL -> height * (0.34f + Random.nextFloat() * 0.18f)
            // 「犹豫」的小幅滑动也要给足时长，否则容易被系统判成点击而误触
            SwipeAction.HESITATE -> height * (0.12f + Random.nextFloat() * 0.08f)
            SwipeAction.REWATCH -> -height * (0.10f + Random.nextFloat() * 0.08f)
        }

        // 终点带一点横向漂移，避免完全垂直的机器感
        val drift = width * (Random.nextFloat() - 0.5f) * 0.12f
        val endX = (startX + drift).coerceIn(width * 0.08f, width * 0.92f)
        val endY = (startY - distance).coerceIn(height * 0.05f, height * 0.95f)

        val duration = when (action) {
            SwipeAction.HESITATE -> Random.nextLong(620L, 1_000L)
            SwipeAction.REWATCH -> Random.nextLong(420L, 700L)
            SwipeAction.NORMAL -> Random.nextLong(260L, 420L)
        }

        // 控制点制造轻微弧线
        val bend = width * (Random.nextFloat() - 0.5f) * 0.10f
        val deltaY = startY - endY
        val control1X = startX + bend
        val control1Y = startY - deltaY * 0.35f
        val control2X = endX - bend
        val control2Y = startY - deltaY * 0.70f

        return SwipeSpec(
            startX = startX.coerceIn(1f, width - 1f),
            startY = startY.coerceIn(1f, height - 1f),
            control1X = control1X.coerceIn(1f, width - 1f),
            control1Y = control1Y.coerceIn(1f, height - 1f),
            control2X = control2X.coerceIn(1f, width - 1f),
            control2Y = control2Y.coerceIn(1f, height - 1f),
            endX = endX.coerceIn(1f, width - 1f),
            endY = endY.coerceIn(1f, height - 1f),
            durationMs = min(duration, 1_100L)
        )
    }
}
