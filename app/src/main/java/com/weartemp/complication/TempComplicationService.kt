package com.weartemp.complication

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import com.weartemp.MainActivity
import com.weartemp.R
import com.weartemp.data.TempStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 表盘的皮肤温度 complication。
 *
 * ## 为什么不在这里现测
 *
 * 皮温必须连三星健康服务、按需测一轮才有数，一轮 20–40 秒。而
 * `onComplicationRequest` 是表盘进程发来的 binder 调用，几秒内不回就会超时，
 * 表盘上直接显示成坏掉的占位。所以这里只读 [TempStore] 里 App 写下的快照，
 * 毫秒级返回；点一下表盘打开 App，App 在 `onStart` 里立刻发起一轮测量。
 *
 * ## 为什么返回 timeline
 *
 * 系统对 complication 的定时刷新下限是 5 分钟，息屏下还会往后推。只返回一条
 * 数据的话，标题上的「3 分钟前」会卡整整 5 分钟不动，看着像停了。这里把未来
 * 半小时里每分钟的文案一次性交出去，表盘自己按时间切换，等于不耗电也在走。
 *
 * 快照超过 [TempStore.MAX_AGE_MS] 后一律显示 `--°`：两小时前的读数拿来当现在
 * 用，比留白更容易误判。
 */
class TempComplicationService : ComplicationDataSourceService() {

    /**
     * 读存储 + 拼 timeline 都在 IO 线程做。
     *
     * `onComplicationRequest` 是表盘进程发来的 binder 调用，虽然这里只是读一个
     * SharedPreferences，但首次访问要落盘，卡在主线程上等于卡住整个服务的消息队列。
     */
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val tapAction: PendingIntent by lazy {
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** 表盘选择器里的样例。固定值，不读存储、不碰传感器。 */
    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        build(type, celsius = 33.4f, ageMs = 0L)

    override fun onComplicationRequest(
        request: ComplicationRequest,
        listener: ComplicationDataSourceService.ComplicationRequestListener
    ) {
        val type = request.complicationType
        scope.launch {
            val snap = TempStore.load(this@TempComplicationService)
            val celsius = snap?.celsius
            val ageMs = snap?.ageMs() ?: Long.MAX_VALUE

            val timeline = runCatching { buildTimeline(type, celsius, ageMs) }.getOrNull()
            // 表盘不支持 timeline 或传输失败时退回单条；再不行退回 SHORT_TEXT 的过期态
            val single = timeline?.defaultComplicationData ?: build(type, celsius, ageMs)
                ?: build(ComplicationType.SHORT_TEXT, null, Long.MAX_VALUE)

            withContext(Dispatchers.Main) {
                if (timeline == null || single == null) {
                    runCatching { single?.let { listener.onComplicationData(it) } }
                } else {
                    runCatching { listener.onComplicationDataTimeline(timeline) }
                        .onFailure { runCatching { listener.onComplicationData(single) } }
                }
            }
        }
    }

    /**
     * 当前值 + 直到过期为止的逐分钟条目。
     *
     * 第一条从「下一个整分钟」开始，保证区间首尾相接；在那之前的时间段由
     * default 数据（当前值）覆盖，不会出现空档。
     */
    private fun buildTimeline(
        type: ComplicationType,
        celsius: Float?,
        ageMs: Long
    ): ComplicationDataTimeline? {
        val current = build(type, celsius, ageMs) ?: return null
        // 没数据 / 已过期：没有随时间变化的必要，给单条就行
        if (celsius == null || ageMs >= TempStore.MAX_AGE_MS) {
            return ComplicationDataTimeline(current, emptyList())
        }

        val nowMs = System.currentTimeMillis()
        val toNextMinute = 60_000L - (ageMs % 60_000L)
        val firstStart = Instant.ofEpochMilli(nowMs + toNextMinute).truncatedTo(ChronoUnit.SECONDS)

        val entries = (0 until MAX_TIMELINE_MINUTES).mapNotNull { i ->
            val entryAge = ageMs + toNextMinute + i * 60_000L
            if (entryAge >= TempStore.MAX_AGE_MS) return@mapNotNull null
            val data = build(type, celsius, entryAge) ?: return@mapNotNull null
            TimelineEntry(
                TimeInterval(
                    firstStart.plusSeconds(i * 60L),
                    firstStart.plusSeconds((i + 1) * 60L)
                ),
                data
            )
        }
        return ComplicationDataTimeline(current, entries)
    }

    private fun build(type: ComplicationType, celsius: Float?, ageMs: Long): ComplicationData? {
        val stale = celsius == null || ageMs >= TempStore.MAX_AGE_MS
        val value = celsius?.takeIf { !it.isNaN() }

        val text = if (stale || value == null) "--°"
        else String.format(Locale.US, "%.1f°", value)

        val title = when {
            stale -> "打开 App"
            ageMs < 2 * 60_000L -> "皮温"
            ageMs < 60 * 60_000L -> "${ageMs / 60_000L} 分钟前"
            else -> "很久以前"
        }

        val detail = when {
            stale -> "没有新鲜的皮肤温度，点一下打开「皮温」测一次"
            ageMs < 2 * 60_000L -> "皮肤温度 ${fmt(value)}℃，刚刚测量"
            else -> "皮肤温度 ${fmt(value)}℃，${ageMs / 60_000L} 分钟前测量"
        }

        val icon = MonochromaticImage.Builder(
            Icon.createWithResource(this, R.drawable.ic_complication_temp)
        ).build()

        return when (type) {
            ComplicationType.SHORT_TEXT ->
                ShortTextComplicationData.Builder(
                    PlainComplicationText.Builder(text).build(),
                    PlainComplicationText.Builder(detail).build()
                )
                    .setTitle(PlainComplicationText.Builder(title).build())
                    .setMonochromaticImage(icon)
                    .setTapAction(tapAction)
                    .build()

            ComplicationType.LONG_TEXT ->
                LongTextComplicationData.Builder(
                    PlainComplicationText.Builder(
                        if (stale) "点一下打开「皮温」测一次" else "皮肤温度 ${fmt(value)}℃，$title"
                    ).build(),
                    PlainComplicationText.Builder(detail).build()
                )
                    .setTitle(PlainComplicationText.Builder(if (stale) "皮肤温度" else title).build())
                    .setTapAction(tapAction)
                    .build()

            // 进度条按 0–40℃ 铺满。过期时给 0，槽是空的——比画一条满格更直观。
            ComplicationType.RANGED_VALUE ->
                RangedValueComplicationData.Builder(
                    value?.takeIf { !stale } ?: 0f,
                    0f,
                    40f,
                    PlainComplicationText.Builder(detail).build()
                )
                    .setText(PlainComplicationText.Builder(text).build())
                    .setTitle(PlainComplicationText.Builder(title).build())
                    .setMonochromaticImage(icon)
                    .setTapAction(tapAction)
                    .build()

            else -> null
        }
    }

    private fun fmt(v: Float?): String =
        v?.let { String.format(Locale.US, "%.1f", it) } ?: "--"

    private companion object {
        /**
         * 30 分钟：快照有效期本身就是 30 分钟，再多生成没有意义——
         * 那些条目永远不会被显示，只是白占 binder 的包体。
         */
        const val MAX_TIMELINE_MINUTES = 30
    }
}
