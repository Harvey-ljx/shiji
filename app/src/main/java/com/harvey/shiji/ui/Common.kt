package com.harvey.shiji.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.harvey.shiji.data.Cat
import com.harvey.shiji.data.Channel
import com.harvey.shiji.data.Cats
import com.harvey.shiji.data.DayAgg
import com.harvey.shiji.data.Fmt
import com.harvey.shiji.data.Source

// ------------------------------------------------------------------ 基础容器

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    color: Color = Shiji.colors.surface,
    radius: Dp = 22.dp,
    padding: Dp = 16.dp,
    bordered: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius)
    val base = if (onClick != null) {
        modifier.clip(shape).clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) { onClick() }
    } else modifier
    Surface(
        modifier = base.fillMaxWidth(),
        shape = shape,
        color = color,
        border = if (bordered) BorderStroke(1.dp, Shiji.colors.line) else null
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

@Composable
fun SectionTitle(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = Shiji.colors.ink,
            modifier = Modifier.weight(1f)
        )
        if (action != null) {
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = Shiji.colors.ink3,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = onAction != null) { onAction?.invoke() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

// ------------------------------------------------------------------ 文本

@Composable
fun AmountText(
    cents: Long,
    style: TextStyle = MaterialTheme.typography.titleLarge,
    color: Color = Shiji.colors.ink,
    prefix: String = "",
    showSymbol: Boolean = true
) {
    Text(
        text = prefix + Fmt.money(cents, symbol = showSymbol),
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color,
        maxLines = 1
    )
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, maxLines: Int = 1) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = Shiji.colors.ink3,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

// ------------------------------------------------------------------ 徽标

@Composable
fun CatBadge(cat: Cat, size: Dp = 42.dp, radius: Dp = 14.dp, alpha: Float = 0.13f) {
    val c = Color(cat.color)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(c.copy(alpha = if (Shiji.colors.isDark) 0.22f else alpha)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            cat.glyph,
            style = TextStyle(
                fontSize = (size.value * 0.36f).sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = if (Shiji.colors.isDark) c.lighten(0.25f) else c.darken(0.12f)
        )
    }
}

@Composable
fun ChannelChip(channel: Channel, compact: Boolean = false) {
    val c = Color(channel.color)
    Row(
        Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(c.copy(alpha = if (Shiji.colors.isDark) 0.2f else 0.1f))
            .padding(horizontal = if (compact) 5.dp else 7.dp, vertical = if (compact) 1.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            channel.glyph,
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
            color = if (Shiji.colors.isDark) c.lighten(0.3f) else c.darken(0.05f)
        )
        if (!compact) {
            Spacer(Modifier.width(3.dp))
            Text(
                channel.label,
                style = TextStyle(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                color = if (Shiji.colors.isDark) c.lighten(0.3f) else c.darken(0.05f)
            )
        }
    }
}

@Composable
fun Tag(text: String, color: Color, filled: Boolean = false) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .then(if (filled) Modifier.background(color) else Modifier.background(color.copy(alpha = 0.12f)))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            style = TextStyle(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
            color = if (filled) Color.White else color
        )
    }
}

@Composable
fun SourceTag(source: Source) {
    Row(
        Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Shiji.colors.surfaceAlt)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "${source.glyph}·${source.label}",
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Medium),
            color = Shiji.colors.ink3
        )
    }
}

// ------------------------------------------------------------------ 选择控件

@Composable
fun FilterPill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) Shiji.colors.ink else Color.Transparent
    val fg = if (selected) Shiji.colors.bg else Shiji.colors.ink2
    Box(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .then(
                if (selected) Modifier else Modifier.border(1.dp, Shiji.colors.line, RoundedCornerShape(20.dp))
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 13.dp, vertical = 6.dp)
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

@Composable
fun Segmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Shiji.colors.surfaceAlt)
            .border(1.dp, Shiji.colors.line, RoundedCornerShape(14.dp))
            .padding(3.dp)
    ) {
        options.forEachIndexed { i, s ->
            val sel = i == selectedIndex
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (sel) Shiji.colors.surface else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(i) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    s,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (sel) Shiji.colors.ink else Shiji.colors.ink3,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
}

// ------------------------------------------------------------------ 顶部栏

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "返回",
                    tint = Shiji.colors.ink,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(6.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Shiji.colors.ink)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Shiji.colors.ink3
                )
            }
        }
        actions()
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    tint: Color = Shiji.colors.ink,
    background: Color = Shiji.colors.surface,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, Shiji.colors.line, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

// ------------------------------------------------------------------ 图表

@Composable
fun DonutChart(
    slices: List<Pair<Color, Float>>,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 22.dp,
    center: @Composable () -> Unit = {}
) {
    val progress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(680),
        label = "donut"
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().height(196.dp)) {
            val stroke = strokeWidth.toPx()
            val diameter = minOf(size.width, size.height) - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val s = Size(diameter, diameter)
            val total = slices.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)
            var start = -90f
            if (slices.isEmpty()) {
                drawArc(
                    color = Color(0xFF000000).copy(alpha = 0.06f),
                    startAngle = 0f, sweepAngle = 360f, useCenter = false,
                    topLeft = topLeft, size = s, style = Stroke(stroke, cap = StrokeCap.Butt)
                )
            }
            slices.forEach { (color, value) ->
                val sweep = (value / total) * 360f * progress
                val gap = if (slices.size > 1) 1.6f else 0f
                if (sweep > gap) {
                    drawArc(
                        color = color,
                        startAngle = start + gap / 2,
                        sweepAngle = sweep - gap,
                        useCenter = false,
                        topLeft = topLeft,
                        size = s,
                        style = Stroke(stroke, cap = StrokeCap.Butt)
                    )
                }
                start += sweep
            }
        }
        center()
    }
}

