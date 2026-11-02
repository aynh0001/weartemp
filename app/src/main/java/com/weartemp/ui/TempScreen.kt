package com.weartemp.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weartemp.health.Diag
import com.weartemp.health.FailureKind
import com.weartemp.health.LinkState
import com.weartemp.health.Level
import com.weartemp.health.levelOf
import com.weartemp.ui.theme.Palette
import com.weartemp.ui.theme.Type
import java.util.Locale

/**
 * 单屏界面。
 *
 * 圆形安全区按 235dp 直径算：中心 y=0 处弦宽 235dp，越靠上下越窄。
 * 三块内容分别落在 165 / 227 / 165dp 弦宽的位置上，
 * 所以标题行和按钮行都要比数字行收得更紧，否则会被圆弧切掉。
 */
@Composable
fun TempScreen(
    link: LinkState,
    current: Float?,
    low: Float?,
    high: Float?,
    ageText: String?,
    streaming: Boolean,
    diag: Diag,
    now: Long,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var showDiag by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(false) }

    when {
        showDiag -> {
            DiagOverlay(diag = diag, onDismiss = { showDiag = false })
            return
        }
        showGuide -> {
            WatchGuideOverlay(onDismiss = { showGuide = false })
            return
        }
        showMenu -> {
            ActionMenu(
                onGuide = { showMenu = false; showGuide = true },
                onDiag = { showMenu = false; showDiag = true },
                onDismiss = { showMenu = false }
            )
            return
        }
    }

    val level = levelOf(current)
    val accent = colorOf(level)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.Bg),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ── 标题行（长按出菜单：加到表盘 / 运行诊断）──
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onLongPress = { showMenu = true })
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                BasicText(text = "皮肤温度", style = Type.Title)
                Spacer(Modifier.width(6.dp))
                StatusDot(link = link, streaming = streaming)
            }

            Spacer(Modifier.height(4.dp))

            // ── 主读数 ──────────────────────────────
            if (link is LinkState.Failed) {
                FailedBlock(link = link, onRetry = onRetry, onOpenSettings = onOpenSettings)
            } else {
                ReadingBlock(current = current, accent = accent)
                Spacer(Modifier.height(2.dp))
                BasicText(
                    text = subtitle(link, current, low, high, ageText, diag, now),
                    style = Type.Caption.copy(color = Palette.TextSub),
                    maxLines = 1
                )
                if (current == null) {
                    Spacer(Modifier.height(2.dp))
                    BasicText(
                        text = diag.note.ifEmpty { "…" },
                        style = Type.Caption.copy(
                            color = Palette.TextSub.copy(alpha = 0.75f),
                            fontSize = 9.sp,
                            lineHeight = 11.sp
                        ),
                        maxLines = 1
                    )
                } else {
                    // 有读数时这行留空但占位，否则切换瞬间整块内容会上下跳
                    Spacer(Modifier.height(13.dp))
                }
                Spacer(Modifier.height(10.dp))
                PillButton(
                    text = if (streaming) "暂停" else "继续测量",
                    accent = accent,
                    enabled = link is LinkState.Ready,
                    onClick = onToggle
                )
            }
        }
    }
}

/** 长按标题后的两选项。放在这里是因为圆形屏上塞不下第三个按钮。 */
@Composable
private fun ActionMenu(onGuide: () -> Unit, onDiag: () -> Unit, onDismiss: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 40.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MenuRow("加到表盘", Palette.TextMain, onGuide)
            MenuRow("运行诊断", Palette.TextSub, onDiag)
        }
    }
}

@Composable
private fun MenuRow(text: String, color: Color, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Palette.Card)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        BasicText(text = text, style = Type.Button.copy(color = color))
    }
}

/**
 * 「怎么把皮温放到表盘上」。
 *
 * Wear OS 没有能直接跳到「选择复杂功能」的公开 Intent（那是长按表盘的
 * 系统手势，第三方无法唤起），所以只能把步骤写清楚。列表里显示的名字
 * 来自 manifest 里 com.weartemp.complication.TempComplicationService 的 label。
 */
