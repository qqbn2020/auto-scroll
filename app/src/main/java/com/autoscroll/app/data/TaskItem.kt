package com.autoscroll.app.data

import org.json.JSONObject
import java.util.UUID

/** 计划中的一条：某个应用刷多少分钟 */
data class TaskItem(
    val id: String = UUID.randomUUID().toString(),
    val packageName: String,
    val label: String,
    val minutes: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("packageName", packageName)
        put("label", label)
        put("minutes", minutes)
    }

    companion object {
        fun fromJson(json: JSONObject): TaskItem = TaskItem(
            id = json.optString("id").ifEmpty { UUID.randomUUID().toString() },
            packageName = json.optString("packageName"),
            label = json.optString("label"),
            minutes = json.optInt("minutes", 30)
        )
    }
}