@Composable
fun DailyBarChart(
    days: List<DayAgg>,
    monthStart: Long,
    dayCount: Int,
    modifier: Modifier = Modifier,
    highlightDay: Int = -1
) {
    val max = (days.maxOfOrNull { it.cents } ?: 1L).coerceAtLeast(1L)
    val anim by animateFloatAsState(1f, tween(700), label = "bars")
    val lineColor = Shiji.colors.line
    val brand = Shiji.colors.brand
    val gold = Shiji.colors.gold
    Box(modifier) {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val barSpace = size.width / dayCount
            val barW = (barSpace * 0.44f).coerceAtLeast(2f)
            val h = size.height - 6.dp.toPx()
            // baseline
            drawLine(
                color = lineColor, start = Offset(0f, h), end = Offset(size.width, h),
                strokeWidth = 1.dp.toPx()
            )
            val map = days.associateBy { Fmt.date(it.dayStart).dayOfMonth }
            for (i in 1..dayCount) {
                val v = map[i]?.cents ?: 0L
                val ratio = (v.toFloat() / max).coerceIn(0f, 1f) * anim
                val bh = (h - 4.dp.toPx()) * ratio
                val x = (i - 1) * barSpace + (barSpace - barW) / 2
                val isHi = i == highlightDay
                if (bh > 0.5f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            listOf(if (isHi) gold else brand, (if (isHi) gold else brand).copy(alpha = 0.55f))
                        ),
                        topLeft = Offset(x, h - bh),
                        size = Size(barW, bh),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2, barW / 2)
                    )
                } else {
                    drawRoundRect(
                        color = lineColor,
                        topLeft = Offset(x, h - 2.dp.toPx()),
                        size = Size(barW, 2.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(1f, 1f)
                    )
                }
            }
        }
    }
}

@Composable
fun ProgressBar(ratio: Float, color: Color, track: Color, height: Dp = 6.dp) {
    val anim by animateFloatAsState(ratio.coerceIn(0f, 1f), tween(600), label = "pb")
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(track)
    ) {
        Box(
            Modifier
                .fillMaxWidth(anim)
                .height(height)
                .clip(RoundedCornerShape(height / 2))
                .background(color)
        )
    }
}

@Composable
fun MiniProgressRing(ratio: Float, color: Color, size: Dp = 54.dp, stroke: Dp = 5.dp) {
    val anim by animateFloatAsState(ratio.coerceIn(0f, 1f), tween(700), label = "ring")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = stroke.toPx()
            drawArc(
                color = Color(0xFF000000).copy(alpha = 0.07f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                style = Stroke(sw, cap = StrokeCap.Round),
                topLeft = Offset(sw / 2, sw / 2),
                size = Size(this.size.width - sw, this.size.height - sw)
            )
            drawArc(
                color = color, startAngle = -90f, sweepAngle = 360f * anim, useCenter = false,
                style = Stroke(sw, cap = StrokeCap.Round),
                topLeft = Offset(sw / 2, sw / 2),
                size = Size(this.size.width - sw, this.size.height - sw)
            )
        }
    }
}

// ------------------------------------------------------------------ 空状态

@Composable
fun EmptyBox(title: String, hint: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Shiji.colors.surfaceAlt),
            contentAlignment = Alignment.Center
        ) {
            Text("空", style = MaterialTheme.typography.labelMedium, color = Shiji.colors.ink3)
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = Shiji.colors.ink2)
        Spacer(Modifier.height(4.dp))
        Text(
            hint, style = MaterialTheme.typography.bodySmall, color = Shiji.colors.ink3,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 32.dp)
        )
    }
}

// ------------------------------------------------------------------ 颜色工具

fun Color.darken(f: Float): Color = Color(
    red = red * (1 - f), green = green * (1 - f), blue = blue * (1 - f), alpha = alpha
)

fun Color.lighten(f: Float): Color = Color(
    red = red + (1 - red) * f, green = green + (1 - green) * f, blue = blue + (1 - blue) * f, alpha = alpha
)

fun catColor(key: String): Color = Color(Cats.byKey(key).color)

@Composable
fun DividerLine(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(start = inset)
            .height(1.dp)
            .background(Shiji.colors.line)
    )
}

@Composable
fun HSpacer(w: Dp) = Spacer(Modifier.width(w))

@Composable
fun VSpacer(h: Dp) = Spacer(Modifier.height(h))

/** 首页/统计用的横向占比条 */
@Composable
fun RatioBar(ratio: Float, color: Color, height: Dp = 5.dp) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(Shiji.colors.surfaceAlt)
    ) {
        Box(
            Modifier
                .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                .height(height)
                .clip(RoundedCornerShape(height / 2))
                .background(color)
        )
    }
}

@Composable
fun PathSpark(points: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        if (points.size < 2) return@Canvas
        val max = points.maxOrNull() ?: 1f
        val min = points.minOrNull() ?: 0f
        val range = (max - min).coerceAtLeast(0.0001f)
        val stepX = size.width / (points.size - 1)
        val path = Path()
        points.forEachIndexed { i, v ->
            val x = i * stepX
            val y = size.height - ((v - min) / range) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun SurfaceBlock(color: Color = Shiji.colors.surface, content: @Composable () -> Unit) {
    Surface(color = color, modifier = Modifier.fillMaxWidth()) { content() }
}

@Composable
fun IconTextRow(text: String, color: Color = LocalContentColor.current) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}
