package com.weartemp.complication

import android.content.ComponentName
import android.content.Context
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester

/**
 * 测到新值后让表盘立刻同步。
 *
 * 系统对 `requestUpdateAll` 有频率限制，这里再自加一层 60 秒节流：
 * App 前台每 40 秒左右测一次，没必要每次都推表盘——皮温在这点时间里
 * 变化不到 0.1℃，推得太密只会被系统拒。
 *
 * 表盘上的「几分钟前」不靠这次推送走动，靠 complication 返回的 timeline。
 */
object ComplicationUpdater {

    @Volatile
    private var lastRequestAt = 0L

    fun requestUpdate(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastRequestAt < 60_000L) return
        lastRequestAt = now
        runCatching {
            ComplicationDataSourceUpdateRequester.create(
                context,
                ComponentName(context, TempComplicationService::class.java)
            ).requestUpdateAll()
        }
    }
}
