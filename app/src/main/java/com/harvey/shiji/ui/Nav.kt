package com.harvey.shiji.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Tab(val label: String) {
    HOME("首页"), RECORDS("明细"), STATS("统计"), ASSETS("资产")
}

enum class Glyph { HOME, LIST, CHART, WALLET, PLUS, CHECK, CLOSE, AI, BACK }

@Composable
fun NavGlyph(glyph: Glyph, tint: Color, size: Dp = 21.dp, stroke: Dp = 1.7.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        fun x(f: Float) = w * f / 24f
        val sw = stroke.toPx()
        val strokeStyle = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            Glyph.HOME -> {
                val roof = Path().apply {
                    moveTo(x(3.6f), x(10.4f)); lineTo(x(12f), x(3.6f)); lineTo(x(20.4f), x(10.4f))
                }
                drawPath(roof, tint, style = strokeStyle)
                val body = Path().apply {
                    moveTo(x(5.8f), x(9.6f)); lineTo(x(5.8f), x(19.6f))
                    lineTo(x(18.2f), x(19.6f)); lineTo(x(18.2f), x(9.6f))
                }
                drawPath(body, tint, style = strokeStyle)
                val door = Path().apply {
                    moveTo(x(10.2f), x(19.6f)); lineTo(x(10.2f), x(15.2f))
                    lineTo(x(13.8f), x(15.2f)); lineTo(x(13.8f), x(19.6f))
                }
                drawPath(door, tint, style = strokeStyle)
            }
            Glyph.LIST -> {
                for (i in 0..2) {
                    val y = x(6.2f + i * 5.8f)
                    drawLine(tint, Offset(x(8.6f), y), Offset(x(20f), y), sw, StrokeCap.Round)
                    drawCircle(tint, radius = sw * 0.75f, center = Offset(x(4.6f), y))
                }
            }
            Glyph.CHART -> {
                val heights = listOf(14.5f, 8.4f, 11.6f)
                heights.forEachIndexed { i, top ->
                    drawLine(
                        tint,
                        Offset(x(5.4f + i * 6.4f), x(19.6f)),
                        Offset(x(5.4f + i * 6.4f), x(top)),
                        sw, StrokeCap.Round
                    )
                }
            }
            Glyph.WALLET -> {
                drawRoundRect(
                    tint, topLeft = Offset(x(3.4f), x(6.4f)),
                    size = Size(x(17.2f), x(12.4f)),
                    cornerRadius = CornerRadius(x(3.4f), x(3.4f)),
                    style = strokeStyle
                )
                drawCircle(tint, radius = x(1.35f), center = Offset(x(16.4f), x(12.6f)))
            }
            Glyph.PLUS -> {
                drawLine(tint, Offset(x(12f), x(5.6f)), Offset(x(12f), x(18.4f)), sw, StrokeCap.Round)
                drawLine(tint, Offset(x(5.6f), x(12f)), Offset(x(18.4f), x(12f)), sw, StrokeCap.Round)
            }
            Glyph.CHECK -> {
                val p = Path().apply {
                    moveTo(x(5.2f), x(12.4f)); lineTo(x(9.8f), x(17f)); lineTo(x(18.8f), x(7f))
                }
                drawPath(p, tint, style = strokeStyle)
            }
            Glyph.CLOSE -> {
                drawLine(tint, Offset(x(6.4f), x(6.4f)), Offset(x(17.6f), x(17.6f)), sw, StrokeCap.Round)
                drawLine(tint, Offset(x(17.6f), x(6.4f)), Offset(x(6.4f), x(17.6f)), sw, StrokeCap.Round)
            }
            Glyph.AI -> {
                val p = Path().apply {
                    moveTo(x(7f), x(19f)); lineTo(x(12f), x(5f)); lineTo(x(17f), x(19f))
                }
                drawPath(p, tint, style = strokeStyle)
                drawLine(tint, Offset(x(9f), x(14.4f)), Offset(x(15f), x(14.4f)), sw, StrokeCap.Round)
            }
            Glyph.BACK -> {
                drawLine(tint, Offset(x(20f), x(12f)), Offset(x(5.4f), x(12f)), sw, StrokeCap.Round)
                val head = Path().apply {
                    moveTo(x(11.4f), x(5.6f)); lineTo(x(5f), x(12f)); lineTo(x(11.4f), x(18.4f))
                }
                drawPath(head, tint, style = strokeStyle)
            }
        }
    }
}

@Composable
fun LedgerBottomBar(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .shadow(14.dp, RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = Shiji.colors.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, Shiji.colors.line)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                BottomItem(Tab.HOME, selected, onSelect, Modifier.weight(1f))
                BottomItem(Tab.RECORDS, selected, onSelect, Modifier.weight(1f))
                Box(Modifier.width(60.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(52.dp)
                            .shadow(12.dp, CircleShape)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(Shiji.colors.brand2, Shiji.colors.brand)
                                )
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onAdd() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Add, "记一笔", tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                BottomItem(Tab.STATS, selected, onSelect, Modifier.weight(1f))
                BottomItem(Tab.ASSETS, selected, onSelect, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BottomItem(tab: Tab, selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    val active = tab == selected
    val tint = if (active) Shiji.colors.brand else Shiji.colors.ink3
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onSelect(tab) }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val glyph = when (tab) {
            Tab.HOME -> Glyph.HOME
            Tab.RECORDS -> Glyph.LIST
            Tab.STATS -> Glyph.CHART
            Tab.ASSETS -> Glyph.WALLET
        }
        NavGlyph(glyph, tint, size = 21.dp, stroke = if (active) 1.9.dp else 1.6.dp)
        Spacer(Modifier.height(3.dp))
        Text(
            tab.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = tint,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
