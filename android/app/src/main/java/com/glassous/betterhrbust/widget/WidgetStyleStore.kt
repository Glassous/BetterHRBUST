package com.glassous.betterhrbust.widget

import android.content.Context

/** 单小部件样式覆盖的持久化（SharedPreferences，按 appWidgetId 隔离）。 */
internal object WidgetStyleOverrideStore {
    private const val PREFS_NAME = "widget_style_overrides"
    private const val KEY_PREFIX = "widget_style_override_"

    private fun key(widgetId: Int): String = "$KEY_PREFIX$widgetId"

    fun get(context: Context, widgetId: Int): WidgetStyleOverride? {
        if (widgetId < 0) return null
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(key(widgetId), null) ?: return null
        return WidgetStyleOverride.parse(raw).takeIf { it != WidgetStyleOverride.FOLLOW_GLOBAL }
    }

    fun set(context: Context, widgetId: Int, override: WidgetStyleOverride) {
        if (widgetId < 0) return
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (override == WidgetStyleOverride.FOLLOW_GLOBAL) editor.remove(key(widgetId))
        else editor.putString(key(widgetId), override.key)
        editor.apply()
    }

    fun clear(context: Context, widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        widgetIds.forEach { editor.remove(key(it)) }
        editor.apply()
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
