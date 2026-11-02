package com.weartemp.health

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.ValueKey
import com.weartemp.complication.ComplicationUpdater
import com.weartemp.data.TempStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 三星 Health Sensor SDK 的真实实现。
 *
 * 关键点（来自官方 Skin Temperature Code Lab 的实测流程）：
 *
 * **皮肤温度没有「一直监听就一直出数」这回事。** SDK 给两个 tracker：
 * - `SKIN_TEMPERATURE_ON_DEMAND`：`setEventListener()` 即发起**一次**测量，
 *   结果通过 `onDataReceived` 回来，然后静默，直到再次 `setEventListener()`；
 * - `SKIN_TEMPERATURE_CONTINUOUS`：常驻监听，但三星为省电把它绑在睡眠场景，
 *   白天基本不出数。
 *
 * 之前版本是「挂上 listener 就等」，在 on-demand 语义下等于只测了第一次：
 * 那一次若 STATUS 失败（手腕没戴稳、环境温度不达标），界面就永远停在「等待采样」。
 *
 * 现在改成**测量循环**：发起一次 → 等结果（最长 45 秒）→ 卸载 listener →
 * 冷却几秒 → 再测。失败退避重试，连续失败也不会停死。
 *
 * 另有三条硬约束，写错就静默失败：
 * 1. [HealthTrackingService] 必须在**有 Looper 的线程**上构造并 `connectService()`；
 * 2. `getHealthTracker()` 只能在 `onConnectionSuccess()` 之后调用，提前调返回 null；
 * 3. 未开 Health Sensor Service 开发者模式时连接能成功，但 tracker 回调给
 *    `SDK_POLICY_ERROR` —— 这是唯一的判定信号。
 */
class SamsungSkinTempSource(context: Context) : SkinTempSource {

    private companion object {
        /** 一次 on-demand 测量的最长等待：官方 sample 常见 20–40 秒，留足余量。 */
        const val MEASURE_TIMEOUT_MS = 45_000L

        /** 半程若毫无回调，补一次 flush 试试。 */
        const val FLUSH_KICK_MS = 25_000L

        /** 只收到 STATUS 帧时的宽限：有些固件分两帧回，别急着判失败。 */
        const val INVALID_GRACE_MS = 3_000L

        /** 成功后到下一轮的间隔。皮温几分钟才变 0.1℃，没必要贴着测。 */
        const val GAP_OK_MS = 1_500L

        /** 单次失败后的间隔：给传感器一点冷却，也避免把电池烧穿。 */
        const val GAP_FAIL_MS = 5_000L

        /** 连败到这么多次后拉长间隔，仍在重试，只是不空转。 */
        const val GAP_TIRED_MS = 20_000L
        const val TIRED_AFTER = 4
    }

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private val _link = MutableStateFlow<LinkState>(LinkState.Idle)
    override val link: StateFlow<LinkState> = _link.asStateFlow()

    private val _samples = MutableStateFlow<List<Sample>>(emptyList())
    override val samples: StateFlow<List<Sample>> = _samples.asStateFlow()

    private val _streaming = MutableStateFlow(false)
    override val streaming: StateFlow<Boolean> = _streaming.asStateFlow()

    private val _diag = MutableStateFlow(Diag())
    override val diag: StateFlow<Diag> = _diag.asStateFlow()

    private var service: HealthTrackingService? = null
    private var tracker: HealthTracker? = null

    @Volatile
    private var trackerType: HealthTrackerType? = null

    /** 生命周期是否仍希望采样（onStart 之后、onStop 之前）。 */
    @Volatile
    private var active = false

    /** 测量循环是否在跑。与 [active] 分开：暂停后可以原地重启循环。 */
    private var loopOn = false

    /** 当前是否有一轮测量在等待结果。 */
    private var measuring = false

    private var cycles = 0
    private var okCount = 0
    private var failStreak = 0

    @Volatile
    private var lastStatus: Int? = null

    @Volatile
    private var lastRaw: Float? = null

    private var note = ""

    // ---------------------------------------------------------------- 生命周期

