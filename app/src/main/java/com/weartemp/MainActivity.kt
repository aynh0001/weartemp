package com.weartemp

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weartemp.ui.TempScreen
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val vm: TempViewModel by viewModels()

    /**
     * BODY_SENSORS 是运行时权限，没授权时 SDK 只会给一个 PERMISSION_ERROR，
     * 界面上看不出是权限问题。这里主动申请，拒绝后仍可由界面上的「重试」再次拉起。
     */
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.retry()
    }

    /**
     * 跳到「Health Sensor Service（部分固件叫 Health Platform）」的设置页。
     *
     * 官方路径要在「设置 → 应用 → 往下滑」里翻，手表上一屏只放得下三行，
     * 翻起来非常容易漏。这里用三星导出的设置 Activity 的 action 直连；
     * 找不到就退到应用详情页，至少把包名对上，用户自己能点进去。
     */
    private fun openHealthSettings() {
        val candidates = listOf(
            Intent("com.samsung.android.service.health.intent.action.START_SETTINGS_ACTIVITY"),
            Intent().setComponent(
                ComponentName(
                    "com.samsung.android.service.health",
                    "com.samsung.android.service.health.wear.settings.home.SettingsMainActivity"
                )
            ),
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", "com.samsung.android.service.health", null)
            )
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { startActivity(intent); true }.getOrDefault(false)) return
        }
    }

    private fun ensureBodySensorPermission() {
        val ok = ContextCompat.checkSelfPermission(
            this, Manifest.permission.BODY_SENSORS
        ) == PackageManager.PERMISSION_GRANTED
        if (!ok) permissionLauncher.launch(Manifest.permission.BODY_SENSORS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ensureBodySensorPermission()

        setContent {
            val link by vm.link.collectAsStateWithLifecycle()
            val current by vm.current.collectAsStateWithLifecycle()
            val history by vm.history.collectAsStateWithLifecycle()
            val streaming by vm.streaming.collectAsStateWithLifecycle()
            val diag by vm.diag.collectAsStateWithLifecycle()

            // 时间戳每秒走一次；只有这一处随秒重组，读数本身不动
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) {
                    now = System.currentTimeMillis()
                    delay(1_000)
                }
            }

            // 把系统字体缩放钳在 0.9–1.1：手腕上 1.3 倍字号会让读数折行
            val base = LocalDensity.current
            val tight = remember(base) {
                Density(
                    density = base.density,
                    fontScale = base.fontScale.coerceIn(0.9f, 1.1f)
                )
            }

            CompositionLocalProvider(LocalDensity provides tight) {
                val last = history.lastOrNull()
                TempScreen(
                    link = link,
                    current = current,
                    low = history.minOfOrNull { it.celsius },
                    high = history.maxOfOrNull { it.celsius },
                    ageText = last?.let { agoText(now - it.atMillis) },
                    streaming = streaming,
                    diag = diag,
                    now = now,
                    onToggle = vm::toggleStreaming,
                    onRetry = vm::retry,
                    onOpenSettings = ::openHealthSettings
                )
            }
        }
    }

    // 只在前台开传感器：切走后立刻停，避免后台空转耗电
    override fun onStart() {
        super.onStart()
        vm.resume()
    }

    override fun onStop() {
        super.onStop()
        vm.pause()
    }
}

private fun agoText(ms: Long): String = when {
    ms < 3_000 -> "刚刚"
    ms < 60_000 -> "${ms / 1000} 秒前"
    ms < 3_600_000 -> "${ms / 60_000} 分钟前"
    else -> "很久未更新"
}
