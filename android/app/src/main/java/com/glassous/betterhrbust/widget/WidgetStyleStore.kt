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

/**
 * 小部件封面缩放与位置精调的持久化（按 [WidgetKind] 隔离，确保 4 个小部件各自独立微调）。
 */
internal object WidgetCoverTransformStore {
    private const val PREFS_NAME = "widget_cover_transforms"
    private const val KIND_KEY_PREFIX = "widget_cover_kind_"

    private fun kindKey(kind: WidgetKind): String = "$KIND_KEY_PREFIX${kind.key}"

    fun get(context: Context, kind: WidgetKind): WidgetCoverTransform {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(kindKey(kind), null)
        return WidgetCoverTransform.parse(raw)
    }

    fun getAll(context: Context): Map<WidgetKind, WidgetCoverTransform> =
        WidgetKind.entries.associateWith { get(context, it) }

    fun set(context: Context, kind: WidgetKind, transform: WidgetCoverTransform) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        val safe = transform.clamped()
        if (safe.isDefault) editor.remove(kindKey(kind))
        else editor.putString(kindKey(kind), safe.encode())
        editor.apply()
    }

    fun setAll(context: Context, transforms: Map<WidgetKind, WidgetCoverTransform>) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        transforms.forEach { (kind, transform) ->
            val safe = transform.clamped()
            if (safe.isDefault) editor.remove(kindKey(kind))
            else editor.putString(kindKey(kind), safe.encode())
        }
        editor.apply()
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
