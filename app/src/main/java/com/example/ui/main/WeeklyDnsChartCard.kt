package com.example.ui.main

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.DailyDnsStat
import com.example.data.DailyDnsStatsHelper
import com.example.ui.theme.CoralDanger
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
fun WeeklyDnsChartCard(
    dailyStats: List<DailyDnsStat>,
    modifier: Modifier = Modifier,
) {
    val stats = remember(dailyStats) {
        if (dailyStats.size == 7) dailyStats else DailyDnsStatsHelper.buildLast7Days("")
    }
    var selectedIndex by remember(stats.size) {
        mutableIntStateOf((stats.size - 1).coerceAtLeast(0))
    }
    LaunchedEffect(stats.size) {
        if (selectedIndex !in stats.indices) {
            selectedIndex = (stats.size - 1).coerceAtLeast(0)
        }
    }

    val totalWeekQueries = remember(stats) { stats.sumOf { it.totalQueries } }
    val blockedWeekQueries = remember(stats) { stats.sumOf { it.blockedQueries } }
    val filterRatePercent = remember(totalWeekQueries, blockedWeekQueries) {
        if (totalWeekQueries <= 0L) 0 else ((blockedWeekQueries.toDouble() / totalWeekQueries.toDouble()) * 100.0).roundToInt()
    }
    val selectedDay = stats.getOrElse(selectedIndex) { stats.last() }

    val rawMax = remember(stats) {
        stats.maxOfOrNull { maxOf(it.totalQueries, it.blockedQueries) } ?: 0L
    }
    val chartMax = remember(rawMax) {
        if (rawMax <= 0L) 10L else ((ceil(rawMax / 5.0) * 5.0).toLong()).coerceAtLeast(5L)
    }

    val usageColor = MaterialTheme.colorScheme.primary
    val blockedColor = CoralDanger
    val highlightColumnColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val axisLabelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()

    val animProgress by animateFloatAsState(
        targetValue = if (totalWeekQueries > 0L) 1f else 0.05f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dns_chart_growth",
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 600.dp)
            .testTag("weekly_dns_chart_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.BarChart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "نشاط DNS خلال الأسبوع الماضي",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "إجمالي الطلبات مقابل الطلبات المحجوبة (الأعداد فقط بدون أسماء المواقع)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3 Summary KPI Tiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WeeklyKpiTile(
                    label = "إجمالي الاستخدام",
                    value = totalWeekQueries.toString(),
                    accentColor = usageColor,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("weekly_dns_total_kpi"),
                )
                WeeklyKpiTile(
                    label = "محجوب بالـ DNS",
                    value = blockedWeekQueries.toString(),
                    accentColor = blockedColor,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("weekly_dns_blocked_kpi"),
                )
                WeeklyKpiTile(
                    label = "نسبة الحجب",
                    value = "$filterRatePercent%",
                    accentColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f),
                )
            }

            // Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChartLegendItem(color = usageColor, label = "إجمالي الطلبات (الاستخدام)")
                ChartLegendItem(color = blockedColor, label = "الطلبات المحجوبة")
            }

            // Native Jetpack Compose Canvas Grouped Bar Chart
            val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(186.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp)
                        .semantics {
                            contentDescription = "رسم بياني لإحصائيات استخدام وطلبات DNS المحجوبة خلال ٧ أيام"
                        }
                        .pointerInput(stats.size, isRtl) {
                            detectTapGestures { offset ->
                                val axisReservePx = 34.dp.toPx()
                                val plotWidth = (size.width - axisReservePx).coerceAtLeast(1f)
                                val count = stats.size.coerceAtLeast(1)
                                val slotWidth = plotWidth / count
                                val rawVisualIdx = (offset.x / slotWidth).toInt().coerceIn(0, count - 1)
                                val mappedIdx = if (isRtl) {
                                    (count - 1 - rawVisualIdx).coerceIn(0, count - 1)
                                } else {
                                    rawVisualIdx
                                }
                                selectedIndex = mappedIdx
                            }
                        },
                ) {
                    val axisReservePx = 34.dp.toPx()
                    val topPadPx = 8.dp.toPx()
                    val bottomPadPx = 6.dp.toPx()
                    val plotWidth = (size.width - axisReservePx).coerceAtLeast(1f)
                    val plotHeight = (size.height - topPadPx - bottomPadPx).coerceAtLeast(1f)
                    val baselineY = topPadPx + plotHeight

                    // Grid lines & Y-axis ticks (0, 50%, 100%)
                    val ticks = listOf(0L, chartMax / 2L, chartMax)
                    ticks.forEach { tickValue ->
                        val ratio = tickValue.toFloat() / chartMax.toFloat()
                        val y = baselineY - (ratio * plotHeight)
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(plotWidth, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = if (tickValue == 0L) null else PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
                        )
                        val measured = textMeasurer.measure(
                            text = tickValue.toString(),
                            style = TextStyle(color = axisLabelColor, fontSize = 10.sp),
                        )
                        drawText(
                            textLayoutResult = measured,
                            topLeft = Offset(
                                x = plotWidth + 4.dp.toPx(),
                                y = (y - measured.size.height / 2f).coerceIn(0f, size.height - measured.size.height),
                            ),
                        )
                    }

                    val count = stats.size.coerceAtLeast(1)
                    val slotWidth = plotWidth / count
                    val barPairGap = 3.dp.toPx()
                    val barWidth = ((slotWidth * 0.28f).coerceIn(6.dp.toPx(), 16.dp.toPx()))

                    stats.forEachIndexed { index, stat ->
                        val visualIndex = if (layoutDirection == LayoutDirection.Rtl) {
                            count - 1 - index
                        } else {
                            index
                        }
                        val slotLeft = visualIndex * slotWidth
                        val slotCenter = slotLeft + slotWidth / 2f

                        // Highlight selected day column
                        if (index == selectedIndex) {
                            drawRoundRect(
                                color = highlightColumnColor,
                                topLeft = Offset(slotLeft + 2.dp.toPx(), 0f),
                                size = Size((slotWidth - 4.dp.toPx()).coerceAtLeast(4f), baselineY + 2.dp.toPx()),
                                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                            )
                        }

                        val totalRatio = (stat.totalQueries.toFloat() / chartMax.toFloat()).coerceIn(0f, 1f)
                        val blockedRatio = (stat.blockedQueries.toFloat() / chartMax.toFloat()).coerceIn(0f, 1f)

                        val totalBarHeight = if (stat.totalQueries > 0L) {
                            (totalRatio * plotHeight * animProgress).coerceAtLeast(4.dp.toPx())
                        } else {
                            2.dp.toPx()
                        }
                        val blockedBarHeight = if (stat.blockedQueries > 0L) {
                            (blockedRatio * plotHeight * animProgress).coerceAtLeast(4.dp.toPx())
                        } else {
                            2.dp.toPx()
                        }

                        val totalLeft = slotCenter - barWidth - (barPairGap / 2f)
                        val blockedLeft = slotCenter + (barPairGap / 2f)

                        drawRoundRect(
                            color = if (stat.totalQueries > 0L) usageColor else usageColor.copy(alpha = 0.22f),
                            topLeft = Offset(totalLeft, baselineY - totalBarHeight),
                            size = Size(barWidth, totalBarHeight),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        )

                        drawRoundRect(
                            color = if (stat.blockedQueries > 0L) blockedColor else blockedColor.copy(alpha = 0.22f),
                            topLeft = Offset(blockedLeft, baselineY - blockedBarHeight),
                            size = Size(barWidth, blockedBarHeight),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                        )
                    }
                }
            }

            // Accessible Day Selector Row (aligned in RTL order with Canvas)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                stats.forEachIndexed { index, stat ->
                    val isSelected = index == selectedIndex
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectedIndex = index }
                            .testTag("dns_chart_day_$index"),
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = stat.dayLabelAr,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stat.shortDateLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Selected Day Details Strip
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dns_chart_selected_detail"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${selectedDay.dayLabelAr} (${selectedDay.shortDateLabel})",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "مسموحة: ${selectedDay.allowedQueries}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DetailStatBadge(
                            label = "الاستخدام",
                            value = selectedDay.totalQueries.toString(),
                            color = usageColor,
                        )
                        DetailStatBadge(
                            label = "محجوبة",
                            value = selectedDay.blockedQueries.toString(),
                            color = blockedColor,
                        )
                    }
                }
            }

            if (totalWeekQueries == 0L) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dns_chart_empty_notice"),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "لا توجد طلبات DNS مسجّلة خلال الأسبوع الماضي بعد — فعّل الحماية لتبدأ القراءة الحقيقية فوراً.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WeeklyKpiTile(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = accentColor,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ChartLegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DetailStatBadge(
    label: String,
    value: String,
    color: Color,
) {
    Column(horizontalAlignment = Alignment.End) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}
