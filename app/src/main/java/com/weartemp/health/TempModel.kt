package com.weartemp.health

import kotlinx.coroutines.flow.StateFlow

/** 一次皮温采样。 */
data class Sample(val celsius: Float, val atMillis: Long)

/** 读数所在的区间，只用于配色，不构成任何医学判断。 */
enum class Level { Unknown, Cold, Normal, Warm, Hot }

fun levelOf(celsius: Float?): Level = when {
    celsius == null -> Level.Unknown
    celsius < 30f -> Level.Cold
    celsius < 34f -> Level.Normal
    celsius < 36f -> Level.Warm
    else -> Level.Hot
}

/** 与 Health Platform 的连接状态。 */
sealed interface LinkState {
    data object Idle : LinkState
    data object Connecting : LinkState
    data object Ready : LinkState
    data class Failed(val kind: FailureKind, val detail: String) : LinkState
}

/**
 * 失败原因分类。
 *
 * 这里刻意把「没开开发者模式」和「机型不支持」分开，因为这两种情况的
 * 处理动作完全不同：前者去设置里点十下就能解决，后者换表也没用。
 */
enum class FailureKind {
    /** 手表上没有 Health Platform / Health Sensor Service */
    NoHealthPlatform,

    /** SDK_POLICY_ERROR：包名未注册，且未开启 Health Platform 开发者模式 */
    PolicyNotGranted,

    /** PERMISSION_ERROR：没有授予「身体传感器」运行时权限 */
    PermissionDenied,

    /** OLD_PLATFORM_VERSION：Health Platform 版本低于 SDK 要求 */
    OldPlatform,

    /** 该机型/系统不提供皮温 tracker */
    Unsupported,

    /** 服务连接中断 */
    Disconnected,

    Unknown;

    val title: String
        get() = when (this) {
            NoHealthPlatform -> "缺少健康服务"
            PolicyNotGranted -> "需要开发者模式"
            PermissionDenied -> "缺少传感器权限"
            OldPlatform -> "健康服务版本过低"
            Unsupported -> "本机不支持皮温"
            Disconnected -> "连接已断开"
            Unknown -> "连接失败"
        }

    val hint: String
        get() = when (this) {
            NoHealthPlatform ->
                "手表上没有 Health Platform。请到 Galaxy Store 更新「Samsung Health」后重试。"
            PolicyNotGranted ->
                "点「打开设置」\n应用名连点 10 次\n打开 Developer mode 后重试"
            OldPlatform ->
                "Health Platform 版本低于 SDK 要求。到 Galaxy Store 更新 Samsung Health。"
            PermissionDenied ->
                "点「打开设置」，允许「身体传感器」，\n然后回来重试。"
            Unsupported ->
                "这台设备没有开放皮肤温度 tracker。Galaxy Watch5 及之后的机型才支持。"
            Disconnected ->
                "健康服务连接被系统回收，点下方按钮重连。"
            Unknown ->
                "未能连接到健康服务，点下方按钮重试。"
        }
}

/**
 * 运行诊断。
 *
 * 皮温这条链路静默失败的地方太多：tracker 拿到了但不出数、出了数但 STATUS 是失败、
 * 出了数但值是 0。用户只看到「等待采样」时，这些区别必须能被看见，
 * 所以把内部状态直接摆到界面上（长按标题切换）。
 */
data class Diag(
    /** 当前使用的 tracker 类型名 */
    val trackerType: String = "—",
    /** capability 里所有皮温相关类型 */
    val supported: String = "—",
    /** 已发起的测量轮数 */
    val cycles: Int = 0,
    /** 成功出数的轮数 */
    val okCount: Int = 0,
    /** 连续失败轮数 */
    val failStreak: Int = 0,
    /** 最近一帧的 STATUS 原始值 */
    val lastStatus: Int? = null,
    /** 最近一帧的 OBJECT_TEMPERATURE 原始值 */
    val lastRaw: Float? = null,
    /** 本轮测量开始时间，null 表示空闲 */
    val measuringSince: Long? = null,
    /** 一句话说明当前卡在哪 */
    val note: String = ""
)

/** 皮温数据源。真实实现见 [SamsungSkinTempSource]。 */
interface SkinTempSource {
    val link: StateFlow<LinkState>

    /** 最近的采样，按时间升序。 */
    val samples: StateFlow<List<Sample>>

    /** 是否正在持续采样。 */
    val streaming: StateFlow<Boolean>

    /** 运行诊断，见 [Diag]。 */
    val diag: StateFlow<Diag>

    /** 开始（或恢复）持续采样。 */
    fun start()

    /** 暂停采样，释放传感器。 */
    fun stop()

    /** 断开与健康服务的连接，页面销毁时调用。 */
    fun release()
}
