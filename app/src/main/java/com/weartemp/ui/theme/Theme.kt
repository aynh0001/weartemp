package com.weartemp.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 配色。
 *
 * 屏幕是 1.47" 480×480 Super AMOLED（SM-R940，density≈2.04 → 约 235dp 可视宽），
 * 背景用纯黑，黑像素不发光，常亮显示时整屏几乎不耗电。
 */
object Palette {
    val Bg = Color(0xFF000000)
    val Card = Color(0xFF1C1C2A)
    val TextMain = Color(0xFFFFFFFF)
    val TextSub = Color(0xFF9EA9B5)
    val Track = Color(0xFF2C2C40)

    /** 偏凉 —— 手腕在空调房、冬天室外 */
    val Cold = Color(0xFF4FC3F7)

    /** 常见区间 30–34℃ */
    val Normal = Color(0xFF00C853)

    /** 偏高 34–36℃ */
    val Warm = Color(0xFFFFA726)

    /** 明显偏高，或传感器异常 */
    val Hot = Color(0xFFFF5252)

    val Idle = Color(0xFF6B7280)
}

object Type {
    /** 主温度读数，屏上最大的字 */
    val Reading = TextStyle(fontSize = 58.sp, fontWeight = FontWeight.Light, color = Palette.TextMain)

    /** 摄氏度单位 */
    val Unit = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Light, color = Palette.TextSub)

    /** 页面标题 */
    val Title = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Palette.TextSub)

    /** 波动范围 / 时间戳 */
    val Caption = TextStyle(fontSize = 11.5.sp, color = Palette.TextSub)

    /** 按钮文字 */
    val Button = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Palette.TextMain)
}
