package com.autoscroll.app.data

import android.content.Context
import org.json.JSONObject

object ConfigStore {

    private const val PREF_NAME = "auto_scroll_prefs"
    private const val KEY_PLAN = "plan"
    private const val KEY_OVERLAY_X = "overlay_x"
    private const val KEY_OVERLAY_Y = "overlay_y"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): PlanConfig {
        val raw = prefs(context).getString(KEY_PLAN, null) ?: return PlanConfig()
        return try {
            PlanConfig.fromJson(JSONObject(raw))
        } catch (t: Throwable) {
            PlanConfig()
        }
    }

    fun save(context: Context, plan: PlanConfig) {
        prefs(context).edit().putString(KEY_PLAN, plan.toJson().toString()).apply()
    }

    /** 拖过的胶囊位置，没拖过返回 null */
    fun loadOverlayPosition(context: Context): Pair<Int, Int>? {
        val p = prefs(context)
        val x = p.getInt(KEY_OVERLAY_X, -1)
        val y = p.getInt(KEY_OVERLAY_Y, -1)
        return if (x >= 0 && y >= 0) x to y else null
    }

    fun saveOverlayPosition(context: Context, x: Int, y: Int) {
        prefs(context).edit().putInt(KEY_OVERLAY_X, x).putInt(KEY_OVERLAY_Y, y).apply()
    }
}