    override fun start() {
        active = true
        // 不能同步判断 service：retry() 是 release() + start()，
        // 两次调用都往主线程排队，必须让它们严格按顺序执行。
        main.post {
            if (!active) return@post
            if (service != null) {
                if (tracker == null) attachTracker()
                if (tracker != null) {
                    _streaming.value = true
                    startLoop()
                }
                return@post
            }
            _link.value = LinkState.Connecting
            connectInternal()
        }
    }

    override fun stop() {
        active = false
        main.post { halt() }
    }

    override fun release() {
        stop()
    }

    private fun halt() {
        stopLoop()
        // 先写诊断再拆 tracker：拆完 trackerType 就是 null，诊断页会显示成「—」
        _streaming.value = false
        publishDiag("已暂停")
        detachTracker()
        service?.let { runCatching { it.disconnectService() } }
        service = null
    }

    // ---------------------------------------------------------------- 连接

    private fun connectInternal() {
        if (service != null) return
        val svc = runCatching { HealthTrackingService(connectionListener, appContext) }.getOrNull()
        if (svc == null) {
            _link.value = LinkState.Failed(FailureKind.NoHealthPlatform, "无法构造 HealthTrackingService")
            return
        }
        service = svc
        runCatching { svc.connectService() }.onFailure {
            service = null
            _link.value = LinkState.Failed(FailureKind.Unknown, it.message ?: "connectService 失败")
        }
    }

    private val connectionListener = object : ConnectionListener {
        override fun onConnectionSuccess() {
            // 连接是异步的，回调回来时用户可能已经退出
            main.post {
                if (!active) {
                    halt()
                    return@post
                }
                attachTracker()
                if (tracker != null) {
                    _streaming.value = true
                    startLoop()
                }
            }
        }

        override fun onConnectionEnded() {
            main.post {
                stopLoop()
                detachTracker()
                // 服务已断开，引用要一起清掉，否则下次 start() 会以为还连着
                service = null
                _streaming.value = false
                if (active) {
                    _link.value = LinkState.Failed(FailureKind.Disconnected, "健康服务主动断开")
                    publishDiag("服务断开")
                }
                // active == false 时是我们自己 halt() 触发的断开，
                // 此时不要再盖掉「已暂停」那条诊断
            }
        }

        override fun onConnectionFailed(error: HealthTrackerException?) {
            val code = error?.errorCode ?: -1
            val kind = when (code) {
                HealthTrackerException.PACKAGE_NOT_INSTALLED -> FailureKind.NoHealthPlatform
                HealthTrackerException.OLD_PLATFORM_VERSION -> FailureKind.OldPlatform
                else -> FailureKind.Unknown
            }
            main.post {
                _link.value = LinkState.Failed(kind, "errorCode=$code")
                publishDiag("连接失败 errorCode=$code")
            }
        }
    }

    // ---------------------------------------------------------------- tracker

    private fun attachTracker() {
        val svc = service ?: return
        if (tracker != null) return

        val supported = runCatching {
            svc.trackingCapability.supportHealthTrackerTypes
        }.getOrNull().orEmpty()

        val skinTypes = supported.filter { it.name.startsWith("SKIN_TEMPERATURE") }
        _diag.value = _diag.value.copy(
            supported = if (skinTypes.isEmpty()) "无" else skinTypes.joinToString("/") { it.name }
        )

        // 优先 on-demand：这是白天唯一真正会出数的通道。
        // CONTINUOUS 只在睡眠场景被系统放行，挂在它上面等于干等。
        val type = when {
            HealthTrackerType.SKIN_TEMPERATURE_ON_DEMAND in supported ->
                HealthTrackerType.SKIN_TEMPERATURE_ON_DEMAND
            HealthTrackerType.SKIN_TEMPERATURE_CONTINUOUS in supported ->
                HealthTrackerType.SKIN_TEMPERATURE_CONTINUOUS
            HealthTrackerType.SKIN_TEMPERATURE in supported ->
                HealthTrackerType.SKIN_TEMPERATURE
            else -> null
        }

        if (type == null) {
            _link.value = LinkState.Failed(
                FailureKind.Unsupported,
                "capability 中无皮温 tracker（共 ${supported.size} 项）"
            )
            publishDiag("无可用皮温 tracker")
            return
        }

        val t = runCatching { svc.getHealthTracker(type) }.getOrNull()
        if (t == null) {
            _link.value = LinkState.Failed(FailureKind.Unknown, "getHealthTracker 返回 null")
            publishDiag("getHealthTracker 返回 null")
            return
        }
        tracker = t
        trackerType = type
        _link.value = LinkState.Ready
        _streaming.value = true
        publishDiag("准备测量")
    }

