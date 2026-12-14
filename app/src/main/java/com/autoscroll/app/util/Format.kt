package com.autoscroll.app.util

/** 文本格式化工具 */
object Format {

    /** 毫秒 -> mm:ss */
    fun duration(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val minute = totalSec / 60
        val second = totalSec % 60
        return "%02d:%02d".format(minute, second)
    }

    /** 分钟 -> 1 小时 30 分 */
    fun minutes(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        val hour = m / 60
        val rest = m % 60
        return when {
            hour == 0 -> "$m 分钟"
            rest == 0 -> "$hour 小时"
            else -> "$hour 小时 $rest 分"
        }
    }
}
