package com.autoscroll.app.ui

import android.content.Context
import android.graphics.drawable.Drawable

/** 应用图标缓存，避免列表滚动时反复读包信息 */
object AppIcons {

    private val cache = HashMap<String, Drawable>()

    fun load(context: Context, packageName: String): Drawable? {
        cache[packageName]?.let { return it }
        val drawable = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull() ?: return null
        cache[packageName] = drawable
        return drawable
    }
}