    private fun detachTracker() {
        tracker?.let { runCatching { it.unsetEventListener() } }
        tracker = null
        trackerType = null
    }

    // ---------------------------------------------------------------- 测量循环

    private val nextCycle = Runnable { runCycle() }

    private val measureTimeout = Runnable {
        finishCycle(temp = null, status = lastStatus, reason = "超时")
    }

    /**
     * 半程踢一脚。
     *
     * 部分固件在 `setEventListener` 之后并不会立刻开始采样，需要 `flush()` 才会
     * 真正驱动一次测量。只在「一点回调都没有」时补这一脚，避免干扰走官方路径的机器。
     */
    private val flushKick = Runnable {
        if (!measuring || lastStatus != null || lastRaw != null) return@Runnable
        val t = tracker ?: return@Runnable
        val ok = runCatching { t.flush() }.getOrDefault(false)
        publishDiag(if (ok) "第 $cycles 次测量中（已触发 flush）" else "flush 不支持")
    }

    /** 只收到无效帧时的兜底：等一小会儿没有后续就判这一轮失败。 */
    private val invalidGrace = Runnable {
        finishCycle(temp = null, status = lastStatus, reason = "无效帧")
    }

    private fun startLoop() {
        if (loopOn || tracker == null) return
        loopOn = true
        scheduleCycle(0L)
    }

    private fun stopLoop() {
        loopOn = false
        measuring = false
        main.removeCallbacks(nextCycle)
        main.removeCallbacks(measureTimeout)
        main.removeCallbacks(invalidGrace)
        main.removeCallbacks(flushKick)
    }

    private fun scheduleCycle(delayMs: Long) {
        if (!loopOn) return
        main.removeCallbacks(nextCycle)
        main.postDelayed(nextCycle, delayMs)
    }

    private fun runCycle() {
        if (!active || !loopOn || measuring) return
        val t = tracker ?: return

        measuring = true
        cycles++
        lastStatus = null
        lastRaw = null
        publishDiag("第 $cycles 次测量中")

        runCatching { t.setEventListener(eventListener) }.onFailure { e ->
            // 这里不能直接报错退出：偶发一次 IllegalStateException（上一轮还没完全停干净）
            // 很常见，直接进 Failed 会让界面卡在错误页，而用户并没有做错任何事。
            measuring = false
            failStreak++
            if (failStreak >= TIRED_AFTER) {
                stopLoop()
                _streaming.value = false
                _link.value = LinkState.Failed(FailureKind.Unknown, e.message ?: "setEventListener 失败")
                publishDiag("setEventListener 连败：${e.message}")
            } else {
                publishDiag("setEventListener 失败，稍后重试：${e.message}")
                scheduleCycle(GAP_FAIL_MS)
            }
            return
        }
        main.removeCallbacks(measureTimeout)
        main.postDelayed(measureTimeout, MEASURE_TIMEOUT_MS)
        main.removeCallbacks(flushKick)
        main.postDelayed(flushKick, FLUSH_KICK_MS)
    }

    /**
     * 结束一轮。
     *
     * on-demand tracker 测完必须 unset，否则下一次 setEventListener 不会重新发起测量。
     */
    private fun finishCycle(temp: Float?, status: Int?, reason: String) {
        if (!measuring) return
        measuring = false
        main.removeCallbacks(measureTimeout)
        main.removeCallbacks(invalidGrace)
        main.removeCallbacks(flushKick)
        tracker?.let { runCatching { it.unsetEventListener() } }

        if (temp != null) {
            failStreak = 0
            okCount++
            _samples.value = (_samples.value + Sample(temp, System.currentTimeMillis())).takeLast(600)
            // 表盘读的是这份快照：complication 在独立进程里醒来时，这里可能早就没跑了
            TempStore.save(appContext, temp)
            ComplicationUpdater.requestUpdate(appContext)
            publishDiag("正常")
        } else {
            failStreak++
            val why = when {
                status != null -> "STATUS=$status"
                reason.isNotEmpty() -> reason
                else -> "无有效值"
            }
            publishDiag("第 $cycles 次未出数（$why）")
        }

        if (!active || !loopOn) return

        val gap = when {
            temp != null -> GAP_OK_MS
            failStreak >= TIRED_AFTER -> GAP_TIRED_MS
            else -> GAP_FAIL_MS
        }
        scheduleCycle(gap)
    }

