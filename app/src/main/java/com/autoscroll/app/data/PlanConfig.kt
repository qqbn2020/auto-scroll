package com.autoscroll.app.data

import org.json.JSONArray
import org.json.JSONObject

/** 全局配置：随机间隔区间 + 按顺序执行的计划 */
data class PlanConfig(
    val minIntervalSec: Int = 5,
    val maxIntervalSec: Int = 15,
    val tasks: List<TaskItem> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("minIntervalSec", minIntervalSec)
        put("maxIntervalSec", maxIntervalSec)
        val array = JSONArray()
        tasks.forEach { array.put(it.toJson()) }
        put("tasks", array)
    }

    companion object {
        fun fromJson(json: JSONObject): PlanConfig {
            val tasks = mutableListOf<TaskItem>()
            val array = json.optJSONArray("tasks")
            if (array != null) {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    if (item.optString("packageName").isEmpty()) continue
                    tasks += TaskItem.fromJson(item)
                }
            }
            val min = json.optInt("minIntervalSec", 5).coerceIn(1, 600)
            val max = json.optInt("maxIntervalSec", 15).coerceIn(min, 600)
            return PlanConfig(min, max, tasks)
        }
    }
}
