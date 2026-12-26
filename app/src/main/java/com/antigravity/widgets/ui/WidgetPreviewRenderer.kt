package com.antigravity.widgets.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.widgets.glance.WidgetGraphics
import com.antigravity.widgets.glance.WidgetIconRegistry
import com.antigravity.widgets.model.ButtonStyle
import com.antigravity.widgets.model.ColorToken
import com.antigravity.widgets.model.DotState
import com.antigravity.widgets.model.FontFamilyToken
import com.antigravity.widgets.model.HorizontalAlign
import com.antigravity.widgets.model.TextStyleToken
import com.antigravity.widgets.model.VerticalAlign
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine

/**
 * Editorial-grade Jetpack Compose renderer for [WidgetNode] ASTs.
 * Supports bespoke Hex/gradient palettes, Serif/Sans/Mono typography, circular RingGauge,
 * multi-week DotMatrix calendars, PieChart, MetricBar, and hollow-circle Checkboxes.
 */
@Composable
fun WidgetPreviewSurface(
    root: WidgetNode,
    themeMode: WidgetThemeMode,
    modifier: Modifier = Modifier,
    onAction: (actionId: String, payload: String) -> Unit = { _, _ -> },
    onTextInputRequested: (actionId: String, placeholder: String, submitLabel: String) -> Unit = { _, _, _ -> }
) {
    val rootBgHex = (root as? WidgetNode.Column)?.bgHex
    val surfaceBg = if (rootBgHex != null) {
        WidgetGraphics.parseHexColor(rootBgHex, resolveComposeColor(ColorToken.SURFACE, themeMode))
    } else {
        resolveComposeColor(ColorToken.SURFACE, themeMode)
    }
    val borderColor = Color.Black.copy(alpha = 0.08f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        color = surfaceBg,
        border = BorderStroke(0.75.dp, borderColor),
        shadowElevation = 16.dp
    ) {
        RenderComposeNode(
            node = root,
            themeMode = themeMode,
            onAction = onAction,
            onTextInputRequested = onTextInputRequested
        )
    }
}

