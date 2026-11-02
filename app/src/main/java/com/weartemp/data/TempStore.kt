package com.weartemp.data

import android.content.Context

/**
 * 最近一次读数的最小持久化。
 *
 * 为什么需要它：表盘的 complication 是**独立进程组件**，系统给表盘取数时
 * App 可能根本没在跑。皮温又必须连三星健康服务、按需测一轮（20–40 秒）
 * 才有数，不可能在 `onComplicationRequest` 里现测——那会把表盘的 binder
 * 调用拖到超时。
 *
 * 所以策略是「App 测到就写下来，表盘只读这份快照」。代价是表盘上的数字
 * 一定落后于真实值，因此 [MAX_AGE_MS] 之后必须显示为过期，不能拿两小时
 * 前的读数冒充现在。
 */
object TempStore {

    private const val PREF = "weartemp.snapshot"
    private const val KEY_CELSIUS = "celsius"
    private const val KEY_AT = "at"

    /** 超过这个时长，表盘上不再显示数值（误导比留白更糟）。 */
    const val MAX_AGE_MS = 30 * 60 * 1000L

    data class Snapshot(val celsius: Float, val atMillis: Long) {
        fun ageMs(now: Long = System.currentTimeMillis()): Long = (now - atMillis).coerceAtLeast(0)

        fun isStale(now: Long = System.currentTimeMillis()): Boolean = ageMs(now) > MAX_AGE_MS
    }

    fun save(context: Context, celsius: Float, atMillis: Long = System.currentTimeMillis()) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit()
                .putFloat(KEY_CELSIUS, celsius)
                .putLong(KEY_AT, atMillis)
                .apply()
        }
    }

    fun load(context: Context): Snapshot? = runCatching {
        val p = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val at = p.getLong(KEY_AT, 0L)
        if (at <= 0L) return@runCatching null
        val c = p.getFloat(KEY_CELSIUS, Float.NaN)
        if (c.isNaN()) return@runCatching null
        Snapshot(c, at)
    }.getOrNull()

    /** Complication 进程和 App 进程是同一个包，但生命周期独立，读之前先清空。 */
    fun clear(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().clear().apply()
        }
    }
}