    // ---------------------------------------------------------------- 数据

    private val eventListener = object : HealthTracker.TrackerEventListener {
        override fun onDataReceived(dataPoints: MutableList<DataPoint>) {
            if (dataPoints.isEmpty()) return

            // 回调线程取决于挂 listener 的线程；这里只做纯读，处理统一回主线程
            var temp: Float? = null
            var status: Int? = null
            var rawSeen: Float? = null
            for (dp in dataPoints) {
                val st = runCatching {
                    dp.getValue(ValueKey.SkinTemperatureSet.STATUS)
                }.getOrNull()
                if (st != null) status = st

                val raw = runCatching {
                    dp.getValue(ValueKey.SkinTemperatureSet.OBJECT_TEMPERATURE)
                }.getOrNull() ?: continue
                rawSeen = raw
                val v = normalize(raw)
                if (v != null) temp = v
            }
            lastStatus = status
            if (rawSeen != null) lastRaw = rawSeen

            val celsius = temp
            val st = status
            main.post {
                if (celsius != null) {
                    finishCycle(celsius, st, "")
                } else {
                    // 有的固件先回一帧 STATUS、再回一帧温度，给 3 秒宽限再判失败
                    publishDiag("收到无效帧（STATUS=${st ?: "null"}, raw=${lastRaw ?: "null"}）")
                    main.removeCallbacks(invalidGrace)
                    main.postDelayed(invalidGrace, INVALID_GRACE_MS)
                }
            }
        }

        override fun onFlushCompleted() = Unit

        override fun onError(error: HealthTracker.TrackerError?) {
            when (error) {
                HealthTracker.TrackerError.SDK_POLICY_ERROR -> main.post {
                    stopLoop()
                    detachTracker()
                    _streaming.value = false
                    _link.value = LinkState.Failed(FailureKind.PolicyNotGranted, "SDK_POLICY_ERROR")
                    publishDiag("SDK_POLICY_ERROR：未开开发者模式")
                }
                HealthTracker.TrackerError.PERMISSION_ERROR -> main.post {
                    stopLoop()
                    detachTracker()
                    _streaming.value = false
                    _link.value = LinkState.Failed(FailureKind.PermissionDenied, "PERMISSION_ERROR")
                    publishDiag("PERMISSION_ERROR：缺 BODY_SENSORS")
                }
                else -> main.post { publishDiag("onError: ${error?.name ?: "unknown"}") }
            }
        }
    }

    /**
     * 把原始值归一成摄氏度。
     *
     * 三星文档只写 `OBJECT_TEMPERATURE` 是 Float，没写单位。真机上拿到的是摄氏度，
     * 但不同固件版本历史上出现过开尔文和毫度两种偏差，这里按数值范围兜一层，
     * 避免界面上出现 306.2℃ 这种明显荒谬的读数。
     */
    private fun normalize(raw: Float): Float? {
        if (raw.isNaN() || raw.isInfinite()) return null
        val celsius = when {
            raw <= 0f -> return null              // 未就绪时常给 0 / -1
            raw > 200f -> raw - 273.15f           // 开尔文
            raw > 60f -> raw / 10f                // 毫度
            else -> raw
        }
        // 手腕皮温合理区间；超出说明传感器还没稳定，丢掉这一帧
        if (celsius < 20f || celsius > 45f) return null
        return celsius
    }

    // ---------------------------------------------------------------- 诊断

    private fun publishDiag(text: String) {
        note = text
        _diag.value = Diag(
            trackerType = trackerType?.name ?: "—",
            supported = _diag.value.supported,
            cycles = cycles,
            okCount = okCount,
            failStreak = failStreak,
            lastStatus = lastStatus,
            lastRaw = lastRaw,
            measuringSince = if (measuring) _diag.value.measuringSince
                ?: System.currentTimeMillis() else null,
            note = text
        )
    }
}