@Composable
private fun WatchGuideOverlay(onDismiss: () -> Unit) {
    val steps = listOf(
        "1  长按表盘，点「编辑」",
        "2  点一个空位，选「复杂功能」",
        "3  在列表里找「皮温」"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 34.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.Start) {
            BasicText(
                text = "加到表盘",
                style = Type.Caption.copy(
                    color = Palette.TextMain,
                    fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                )
            )
            Spacer(Modifier.height(8.dp))
            steps.forEach { s ->
                BasicText(
                    text = s,
                    style = Type.Caption.copy(fontSize = 10.sp, lineHeight = 13.sp, color = Palette.TextMain),
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            BasicText(
                text = "数字来自最近一次测量，超过 30 分钟未更新会显示 --°，点表盘可重测。",
                style = Type.Caption.copy(fontSize = 9.sp, lineHeight = 12.sp, color = Palette.TextSub),
                maxLines = 4
            )
            Spacer(Modifier.height(10.dp))
            PillButton(text = "知道了", accent = Palette.Cold, enabled = true, width = 96.dp, onClick = onDismiss)
        }
    }
}

/** 长按标题弹出的诊断页：把 SDK 内部状态原样摊开，方便判断卡在哪一环。 */
@Composable
private fun DiagOverlay(diag: Diag, onDismiss: () -> Unit) {
    val rows = buildList {
        add("类型 ${shortType(diag.trackerType)}")
        add("轮次 ${diag.cycles} · 成功 ${diag.okCount}")
        add("连败 ${diag.failStreak}")
        add("STATUS ${diag.lastStatus ?: "—"}")
        add("RAW ${diag.lastRaw?.let { String.format(Locale.US, "%.3f", it) } ?: "—"}")
        add("支持 ${diag.supported}")
        if (diag.note.isNotEmpty()) add(diag.note)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Palette.Bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            rows.forEachIndexed { i, text ->
                BasicText(
                    text = text,
                    style = Type.Caption.copy(
                        color = if (i == 0) Palette.TextMain else Palette.TextSub,
                        fontSize = 9.sp,
                        lineHeight = 11.sp
                    ),
                    maxLines = 2
                )
            }
        }
    }
}

private fun shortType(name: String): String = when {
    name.contains("ON_DEMAND") -> "ONDEMAND"
    name.contains("CONTINUOUS") -> "CONT"
    else -> name
}

@Composable
private fun ReadingBlock(current: Float?, accent: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        BasicText(
            text = current?.let { String.format(Locale.US, "%.1f", it) } ?: "--.-",
            style = Type.Reading.copy(color = if (current == null) Palette.TextSub else Palette.TextMain)
        )
        Spacer(Modifier.width(2.dp))
        Box(modifier = Modifier.padding(bottom = 12.dp)) {
            BasicText(text = "℃", style = Type.Unit.copy(color = accent))
        }
    }
}

@Composable
private fun FailedBlock(
    link: LinkState.Failed,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit
) {
    // 这两种失败都能靠「改一个系统设置」解决，所以给一个直达入口；
    // 其余的（机型不支持、服务缺失）跳过去也没用，只留重试。
    val fixable = link.kind == FailureKind.PolicyNotGranted ||
        link.kind == FailureKind.PermissionDenied

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = link.kind.title,
            style = Type.Caption.copy(
                color = Palette.Hot,
                fontSize = 15.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                textAlign = TextAlign.Center
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(5.dp))
        BasicText(
            text = link.kind.hint,
            style = Type.Caption.copy(
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                textAlign = TextAlign.Center
            ),
            modifier = Modifier.fillMaxWidth(),
            maxLines = 4
        )
        Spacer(Modifier.height(8.dp))
        if (fixable) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(
                    text = "打开设置",
                    accent = Palette.Cold,
                    enabled = true,
                    width = 86.dp,
                    onClick = onOpenSettings
                )
                PillButton(
                    text = "重试",
                    accent = Palette.Cold,
                    enabled = true,
                    width = 86.dp,
                    onClick = onRetry
                )
            }
        } else {
            PillButton(text = "重试", accent = Palette.Cold, enabled = true, onClick = onRetry)
        }
    }
}

@Composable
private fun StatusDot(link: LinkState, streaming: Boolean) {
    val color = when {
        link is LinkState.Failed -> Palette.Hot
        link is LinkState.Ready && streaming -> Palette.Normal
        link is LinkState.Ready -> Palette.Warm
        else -> Palette.Idle
    }
    Box(
        modifier = Modifier
            .size(6.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun PillButton(
    text: String,
    accent: Color,
    enabled: Boolean,
    width: Dp = 104.dp,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = tween(90),
        label = "press"
    )

    Box(
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .width(width)
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (enabled) Palette.Card else Palette.Card.copy(alpha = 0.45f))
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = text,
            style = Type.Button.copy(color = if (enabled) accent else Palette.TextSub)
        )
    }
}

private fun colorOf(level: Level): Color = when (level) {
    Level.Cold -> Palette.Cold
    Level.Normal -> Palette.Normal
    Level.Warm -> Palette.Warm
    Level.Hot -> Palette.Hot
    Level.Unknown -> Palette.Idle
}

/**
 * 主读数下面那行。
 *
 * 原来在「还没出数」时固定显示「等待采样…」，看起来像卡死；
 * 现在把「第几次测量、已经等了多久」露出来，用户能判断是在干活还是真挂了。
 */
private fun subtitle(
    link: LinkState,
    current: Float?,
    low: Float?,
    high: Float?,
    ageText: String?,
    diag: Diag,
    now: Long
): String = when {
    link is LinkState.Connecting -> "正在连接健康服务…"
    current != null && low != null && high != null && ageText != null ->
        String.format(Locale.US, "%.0f–%.0f℃ · %s", low, high, ageText)
    current != null && low != null && high != null ->
        String.format(Locale.US, "%.0f–%.0f℃", low, high)
    diag.measuringSince != null -> {
        val sec = ((now - diag.measuringSince) / 1000).coerceIn(0, 999)
        "测量中 ${sec}s"
    }
    else -> "准备测量…"
}
