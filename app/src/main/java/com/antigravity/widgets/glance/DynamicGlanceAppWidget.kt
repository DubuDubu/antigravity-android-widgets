package com.antigravity.widgets.glance

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.antigravity.widgets.AntigravityWidgetsApplication
import com.antigravity.widgets.model.ButtonStyle
import com.antigravity.widgets.model.ColorToken
import com.antigravity.widgets.model.FontFamilyToken
import com.antigravity.widgets.model.HorizontalAlign
import com.antigravity.widgets.model.TextStyleToken
import com.antigravity.widgets.model.VerticalAlign
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetSize
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.runtime.WidgetExecutionCoordinator
import com.antigravity.widgets.security.WidgetPolicyEngine

/**
 * Dynamic Jetpack Glance AppWidget capable of rendering bespoke editorial [WidgetNode] ASTs
 * onto the Android Home Screen, including Hex palettes, Serif typography, and high-DPI Bitmap
 * RingGauge, DotMatrix, and PieChart graphics.
 */
class DynamicGlanceAppWidget : GlanceAppWidget() {

    companion object {
        val SMALL_SIZE = DpSize(155.dp, 155.dp)
        val MEDIUM_SIZE = DpSize(320.dp, 155.dp)
        val LARGE_SIZE = DpSize(320.dp, 330.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(SMALL_SIZE, MEDIUM_SIZE, LARGE_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as? AntigravityWidgetsApplication
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context).getAppWidgetId(id)
        }.getOrDefault(-1)

        var resolvedWidgetId = "launch-countdown"
        var resolvedTheme = WidgetThemeMode.DYNAMIC
        var rootNode: WidgetNode = WidgetExecutionCoordinator.buildFixWithAntigravityCard(
            widgetId = resolvedWidgetId,
            title = "Antigravity Widget",
            reason = "Tap to configure a widget in Antigravity."
        )

        if (app != null) {
            val repo = app.repository
            repo.seedDefaultsIfEmpty()
            val boundId = repo.getBoundWidgetId(appWidgetId) ?: repo.getAllBundles().firstOrNull()?.manifest?.id
            if (boundId != null) {
                resolvedWidgetId = boundId
                val bundle = repo.getBundle(boundId)
                if (bundle != null) {
                    resolvedTheme = bundle.manifest.themeMode
                    val cached = repo.getCachedAst(boundId)
                    rootNode = cached ?: app.coordinator.execute(
                        bundle = bundle,
                        size = WidgetSize.LARGE,
                        state = repo.getWidgetState(boundId),
                        settings = repo.getWidgetSettings(boundId),
                        approval = repo.getApproval(boundId),
                        lastAppOpenEpochMs = repo.getLastAppOpenMs()
                    ).also { res ->
                        repo.saveCachedAst(boundId, res.root)
                    }.root
                }
            }
        }

        provideContent {
            DynamicWidgetGlanceRoot(
                root = rootNode,
                widgetId = resolvedWidgetId,
                themeMode = resolvedTheme
            )
        }
    }
}

@Composable
fun DynamicWidgetGlanceRoot(
    root: WidgetNode,
    widgetId: String,
    themeMode: WidgetThemeMode = WidgetThemeMode.DYNAMIC
) {
    @Suppress("UNUSED_VARIABLE")
    val currentSize = LocalSize.current

    GlanceTheme {
        RenderGlanceNode(
            node = root,
            widgetId = widgetId,
            themeMode = themeMode
        )
    }
}

