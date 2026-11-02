package com.weartemp.health

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 数据源工厂。
 *
 * 正常路径返回 [SamsungSkinTempSource]。只有在 SDK 类根本加载不到
 * （aar 没打进包）时才返回 [UnavailableSource]。
 *
 * 这里刻意**不做**假数据兜底：屏幕上出现一个漂亮的 33.2℃ 却来自
 * 正弦函数，比直接报错危险得多 —— 用户会当真。
 */
object SkinTempSourceFactory {
    fun create(context: Context): SkinTempSource {
        return try {
            SamsungSkinTempSource(context)
        } catch (t: Throwable) {
            if (t is NoClassDefFoundError || t is ExceptionInInitializerError) {
                UnavailableSource()
            } else {
                throw t
            }
        }
    }
}

/** SDK 缺失时的占位实现：只报错，不产生任何读数。 */
private class UnavailableSource : SkinTempSource {
    private val _link = MutableStateFlow<LinkState>(
        LinkState.Failed(FailureKind.NoHealthPlatform, "Health Sensor SDK 未加载")
    )
    override val link: StateFlow<LinkState> = _link.asStateFlow()

    private val _samples = MutableStateFlow<List<Sample>>(emptyList())
    override val samples: StateFlow<List<Sample>> = _samples.asStateFlow()

    private val _streaming = MutableStateFlow(false)
    override val streaming: StateFlow<Boolean> = _streaming.asStateFlow()

    private val _diag = MutableStateFlow(Diag(note = "SDK 未加载"))
    override val diag: StateFlow<Diag> = _diag.asStateFlow()

    override fun start() = Unit
    override fun stop() = Unit
    override fun release() = Unit
}
