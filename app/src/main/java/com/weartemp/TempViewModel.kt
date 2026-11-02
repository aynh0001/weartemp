package com.weartemp

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.weartemp.health.Diag
import com.weartemp.health.LinkState
import com.weartemp.health.Sample
import com.weartemp.health.SkinTempSource
import com.weartemp.health.SkinTempSourceFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TempViewModel(app: Application) : AndroidViewModel(app) {

    private val source: SkinTempSource = SkinTempSourceFactory.create(app)

    val link: StateFlow<LinkState> = source.link

    val streaming: StateFlow<Boolean> = source.streaming

    val diag: StateFlow<Diag> = source.diag

    /** 最近一段时间的采样，用于算波动范围。 */
    private val _history = MutableStateFlow<List<Sample>>(emptyList())
    val history: StateFlow<List<Sample>> = _history.asStateFlow()

    val current: StateFlow<Float?> = source.samples
        .map { it.lastOrNull()?.celsius }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // 历史窗口只保留 2 分钟：手腕皮温在几分钟内是连续的，
        // 拉太长会把「刚戴上时偏凉」的低值混进来，波动范围失去意义。
        viewModelScope.launch {
            source.samples.collect { list ->
                val cutoff = System.currentTimeMillis() - 120_000L
                _history.value = list.filter { it.atMillis >= cutoff }
            }
        }
    }

    fun resume() {
        source.start()
    }

    fun pause() {
        source.stop()
    }

    fun toggleStreaming() {
        if (streaming.value) source.stop() else source.start()
    }

    fun retry() {
        source.release()
        source.start()
    }

    override fun onCleared() {
        source.release()
        super.onCleared()
    }
}