@Composable
private fun RenderGlanceNode(
    node: WidgetNode,
    widgetId: String,
    themeMode: WidgetThemeMode,
    modifier: GlanceModifier = GlanceModifier
) {
    when (node) {
        is WidgetNode.Column -> {
            val effectivePadding = if (node.fillMaxSize && node.paddingDp in 1..14) 15 else node.paddingDp
            val effectiveRadius = if (node.fillMaxSize) 24 else node.cornerRadiusDp
            var m = modifier.applyBoxStyling(
                background = node.background,
                bgHex = node.bgHex ?: node.gradientHex.firstOrNull(),
                cornerRadiusDp = effectiveRadius,
                paddingDp = effectivePadding,
                themeMode = themeMode
            )
            if (node.fillMaxSize) m = m.fillMaxSize()
            else if (node.fillMaxWidth) m = m.fillMaxWidth()

            Column(
                modifier = m,
                horizontalAlignment = node.horizontalAlign.toGlance()
            ) {
                node.children.forEachIndexed { idx, child ->
                    if (idx > 0 && node.spacingDp > 0) {
                        Spacer(modifier = GlanceModifier.height(node.spacingDp.dp))
                    }
                    RenderGlanceNodeInColumn(child, widgetId, themeMode)
                }
            }
        }

        is WidgetNode.Row -> {
            var m = modifier.applyBoxStyling(
                background = node.background,
                bgHex = node.bgHex,
                cornerRadiusDp = node.cornerRadiusDp,
                paddingDp = node.paddingDp,
                themeMode = themeMode
            )
            if (node.fillMaxWidth) m = m.fillMaxWidth()

            Row(
                modifier = m,
                verticalAlignment = node.verticalAlign.toGlance()
            ) {
                node.children.forEachIndexed { idx, child ->
                    if (idx > 0 && node.spacingDp > 0) {
                        Spacer(modifier = GlanceModifier.width(node.spacingDp.dp))
                    }
                    RenderGlanceNodeInRow(child, widgetId, themeMode)
                }
            }
        }

        is WidgetNode.Box -> {
            var m = modifier.applyBoxStyling(
                background = node.background,
                bgHex = node.bgHex,
                cornerRadiusDp = node.cornerRadiusDp,
                paddingDp = node.paddingDp,
                themeMode = themeMode
            )
            if (node.fillMaxWidth) m = m.fillMaxWidth()

            Box(modifier = m) {
                node.children.forEach { child ->
                    RenderGlanceNode(child, widgetId, themeMode)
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
                        style = TextStyle(
                            color = resolveColor(ColorToken.ON_SURFACE_MUTED, themeMode),
                            fontSize = 12.sp
                        )
                    )
                }
            } else {
                LazyColumn(modifier = modifier.fillMaxWidth()) {
                    items(node.items) { item ->
                        Column(modifier = GlanceModifier.fillMaxWidth().padding(bottom = node.spacingDp.coerceAtLeast(4).dp)) {
                            RenderGlanceNode(item, widgetId, themeMode)
                        }
                    }
                }
            }
        }

        is WidgetNode.Text -> {
            val fontSize = when (node.style) {
                TextStyleToken.DISPLAY -> 30.sp
                TextStyleToken.TITLE -> 21.sp
                TextStyleToken.HEADLINE -> 15.5.sp
                TextStyleToken.BODY -> 13.sp
                TextStyleToken.CAPTION -> 11.sp
                TextStyleToken.MONO -> 11.5.sp
            }
            val fam = when {
                node.fontFamily == FontFamilyToken.SERIF -> FontFamily.Serif
                node.fontFamily == FontFamilyToken.MONO || node.style == TextStyleToken.MONO -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            }
            Text(
                text = node.text,
                modifier = modifier,
                maxLines = node.maxLines,
                style = TextStyle(
                    color = resolveHexOrToken(node.colorHex, node.color, themeMode),
                    fontSize = fontSize,
                    fontWeight = if (node.bold || node.style == TextStyleToken.DISPLAY) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = fam
                )
            )
        }

        is WidgetNode.Icon -> {
            Image(
                provider = ImageProvider(WidgetIconRegistry.resolve(node.name)),
                contentDescription = node.contentDescription.ifBlank { node.name },
                colorFilter = ColorFilter.tint(resolveHexOrToken(node.tintHex, node.tint, themeMode)),
                modifier = modifier.size(node.sizeDp.coerceAtLeast(14).dp)
            )
        }

        is WidgetNode.Badge -> {
            Box(
                modifier = modifier
                    .background(resolveHexOrToken(node.bgHex, node.background, themeMode))
                    .cornerRadius(999.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = node.text,
                    maxLines = 1,
                    style = TextStyle(
                        color = resolveHexOrToken(node.textHex, node.textColor, themeMode),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
            }
        }

        is WidgetNode.ProgressBar -> {
            LinearProgressIndicator(
                progress = node.progress.coerceIn(0f, 1f),
                modifier = modifier.fillMaxWidth().height(7.dp).cornerRadius(999.dp),
                color = resolveHexOrToken(node.colorHex, node.color, themeMode),
                backgroundColor = resolveHexOrToken(node.trackHex, node.trackColor, themeMode)
            )
        }

        is WidgetNode.RingGauge -> {
            val bmp = WidgetGraphics.renderRingGaugeBitmap(node)
            Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
                if (bmp != null) {
                    Image(
                        provider = ImageProvider(bmp),
                        contentDescription = "${node.centerText} ${node.subText}",
                        modifier = GlanceModifier.size(node.sizeDp.dp)
                    )
                } else {
                    Text(
                        text = node.centerText,
                        style = TextStyle(
                            color = ColorProvider(WidgetGraphics.parseHexColor(node.textHex, Color(0xFF111827))),
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                if (node.subText.isNotBlank()) {
                    Text(
                        text = node.subText,
                        style = TextStyle(
                            color = ColorProvider(WidgetGraphics.parseHexColor(node.textHex, Color(0xFF111827))),
                            fontSize = 10.5.sp
                        )
                    )
                }
            }
        }

        is WidgetNode.DotMatrix -> {
            val bmp = WidgetGraphics.renderDotMatrixBitmap(node)
            if (bmp != null) {
                Image(
                    provider = ImageProvider(bmp),
                    contentDescription = "Calendar dot matrix",
                    modifier = modifier.fillMaxWidth().height((18 + node.rows.size * 22).dp)
                )
            } else {
                Text(
                    text = node.columnHeaders.joinToString(" "),
                    style = TextStyle(
                        color = ColorProvider(WidgetGraphics.parseHexColor(node.labelHex, Color.White)),
                        fontSize = 10.sp
                    )
                )
            }
        }

        is WidgetNode.PieChart -> {
            val bmp = WidgetGraphics.renderPieChartBitmap(node)
            if (bmp != null) {
                Image(
                    provider = ImageProvider(bmp),
                    contentDescription = "Pie chart",
                    modifier = modifier.size(node.sizeDp.dp)
                )
            }
        }

        is WidgetNode.MetricBar -> {
            val txtCol = ColorProvider(WidgetGraphics.parseHexColor(node.textHex, Color(0xFF1D1344)))
            Column(modifier = modifier.fillMaxWidth()) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = node.label,
                        modifier = GlanceModifier.defaultWeight(),
                        maxLines = 1,
                        style = TextStyle(color = txtCol, fontSize = 11.sp)
                    )
                    Text(
                        text = node.valueText,
                        maxLines = 1,
                        style = TextStyle(color = txtCol, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    )
                }
                Spacer(modifier = GlanceModifier.height(3.dp))
                LinearProgressIndicator(
                    progress = node.progress.coerceIn(0f, 1f),
                    modifier = GlanceModifier.fillMaxWidth().height(7.dp).cornerRadius(999.dp),
                    color = ColorProvider(WidgetGraphics.parseHexColor(node.barHex, Color(0xFF6347D9))),
                    backgroundColor = ColorProvider(WidgetGraphics.parseHexColor(node.trackHex, Color(0xFFC9B9FF)))
                )
            }
        }

        is WidgetNode.Button -> {
            val enforcedHeight = node.minHeightDp.coerceAtLeast(WidgetPolicyEngine.MIN_TOUCH_TARGET_DP)
            val params = if (node.openUrl != null) {
                actionParametersOf(
                    WidgetActionKeys.WIDGET_ID to widgetId,
                    WidgetActionKeys.ACTION_ID to node.actionId,
                    WidgetActionKeys.PAYLOAD to node.payload,
                    WidgetActionKeys.OPEN_URL to node.openUrl
                )
            } else {
                actionParametersOf(
                    WidgetActionKeys.WIDGET_ID to widgetId,
                    WidgetActionKeys.ACTION_ID to node.actionId,
                    WidgetActionKeys.PAYLOAD to node.payload
                )
            }
            val bgToken = when (node.style) {
                ButtonStyle.PRIMARY -> ColorToken.PRIMARY
                ButtonStyle.SECONDARY -> ColorToken.SECONDARY_CONTAINER
                ButtonStyle.GHOST -> ColorToken.SURFACE_VARIANT
                ButtonStyle.OUTLINED -> ColorToken.SURFACE_VARIANT
            }
            val fgToken = when (node.style) {
                ButtonStyle.PRIMARY -> ColorToken.ON_PRIMARY
                ButtonStyle.SECONDARY -> ColorToken.ON_SECONDARY_CONTAINER
                ButtonStyle.GHOST -> ColorToken.ON_SURFACE
                ButtonStyle.OUTLINED -> ColorToken.ON_SURFACE
            }
            val bg = resolveHexOrToken(node.bgHex, bgToken, themeMode)
            val fg = resolveHexOrToken(node.fgHex, fgToken, themeMode)
            Box(
                modifier = modifier
                    .height(enforcedHeight.dp)
                    .cornerRadius(if (node.pill) 999.dp else 12.dp)
                    .background(bg)
                    .clickable(actionRunCallback<ExecuteWidgetActionCallback>(params))
                    .padding(horizontal = 12.dp)
                    .semantics { contentDescription = node.label },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!node.icon.isNullOrBlank()) {
                        Image(
                            provider = ImageProvider(WidgetIconRegistry.resolve(node.icon)),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(fg),
                            modifier = GlanceModifier.size(13.dp)
                        )
                        Spacer(modifier = GlanceModifier.width(5.dp))
                    }
                    Text(
                        text = node.label,
                        maxLines = 1,
                        style = TextStyle(color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }

        is WidgetNode.Checkbox -> {
            val params = actionParametersOf(
                WidgetActionKeys.WIDGET_ID to widgetId,
                WidgetActionKeys.ACTION_ID to node.actionId,
                WidgetActionKeys.PAYLOAD to node.payload
            )
            val textColor = resolveHexOrToken(
                node.textHex,
                if (node.checked) ColorToken.ON_SURFACE_MUTED else ColorToken.ON_SURFACE,
                themeMode
            )
            Row(
                modifier = modifier.fillMaxWidth().height(34.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CheckBox(
                    checked = node.checked,
                    onCheckedChange = actionRunCallback<ExecuteWidgetActionCallback>(params),
                    text = node.label,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = textColor, fontSize = 12.sp)
                )
                if (node.trailingText.isNotBlank()) {
                    Text(
                        text = node.trailingText,
                        maxLines = 1,
                        style = TextStyle(color = textColor, fontSize = 10.5.sp)
                    )
                }
            }
        }

        is WidgetNode.TabBar -> {
            val track = resolveHexOrToken(node.trackHex, ColorToken.SURFACE_VARIANT, themeMode)
            val active = resolveHexOrToken(node.activeHex, ColorToken.PRIMARY, themeMode)
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .background(track)
                    .cornerRadius(12.dp)
                    .padding(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                node.tabs.forEach { tab ->
                    val isSelected = tab.id == node.selectedId
                    val params = actionParametersOf(
                        WidgetActionKeys.WIDGET_ID to widgetId,
                        WidgetActionKeys.ACTION_ID to node.actionId,
                        WidgetActionKeys.PAYLOAD to tab.id
                    )
                    Box(
                        modifier = GlanceModifier
                            .defaultWeight()
                            .height(WidgetPolicyEngine.MIN_TOUCH_TARGET_DP.dp)
                            .cornerRadius(9.dp)
                            .background(if (isSelected) active else ColorProvider(Color.Transparent))
                            .clickable(actionRunCallback<ExecuteWidgetActionCallback>(params))
                            .semantics { contentDescription = "Tab ${tab.label}" },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            maxLines = 1,
                            style = TextStyle(
                                color = if (isSelected) ColorProvider(Color.White)
                                else resolveColor(ColorToken.ON_SURFACE_MUTED, themeMode),
                                fontSize = 11.5.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            )
                        )
                    }
                }
            }
        }

        is WidgetNode.TextInputTrigger -> {
            val params = actionParametersOf(
                WidgetActionKeys.WIDGET_ID to widgetId,
                WidgetActionKeys.ACTION_ID to node.actionId,
                WidgetActionKeys.PLACEHOLDER to node.placeholder,
                WidgetActionKeys.SUBMIT_LABEL to node.submitLabel
            )
            val bg = resolveHexOrToken(node.bgHex, ColorToken.SURFACE_VARIANT, themeMode)
            val fg = resolveHexOrToken(node.textHex, ColorToken.ON_SURFACE_MUTED, themeMode)
            val accent = resolveHexOrToken(node.accentHex, ColorToken.PRIMARY, themeMode)
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(bg)
                    .cornerRadius(18.dp)
                    .padding(start = 12.dp, end = 5.dp)
                    .clickable(actionRunCallback<OpenTextInputActionCallback>(params))
                    .semantics { contentDescription = node.placeholder },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = node.placeholder,
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                    style = TextStyle(color = fg, fontSize = 11.5.sp)
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .size(26.dp)
                        .cornerRadius(13.dp)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(WidgetIconRegistry.resolve("send")),
                        contentDescription = node.submitLabel,
                        colorFilter = ColorFilter.tint(ColorProvider(Color.White)),
                        modifier = GlanceModifier.size(13.dp)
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
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(node.thicknessDp.coerceAtLeast(1).dp)
                    .background(resolveHexOrToken(node.colorHex, node.color, themeMode))
            ) {}
        }
    }
}

@Composable
private fun ColumnScope.RenderGlanceNodeInColumn(
    node: WidgetNode,
    widgetId: String,
    themeMode: WidgetThemeMode
) {
    val weighted = hasWeight(node)
    val mod = if (weighted) GlanceModifier.defaultWeight() else GlanceModifier
    RenderGlanceNode(node, widgetId, themeMode, mod)
}

@Composable
private fun RowScope.RenderGlanceNodeInRow(
    node: WidgetNode,
    widgetId: String,
    themeMode: WidgetThemeMode
) {
    val weighted = hasWeight(node)
    val mod = if (weighted) GlanceModifier.defaultWeight() else GlanceModifier
    RenderGlanceNode(node, widgetId, themeMode, mod)
}

private fun hasWeight(node: WidgetNode): Boolean = when (node) {
    is WidgetNode.Column -> node.weight != null
    is WidgetNode.Row -> node.weight != null
    is WidgetNode.Box -> node.weight != null
    is WidgetNode.ScrollList -> node.weight != null
    is WidgetNode.Text -> node.weight != null
    is WidgetNode.Button -> node.weight != null
    is WidgetNode.Spacer -> node.weight != null
    else -> false
}

@Composable
private fun GlanceModifier.applyBoxStyling(
    background: ColorToken,
    bgHex: String?,
    cornerRadiusDp: Int,
    paddingDp: Int,
    themeMode: WidgetThemeMode
): GlanceModifier {
    var m = this
    if (!bgHex.isNullOrBlank()) {
        m = m.background(ColorProvider(WidgetGraphics.parseHexColor(bgHex, Color.White)))
    } else if (background != ColorToken.TRANSPARENT) {
        m = m.background(resolveColor(background, themeMode))
    }
    if (cornerRadiusDp > 0) {
        m = m.cornerRadius(cornerRadiusDp.dp)
    }
    if (paddingDp > 0) {
        m = m.padding(paddingDp.dp)
    }
    return m
}

@Composable
private fun resolveHexOrToken(hex: String?, token: ColorToken, themeMode: WidgetThemeMode): ColorProvider {
    if (!hex.isNullOrBlank()) {
        val parsed = WidgetGraphics.parseHexArgb(hex)
        if (parsed != null) return ColorProvider(Color(parsed))
    }
    return resolveColor(token, themeMode)
}

@Composable
private fun resolveColor(token: ColorToken, themeMode: WidgetThemeMode): ColorProvider {
    if (themeMode == WidgetThemeMode.DYNAMIC) {
        val colors = GlanceTheme.colors
        return when (token) {
            ColorToken.SURFACE -> colors.widgetBackground
            ColorToken.SURFACE_VARIANT -> colors.surfaceVariant
            ColorToken.ON_SURFACE -> colors.onSurface
            ColorToken.ON_SURFACE_MUTED -> colors.onSurfaceVariant
            ColorToken.PRIMARY -> colors.primary
            ColorToken.ON_PRIMARY -> colors.onPrimary
            ColorToken.PRIMARY_CONTAINER -> colors.primaryContainer
            ColorToken.ON_PRIMARY_CONTAINER -> colors.onPrimaryContainer
            ColorToken.SECONDARY_CONTAINER -> colors.secondaryContainer
            ColorToken.ON_SECONDARY_CONTAINER -> colors.onSecondaryContainer
            ColorToken.SUCCESS -> DayNightColorProvider(Color(0xFF15803D), Color(0xFF4ADE80))
            ColorToken.WARNING -> DayNightColorProvider(Color(0xFFB45309), Color(0xFFFBBF24))
            ColorToken.ERROR -> colors.error
            ColorToken.TRANSPARENT -> ColorProvider(Color.Transparent)
        }
    }

    val isDark = themeMode == WidgetThemeMode.DARK
    val c = when (token) {
        ColorToken.SURFACE -> if (isDark) Color(0xFF14181F) else Color(0xFFFDFEFE)
        ColorToken.SURFACE_VARIANT -> if (isDark) Color(0xFF212734) else Color(0xFFEEF2F6)
        ColorToken.ON_SURFACE -> if (isDark) Color(0xFFF3F6FB) else Color(0xFF121826)
        ColorToken.ON_SURFACE_MUTED -> if (isDark) Color(0xFF9AA4B2) else Color(0xFF5B6475)
        ColorToken.PRIMARY -> if (isDark) Color(0xFF8AB4F8) else Color(0xFF1A73E8)
        ColorToken.ON_PRIMARY -> if (isDark) Color(0xFF0A192F) else Color(0xFFFFFFFF)
        ColorToken.PRIMARY_CONTAINER -> if (isDark) Color(0xFF1E3A5F) else Color(0xFFDCEBFF)
        ColorToken.ON_PRIMARY_CONTAINER -> if (isDark) Color(0xFFDCEBFF) else Color(0xFF0E2F5A)
        ColorToken.SECONDARY_CONTAINER -> if (isDark) Color(0xFF2A3242) else Color(0xFFE3E8F0)
        ColorToken.ON_SECONDARY_CONTAINER -> if (isDark) Color(0xFFE3E8F0) else Color(0xFF1E293B)
        ColorToken.SUCCESS -> if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
        ColorToken.WARNING -> if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
        ColorToken.ERROR -> if (isDark) Color(0xFFF87171) else Color(0xFFDC2626)
        ColorToken.TRANSPARENT -> Color.Transparent
    }
    return ColorProvider(c)
}

private fun HorizontalAlign.toGlance(): Alignment.Horizontal = when (this) {
    HorizontalAlign.START -> Alignment.Start
    HorizontalAlign.CENTER -> Alignment.CenterHorizontally
    HorizontalAlign.END -> Alignment.End
}

private fun VerticalAlign.toGlance(): Alignment.Vertical = when (this) {
    VerticalAlign.TOP -> Alignment.Top
    VerticalAlign.CENTER -> Alignment.CenterVertically
    VerticalAlign.BOTTOM -> Alignment.Bottom
}
