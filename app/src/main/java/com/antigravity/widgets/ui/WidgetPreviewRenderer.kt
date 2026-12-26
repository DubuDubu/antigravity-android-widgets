package com.antigravity.widgets.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.antigravity.widgets.glance.WidgetIconRegistry
import com.antigravity.widgets.model.ButtonStyle
import com.antigravity.widgets.model.ColorToken
import com.antigravity.widgets.model.HorizontalAlign
import com.antigravity.widgets.model.TextStyleToken
import com.antigravity.widgets.model.VerticalAlign
import com.antigravity.widgets.model.WidgetNode
import com.antigravity.widgets.model.WidgetThemeMode
import com.antigravity.widgets.security.WidgetPolicyEngine

/**
 * Interactive Jetpack Compose renderer for the exact same [WidgetNode] AST rendered by
 * [com.antigravity.widgets.glance.DynamicGlanceAppWidget], enabling multi-size Storyboard
 * Previews inside Antigravity Mobile.
 */
@Composable
fun WidgetPreviewSurface(
    root: WidgetNode,
    themeMode: WidgetThemeMode,
    modifier: Modifier = Modifier,
    onAction: (actionId: String, payload: String) -> Unit = { _, _ -> },
    onTextInputRequested: (actionId: String, placeholder: String, submitLabel: String) -> Unit = { _, _, _ -> }
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 3.dp,
        shadowElevation = 2.dp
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
            var m = modifier
                .applyComposeBoxStyling(node.background, node.cornerRadiusDp, node.paddingDp, themeMode)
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
            var m = modifier
                .applyComposeBoxStyling(node.background, node.cornerRadiusDp, node.paddingDp, themeMode)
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
            var m = modifier
                .applyComposeBoxStyling(node.background, node.cornerRadiusDp, node.paddingDp, themeMode)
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
                    verticalArrangement = Arrangement.spacedBy(node.spacingDp.dp)
                ) {
                    items(node.items) { item ->
                        RenderComposeNode(item, themeMode, onAction, onTextInputRequested)
                    }
                }
            }
        }

        is WidgetNode.Text -> {
            val fontSize = when (node.style) {
                TextStyleToken.DISPLAY -> 24.sp
                TextStyleToken.TITLE -> 18.sp
                TextStyleToken.HEADLINE -> 15.sp
                TextStyleToken.BODY -> 13.sp
                TextStyleToken.CAPTION -> 11.sp
                TextStyleToken.MONO -> 12.sp
            }
            Text(
                text = node.text,
                modifier = modifier,
                maxLines = node.maxLines,
                overflow = TextOverflow.Ellipsis,
                color = resolveComposeColor(node.color, themeMode),
                fontSize = fontSize,
                fontWeight = if (node.bold) FontWeight.Bold else FontWeight.Normal,
                fontFamily = if (node.style == TextStyleToken.MONO) FontFamily.Monospace else FontFamily.SansSerif
            )
        }

        is WidgetNode.Icon -> {
            Icon(
                painter = painterResource(WidgetIconRegistry.resolve(node.name)),
                contentDescription = node.contentDescription.ifBlank { node.name },
                tint = resolveComposeColor(node.tint, themeMode),
                modifier = modifier.size(node.sizeDp.coerceAtLeast(12).dp)
            )
        }

        is WidgetNode.Badge -> {
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(resolveComposeColor(node.background, themeMode))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = node.text,
                    maxLines = 1,
                    color = resolveComposeColor(node.textColor, themeMode),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        is WidgetNode.ProgressBar -> {
            LinearProgressIndicator(
                progress = { node.progress.coerceIn(0f, 1f) },
                modifier = modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = resolveComposeColor(node.color, themeMode),
                trackColor = resolveComposeColor(node.trackColor, themeMode)
            )
        }

        is WidgetNode.Button -> {
            val minH = node.minHeightDp.coerceAtLeast(WidgetPolicyEngine.MIN_TOUCH_TARGET_DP)
            val bg = when (node.style) {
                ButtonStyle.PRIMARY -> ColorToken.PRIMARY
                ButtonStyle.SECONDARY -> ColorToken.SECONDARY_CONTAINER
                ButtonStyle.GHOST -> ColorToken.SURFACE_VARIANT
            }
            val fg = when (node.style) {
                ButtonStyle.PRIMARY -> ColorToken.ON_PRIMARY
                ButtonStyle.SECONDARY -> ColorToken.ON_SECONDARY_CONTAINER
                ButtonStyle.GHOST -> ColorToken.ON_SURFACE
            }
            Button(
                onClick = { onAction(node.actionId, node.payload) },
                modifier = modifier.heightIn(min = minH.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = resolveComposeColor(bg, themeMode),
                    contentColor = resolveComposeColor(fg, themeMode)
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(text = node.label, fontSize = 12.sp, maxLines = 1)
            }
        }

        is WidgetNode.Checkbox -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = WidgetPolicyEngine.MIN_TOUCH_TARGET_DP.dp)
                    .clickable { onAction(node.actionId, node.payload) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = node.checked,
                    onCheckedChange = { onAction(node.actionId, node.payload) }
                )
                Text(
                    text = node.label,
                    fontSize = 12.sp,
                    color = resolveComposeColor(ColorToken.ON_SURFACE, themeMode)
                )
            }
        }

        is WidgetNode.TabBar -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode))
                    .padding(2.dp)
            ) {
                node.tabs.forEach { tab ->
                    val selected = tab.id == node.selectedId
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = WidgetPolicyEngine.MIN_TOUCH_TARGET_DP.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (selected) resolveComposeColor(ColorToken.PRIMARY, themeMode)
                                else Color.Transparent
                            )
                            .clickable { onAction(node.actionId, tab.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            color = resolveComposeColor(
                                if (selected) ColorToken.ON_PRIMARY else ColorToken.ON_SURFACE,
                                themeMode
                            )
                        )
                    }
                }
            }
        }

        is WidgetNode.TextInputTrigger -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode))
                    .clickable { onTextInputRequested(node.actionId, node.placeholder, node.submitLabel) }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = node.placeholder,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = resolveComposeColor(ColorToken.ON_SURFACE_MUTED, themeMode),
                    fontSize = 11.sp
                )
                Icon(
                    painter = painterResource(WidgetIconRegistry.resolve("send")),
                    contentDescription = node.submitLabel,
                    tint = resolveComposeColor(ColorToken.PRIMARY, themeMode),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        is WidgetNode.Spacer -> {
            var m = modifier
            if (node.widthDp > 0) m = m.width(node.widthDp.dp)
            if (node.heightDp > 0) m = m.height(node.heightDp.dp)
            Spacer(modifier = m)
        }

        is WidgetNode.Divider -> {
            HorizontalDivider(color = resolveComposeColor(node.color, themeMode))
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
    cornerRadiusDp: Int,
    paddingDp: Int,
    themeMode: WidgetThemeMode
): Modifier {
    var m = this
    if (cornerRadiusDp > 0) m = m.clip(RoundedCornerShape(cornerRadiusDp.dp))
    if (background != ColorToken.TRANSPARENT) m = m.background(resolveComposeColor(background, themeMode))
    if (paddingDp > 0) m = m.padding(paddingDp.dp)
    return m
}

@Composable
private fun resolveComposeColor(token: ColorToken, themeMode: WidgetThemeMode): Color {
    if (themeMode == WidgetThemeMode.DYNAMIC) {
        val cs = MaterialTheme.colorScheme
        return when (token) {
            ColorToken.SURFACE -> cs.surface
            ColorToken.SURFACE_VARIANT -> cs.surfaceVariant
            ColorToken.ON_SURFACE -> cs.onSurface
            ColorToken.ON_SURFACE_MUTED -> cs.onSurfaceVariant
            ColorToken.PRIMARY -> cs.primary
            ColorToken.ON_PRIMARY -> cs.onPrimary
            ColorToken.PRIMARY_CONTAINER -> cs.primaryContainer
            ColorToken.ON_PRIMARY_CONTAINER -> cs.onPrimaryContainer
            ColorToken.SECONDARY_CONTAINER -> cs.secondaryContainer
            ColorToken.ON_SECONDARY_CONTAINER -> cs.onSecondaryContainer
            ColorToken.SUCCESS -> Color(0xFF16A34A)
            ColorToken.WARNING -> Color(0xFFD97706)
            ColorToken.ERROR -> cs.error
            ColorToken.TRANSPARENT -> Color.Transparent
        }
    }
    val isDark = themeMode == WidgetThemeMode.DARK
    return when (token) {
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