@Composable
private fun RenderComposeNode(
    node: WidgetNode,
    themeMode: WidgetThemeMode,
    onAction: (String, String) -> Unit,
    onTextInputRequested: (String, String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    when (node) {
        is WidgetNode.Column -> {
            val effectivePadding = if (node.fillMaxSize && node.paddingDp in 1..14) 15 else node.paddingDp
            var m = modifier.applyComposeBoxStyling(
                background = node.background,
                bgHex = node.bgHex,
                gradientHex = node.gradientHex,
                cornerRadiusDp = node.cornerRadiusDp,
                paddingDp = effectivePadding,
                themeMode = themeMode
            )
            if (node.fillMaxSize) m = m.fillMaxSize()
            else if (node.fillMaxWidth) m = m.fillMaxWidth()

            Column(
                modifier = m,
                verticalArrangement = Arrangement.spacedBy(node.spacingDp.dp),
                horizontalAlignment = node.horizontalAlign.toCompose()
            ) {
                node.children.forEach { child ->
                    RenderInColumn(child, themeMode, onAction, onTextInputRequested)
                }
            }
        }

        is WidgetNode.Row -> {
            var m = modifier.applyComposeBoxStyling(
                background = node.background,
                bgHex = node.bgHex,
                gradientHex = emptyList(),
                cornerRadiusDp = node.cornerRadiusDp,
                paddingDp = node.paddingDp,
                themeMode = themeMode
            )
            if (node.fillMaxWidth) m = m.fillMaxWidth()

            Row(
                modifier = m,
                horizontalArrangement = Arrangement.spacedBy(node.spacingDp.dp),
                verticalAlignment = node.verticalAlign.toCompose()
            ) {
                node.children.forEach { child ->
                    RenderInRow(child, themeMode, onAction, onTextInputRequested)
                }
            }
        }

        is WidgetNode.Box -> {
            var m = modifier.applyComposeBoxStyling(
                background = node.background,
                bgHex = node.bgHex,
                gradientHex = emptyList(),
                cornerRadiusDp = node.cornerRadiusDp,
                paddingDp = node.paddingDp,
                themeMode = themeMode
            )
            if (node.fillMaxWidth) m = m.fillMaxWidth()

            Box(modifier = m) {
                node.children.forEach { child ->
                    RenderComposeNode(child, themeMode, onAction, onTextInputRequested)
                }
            }
        }

        is WidgetNode.ScrollList -> {
            if (node.items.isEmpty()) {
                Box(
                    modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = node.emptyText,
                        color = resolveComposeColor(ColorToken.ON_SURFACE_MUTED, themeMode),
                        fontSize = 12.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(node.spacingDp.coerceAtLeast(4).dp)
                ) {
                    items(node.items) { item ->
                        RenderComposeNode(item, themeMode, onAction, onTextInputRequested)
                    }
                }
            }
        }

        is WidgetNode.Text -> {
            val fam = when {
                node.fontFamily == FontFamilyToken.SERIF -> FontFamily.Serif
                node.fontFamily == FontFamilyToken.MONO || node.style == TextStyleToken.MONO -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            }
            val style = when (node.style) {
                TextStyleToken.DISPLAY -> TextStyle(
                    fontSize = 30.sp,
                    lineHeight = 33.sp,
                    letterSpacing = (-0.8).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fam,
                    fontFeatureSettings = "tnum"
                )
                TextStyleToken.TITLE -> TextStyle(
                    fontSize = 21.sp,
                    lineHeight = 25.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = fam,
                    fontFeatureSettings = "tnum"
                )
                TextStyleToken.HEADLINE -> TextStyle(
                    fontSize = 15.5.sp,
                    lineHeight = 19.sp,
                    letterSpacing = (-0.2).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = fam
                )
                TextStyleToken.BODY -> TextStyle(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = if (node.bold) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = fam
                )
                TextStyleToken.CAPTION -> TextStyle(
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    letterSpacing = 0.1.sp,
                    fontWeight = if (node.bold) FontWeight.SemiBold else FontWeight.Normal,
                    fontFamily = fam
                )
                TextStyleToken.MONO -> TextStyle(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                )
            }
            val resolvedColor = WidgetGraphics.parseHexColor(
                node.colorHex,
                resolveComposeColor(node.color, themeMode)
            )
            Text(
                text = node.text,
                modifier = modifier,
                maxLines = node.maxLines,
                overflow = TextOverflow.Ellipsis,
                color = resolvedColor,
                style = if (node.bold) style.copy(fontWeight = FontWeight.Bold) else style
            )
        }

        is WidgetNode.Icon -> {
            val tint = WidgetGraphics.parseHexColor(
                node.tintHex,
                resolveComposeColor(node.tint, themeMode)
            )
            Icon(
                painter = painterResource(WidgetIconRegistry.resolve(node.name)),
                contentDescription = node.contentDescription.ifBlank { node.name },
                tint = tint,
                modifier = modifier.size(node.sizeDp.coerceAtLeast(14).dp)
            )
        }

        is WidgetNode.Badge -> {
            val bg = WidgetGraphics.parseHexColor(
                node.bgHex,
                resolveComposeColor(node.background, themeMode)
            )
            val fg = WidgetGraphics.parseHexColor(
                node.textHex,
                resolveComposeColor(node.textColor, themeMode)
            )
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(bg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = node.text,
                    maxLines = 1,
                    color = fg,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.2.sp
                )
            }
        }

        is WidgetNode.ProgressBar -> {
            val fraction = node.progress.coerceIn(0f, 1f)
            val fill = WidgetGraphics.parseHexColor(node.colorHex, resolveComposeColor(node.color, themeMode))
            val track = WidgetGraphics.parseHexColor(node.trackHex, resolveComposeColor(node.trackColor, themeMode))
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(track)
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(999.dp))
                            .background(fill)
                    )
                }
            }
        }

        is WidgetNode.RingGauge -> {
            val fill = WidgetGraphics.parseHexColor(node.colorHex, Color(0xFFE05344))
            val track = WidgetGraphics.parseHexColor(node.trackHex, Color(0xFFE5E7EB))
            val textCol = WidgetGraphics.parseHexColor(node.textHex, Color(0xFF111827))
            Column(
                modifier = modifier,
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier.size(node.sizeDp.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val strokePx = node.strokeDp.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                        drawArc(
                            color = track,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = fill,
                            startAngle = -90f,
                            sweepAngle = 360f * node.progress.coerceIn(0f, 1f),
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                    Text(
                        text = node.centerText,
                        color = textCol,
                        fontSize = if (node.centerText.length >= 3) 20.sp else 23.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                if (node.subText.isNotBlank()) {
                    Text(
                        text = node.subText,
                        color = textCol.copy(alpha = 0.72f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        }

        is WidgetNode.DotMatrix -> {
            val pastCol = WidgetGraphics.parseHexColor(node.pastHex, Color(0xFFC23B72))
            val doneCol = WidgetGraphics.parseHexColor(node.doneHex, Color(0xFFF6B3A8))
            val todayCol = WidgetGraphics.parseHexColor(node.todayHex, Color.White)
            val targetCol = WidgetGraphics.parseHexColor(node.targetHex, Color(0xFFFDE68A))
            val emptyCol = WidgetGraphics.parseHexColor(node.emptyHex, Color(0xFF7A1241))
            val labelCol = WidgetGraphics.parseHexColor(node.labelHex, Color(0xFFF9D0DE))
            val hasLabels = node.rows.any { it.label.isNotBlank() }

            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                // Header row (M T W T F S S)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (hasLabels) Spacer(modifier = Modifier.width(44.dp))
                    node.columnHeaders.forEach { hdr ->
                        Text(
                            text = hdr,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            color = labelCol.copy(alpha = 0.85f),
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                // Dot rows
                node.rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (hasLabels) {
                            Text(
                                text = row.label,
                                modifier = Modifier.width(44.dp),
                                color = labelCol.copy(alpha = 0.8f),
                                fontSize = 9.5.sp,
                                maxLines = 1
                            )
                        }
                        row.dots.forEach { st ->
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                when (st) {
                                    DotState.PAST -> Box(Modifier.size(14.dp).clip(CircleShape).background(pastCol))
                                    DotState.DONE -> Box(Modifier.size(14.dp).clip(CircleShape).background(doneCol))
                                    DotState.TODAY -> Box(
                                        Modifier
                                            .size(15.dp)
                                            .clip(CircleShape)
                                            .background(doneCol)
                                            .border(2.dp, todayCol, CircleShape)
                                    )
                                    DotState.TARGET -> Box(Modifier.size(14.dp).clip(CircleShape).background(targetCol))
                                    DotState.EMPTY -> Box(Modifier.size(11.dp).clip(CircleShape).background(emptyCol))
                                }
                            }
                        }
                    }
                }
            }
        }

        is WidgetNode.PieChart -> {
            val sep = WidgetGraphics.parseHexColor(node.separatorHex, Color(0xFFEFF6FF))
            val total = node.slices.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(0.001f)
            Canvas(modifier = modifier.size(node.sizeDp.dp)) {
                var startAngle = -90f
                node.slices.forEach { slice ->
                    val sweep = 360f * (slice.value.coerceAtLeast(0f) / total)
                    val col = WidgetGraphics.parseHexColor(slice.colorHex, Color(0xFF2563EB))
                    drawArc(color = col, startAngle = startAngle, sweepAngle = sweep, useCenter = true)
                    drawArc(
                        color = sep,
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = true,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                    startAngle += sweep
                }
                if (node.donutRatio > 0.05f) {
                    drawCircle(color = sep, radius = (size.minDimension / 2f) * node.donutRatio.coerceIn(0.1f, 0.75f))
                }
            }
        }

        is WidgetNode.MetricBar -> {
            val barCol = WidgetGraphics.parseHexColor(node.barHex, Color(0xFF6347D9))
            val trackCol = WidgetGraphics.parseHexColor(node.trackHex, Color(0xFFC9B9FF))
            val txtCol = WidgetGraphics.parseHexColor(node.textHex, Color(0xFF1D1344))
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = node.label,
                        color = txtCol.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    Text(
                        text = node.valueText,
                        color = txtCol,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum")
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(trackCol)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(node.progress.coerceIn(0.04f, 1f))
                            .clip(RoundedCornerShape(999.dp))
                            .background(barCol)
                    )
                }
            }
        }

        is WidgetNode.Button -> {
            val minH = node.minHeightDp.coerceAtLeast(WidgetPolicyEngine.MIN_TOUCH_TARGET_DP)
            val defaultBg = when (node.style) {
                ButtonStyle.PRIMARY -> resolveComposeColor(ColorToken.PRIMARY, themeMode)
                ButtonStyle.SECONDARY -> resolveComposeColor(ColorToken.SECONDARY_CONTAINER, themeMode)
                ButtonStyle.GHOST -> resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode)
                ButtonStyle.OUTLINED -> Color.Transparent
            }
            val defaultFg = when (node.style) {
                ButtonStyle.PRIMARY -> resolveComposeColor(ColorToken.ON_PRIMARY, themeMode)
                ButtonStyle.SECONDARY -> resolveComposeColor(ColorToken.ON_SECONDARY_CONTAINER, themeMode)
                ButtonStyle.GHOST -> resolveComposeColor(ColorToken.ON_SURFACE, themeMode)
                ButtonStyle.OUTLINED -> resolveComposeColor(ColorToken.ON_SURFACE, themeMode)
            }
            val bg = WidgetGraphics.parseHexColor(node.bgHex, defaultBg)
            val fg = WidgetGraphics.parseHexColor(node.fgHex, defaultFg)
            val shape = RoundedCornerShape(if (node.pill) 999.dp else 12.dp)
            var mod = modifier
                .heightIn(min = minH.dp)
                .clip(shape)
                .background(bg)
            if (node.style == ButtonStyle.OUTLINED) {
                mod = mod.border(1.dp, fg.copy(alpha = 0.35f), shape)
            }

            Box(
                modifier = mod
                    .clickable { onAction(node.actionId, node.payload) }
                    .padding(horizontal = 13.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (!node.icon.isNullOrBlank()) {
                        Icon(
                            painter = painterResource(WidgetIconRegistry.resolve(node.icon)),
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = node.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        is WidgetNode.Checkbox -> {
            val baseText = WidgetGraphics.parseHexColor(
                node.textHex,
                resolveComposeColor(ColorToken.ON_SURFACE, themeMode)
            )
            val accent = WidgetGraphics.parseHexColor(
                node.accentHex,
                resolveComposeColor(ColorToken.PRIMARY, themeMode)
            )
            val checkShape = if (node.square) RoundedCornerShape(4.dp) else CircleShape

            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAction(node.actionId, node.payload) }
                    .padding(vertical = 3.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(17.dp)
                        .clip(checkShape)
                        .background(if (node.checked) accent else Color.Transparent)
                        .border(
                            width = 1.5.dp,
                            color = if (node.checked) accent else baseText.copy(alpha = 0.55f),
                            shape = checkShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (node.checked) {
                        Icon(
                            painter = painterResource(WidgetIconRegistry.resolve("check")),
                            contentDescription = null,
                            tint = if (accent == Color.White) Color(0xFF111827) else Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                Text(
                    text = node.label,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (node.checked) baseText.copy(alpha = 0.52f) else baseText,
                    textDecoration = if (node.checked) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (node.trailingText.isNotBlank()) {
                    Text(
                        text = node.trailingText,
                        fontSize = 10.5.sp,
                        color = baseText.copy(alpha = 0.62f),
                        maxLines = 1
                    )
                }
            }
        }

        is WidgetNode.TabBar -> {
            val trackCol = WidgetGraphics.parseHexColor(node.trackHex, resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode))
            val activeCol = WidgetGraphics.parseHexColor(node.activeHex, resolveComposeColor(ColorToken.PRIMARY, themeMode))
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(trackCol)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                node.tabs.forEach { tab ->
                    val selected = tab.id == node.selectedId
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = WidgetPolicyEngine.MIN_TOUCH_TARGET_DP.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) activeCol else Color.Transparent)
                            .clickable { onAction(node.actionId, tab.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) Color.White else resolveComposeColor(ColorToken.ON_SURFACE_MUTED, themeMode)
                        )
                    }
                }
            }
        }

        is WidgetNode.TextInputTrigger -> {
            val bg = WidgetGraphics.parseHexColor(node.bgHex, resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode))
            val fg = WidgetGraphics.parseHexColor(node.textHex, resolveComposeColor(ColorToken.ON_SURFACE_MUTED, themeMode))
            val accent = WidgetGraphics.parseHexColor(node.accentHex, resolveComposeColor(ColorToken.PRIMARY, themeMode))
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bg)
                    .clickable { onTextInputRequested(node.actionId, node.placeholder, node.submitLabel) }
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = node.placeholder,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = fg,
                    fontSize = 11.5.sp
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(WidgetIconRegistry.resolve("send")),
                        contentDescription = node.submitLabel,
                        tint = if (accent == Color.White) Color(0xFF111827) else Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        is WidgetNode.Spacer -> {
            var m = modifier
            if (node.widthDp > 0) m = m.width(node.widthDp.dp)
            if (node.heightDp > 0) m = m.height(node.heightDp.dp)
            Spacer(modifier = m)
        }

        is WidgetNode.Divider -> {
            val col = WidgetGraphics.parseHexColor(node.colorHex, resolveComposeColor(node.color, themeMode))
            HorizontalDivider(thickness = node.thicknessDp.coerceAtLeast(1).dp, color = col)
        }
    }
}

@Composable
private fun ColumnScope.RenderInColumn(
    node: WidgetNode,
    themeMode: WidgetThemeMode,
    onAction: (String, String) -> Unit,
    onTextInputRequested: (String, String, String) -> Unit
) {
    val w = extractWeight(node)
    val m = if (w != null && w > 0f) Modifier.weight(w) else Modifier
    RenderComposeNode(node, themeMode, onAction, onTextInputRequested, m)
}

@Composable
private fun RowScope.RenderInRow(
    node: WidgetNode,
    themeMode: WidgetThemeMode,
    onAction: (String, String) -> Unit,
    onTextInputRequested: (String, String, String) -> Unit
) {
    val w = extractWeight(node)
    val m = if (w != null && w > 0f) Modifier.weight(w) else Modifier
    RenderComposeNode(node, themeMode, onAction, onTextInputRequested, m)
}

private fun extractWeight(node: WidgetNode): Float? = when (node) {
    is WidgetNode.Column -> node.weight
    is WidgetNode.Row -> node.weight
    is WidgetNode.Box -> node.weight
    is WidgetNode.ScrollList -> node.weight
    is WidgetNode.Text -> node.weight
    is WidgetNode.Button -> node.weight
    is WidgetNode.Spacer -> node.weight
    else -> null
}

@Composable
private fun Modifier.applyComposeBoxStyling(
    background: ColorToken,
    bgHex: String?,
    gradientHex: List<String>,
    cornerRadiusDp: Int,
    paddingDp: Int,
    themeMode: WidgetThemeMode
): Modifier {
    var m = this
    if (cornerRadiusDp > 0) m = m.clip(RoundedCornerShape(cornerRadiusDp.dp))
    if (gradientHex.size >= 2) {
        val cols = gradientHex.map { WidgetGraphics.parseHexColor(it, Color(0xFF1E293B)) }
        m = m.background(Brush.verticalGradient(cols))
    } else if (!bgHex.isNullOrBlank()) {
        m = m.background(WidgetGraphics.parseHexColor(bgHex, resolveComposeColor(background, themeMode)))
    } else if (background != ColorToken.TRANSPARENT) {
        m = m.background(resolveComposeColor(background, themeMode))
    }
    if (paddingDp > 0) m = m.padding(paddingDp.dp)
    return m
}

@Composable
private fun resolveComposeColor(token: ColorToken, themeMode: WidgetThemeMode): Color {
    if (themeMode == WidgetThemeMode.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        val dark = isSystemInDarkTheme()
        val cs = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        return when (token) {
            ColorToken.SURFACE -> cs.surfaceContainerHigh
            ColorToken.SURFACE_VARIANT -> cs.surfaceContainerHighest
            ColorToken.ON_SURFACE -> cs.onSurface
            ColorToken.ON_SURFACE_MUTED -> cs.onSurfaceVariant
            ColorToken.PRIMARY -> cs.primary
            ColorToken.ON_PRIMARY -> cs.onPrimary
            ColorToken.PRIMARY_CONTAINER -> cs.primaryContainer
            ColorToken.ON_PRIMARY_CONTAINER -> cs.onPrimaryContainer
            ColorToken.SECONDARY_CONTAINER -> cs.secondaryContainer
            ColorToken.ON_SECONDARY_CONTAINER -> cs.onSecondaryContainer
            ColorToken.SUCCESS -> if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
            ColorToken.WARNING -> if (dark) Color(0xFFFBBF24) else Color(0xFFD97706)
            ColorToken.ERROR -> cs.error
            ColorToken.TRANSPARENT -> Color.Transparent
        }
    }
    val isDark = themeMode == WidgetThemeMode.DARK ||
        (themeMode == WidgetThemeMode.DYNAMIC && isSystemInDarkTheme())
    return when (token) {
        ColorToken.SURFACE -> if (isDark) Color(0xFF151923) else Color(0xFFFFFFFF)
        ColorToken.SURFACE_VARIANT -> if (isDark) Color(0xFF202636) else Color(0xFFF1F4FA)
        ColorToken.ON_SURFACE -> if (isDark) Color(0xFFF4F7FC) else Color(0xFF0F172A)
        ColorToken.ON_SURFACE_MUTED -> if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
        ColorToken.PRIMARY -> if (isDark) Color(0xFF7CAEFF) else Color(0xFF2563EB)
        ColorToken.ON_PRIMARY -> if (isDark) Color(0xFF061B3A) else Color(0xFFFFFFFF)
        ColorToken.PRIMARY_CONTAINER -> if (isDark) Color(0xFF1C3359) else Color(0xFFE0ECFF)
        ColorToken.ON_PRIMARY_CONTAINER -> if (isDark) Color(0xFFDCEBFF) else Color(0xFF0E2F6B)
        ColorToken.SECONDARY_CONTAINER -> if (isDark) Color(0xFF262F42) else Color(0xFFE7EDF7)
        ColorToken.ON_SECONDARY_CONTAINER -> if (isDark) Color(0xFFE2E8F0) else Color(0xFF1E293B)
        ColorToken.SUCCESS -> if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
        ColorToken.WARNING -> if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
        ColorToken.ERROR -> if (isDark) Color(0xFFFF7B7B) else Color(0xFFDC2626)
        ColorToken.TRANSPARENT -> Color.Transparent
    }
}

private fun HorizontalAlign.toCompose(): Alignment.Horizontal = when (this) {
    HorizontalAlign.START -> Alignment.Start
    HorizontalAlign.CENTER -> Alignment.CenterHorizontally
    HorizontalAlign.END -> Alignment.End
}

private fun VerticalAlign.toCompose(): Alignment.Vertical = when (this) {
    VerticalAlign.TOP -> Alignment.Top
    VerticalAlign.CENTER -> Alignment.CenterVertically
    VerticalAlign.BOTTOM -> Alignment.Bottom
}
