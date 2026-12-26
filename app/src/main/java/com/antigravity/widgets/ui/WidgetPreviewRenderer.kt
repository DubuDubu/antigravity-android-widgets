package com.antigravity.widgets.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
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
 * High-craft Jetpack Compose renderer for [WidgetNode] ASTs shown inside the interactive
 * Home Screen Wallpaper Stage. Uses squircle 24dp geometry, tabular numerals, tactile
 * compact pill controls, and real Android 12+ Material You dynamic color tokens.
 */
@Composable
fun WidgetPreviewSurface(
    root: WidgetNode,
    themeMode: WidgetThemeMode,
    modifier: Modifier = Modifier,
    onAction: (actionId: String, payload: String) -> Unit = { _, _ -> },
    onTextInputRequested: (actionId: String, placeholder: String, submitLabel: String) -> Unit = { _, _, _ -> }
) {
    val isDarkPalette = themeMode == WidgetThemeMode.DARK ||
        (themeMode == WidgetThemeMode.DYNAMIC && isSystemInDarkTheme())
    val borderColor = if (isDarkPalette) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = resolveComposeColor(ColorToken.SURFACE, themeMode),
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 14.dp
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
            val effectivePadding = if (node.fillMaxSize && node.paddingDp in 1..14) 14 else node.paddingDp
            var m = modifier
                .applyComposeBoxStyling(node.background, node.cornerRadiusDp, effectivePadding, themeMode)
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
                    modifier = modifier.fillMaxWidth().padding(vertical = 10.dp),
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
                    verticalArrangement = Arrangement.spacedBy(node.spacingDp.coerceAtLeast(5).dp)
                ) {
                    items(node.items) { item ->
                        RenderComposeNode(item, themeMode, onAction, onTextInputRequested)
                    }
                }
            }
        }

        is WidgetNode.Text -> {
            val style = when (node.style) {
                TextStyleToken.DISPLAY -> TextStyle(
                    fontSize = 28.sp,
                    lineHeight = 32.sp,
                    letterSpacing = (-0.8).sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                )
                TextStyleToken.TITLE -> TextStyle(
                    fontSize = 19.sp,
                    lineHeight = 24.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                )
                TextStyleToken.HEADLINE -> TextStyle(
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    letterSpacing = (-0.2).sp,
                    fontWeight = FontWeight.SemiBold
                )
                TextStyleToken.BODY -> TextStyle(
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (node.bold) FontWeight.SemiBold else FontWeight.Normal
                )
                TextStyleToken.CAPTION -> TextStyle(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    letterSpacing = 0.1.sp,
                    fontWeight = if (node.bold) FontWeight.SemiBold else FontWeight.Normal
                )
                TextStyleToken.MONO -> TextStyle(
                    fontSize = 11.5.sp,
                    lineHeight = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                )
            }
            Text(
                text = node.text,
                modifier = modifier,
                maxLines = node.maxLines,
                overflow = TextOverflow.Ellipsis,
                color = resolveComposeColor(node.color, themeMode),
                style = if (node.bold) style.copy(fontWeight = FontWeight.Bold) else style
            )
        }

        is WidgetNode.Icon -> {
            Icon(
                painter = painterResource(WidgetIconRegistry.resolve(node.name)),
                contentDescription = node.contentDescription.ifBlank { node.name },
                tint = resolveComposeColor(node.tint, themeMode),
                modifier = modifier.size(node.sizeDp.coerceAtLeast(14).dp)
            )
        }

        is WidgetNode.Badge -> {
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(resolveComposeColor(node.background, themeMode))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = node.text,
                    maxLines = 1,
                    color = resolveComposeColor(node.textColor, themeMode),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp
                )
            }
        }

        is WidgetNode.ProgressBar -> {
            val fraction = node.progress.coerceIn(0f, 1f)
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(resolveComposeColor(node.trackColor, themeMode))
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(RoundedCornerShape(999.dp))
                            .background(resolveComposeColor(node.color, themeMode))
                    )
                }
            }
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
            Box(
                modifier = modifier
                    .heightIn(min = minH.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(resolveComposeColor(bg, themeMode))
                    .clickable { onAction(node.actionId, node.payload) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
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
                            tint = resolveComposeColor(fg, themeMode),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = node.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = resolveComposeColor(fg, themeMode),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        is WidgetNode.Checkbox -> {
            val primary = resolveComposeColor(ColorToken.PRIMARY, themeMode)
            val onPrimary = resolveComposeColor(ColorToken.ON_PRIMARY, themeMode)
            val surfaceVar = resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode)
            val textColor = resolveComposeColor(
                if (node.checked) ColorToken.ON_SURFACE_MUTED else ColorToken.ON_SURFACE,
                themeMode
            )

            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(surfaceVar.copy(alpha = 0.65f))
                    .clickable { onAction(node.actionId, node.payload) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (node.checked) primary else Color.Transparent)
                        .border(
                            width = 1.5.dp,
                            color = if (node.checked) primary else textColor.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(6.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (node.checked) {
                        Icon(
                            painter = painterResource(WidgetIconRegistry.resolve("check")),
                            contentDescription = null,
                            tint = onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                Text(
                    text = node.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                    textDecoration = if (node.checked) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        is WidgetNode.TabBar -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode))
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
                            .background(
                                if (selected) resolveComposeColor(ColorToken.PRIMARY, themeMode)
                                else Color.Transparent
                            )
                            .clickable { onAction(node.actionId, tab.id) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 11.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = resolveComposeColor(
                                if (selected) ColorToken.ON_PRIMARY else ColorToken.ON_SURFACE_MUTED,
                                themeMode
                            )
                        )
                    }
                }
            }
        }

        is WidgetNode.TextInputTrigger -> {
            val primary = resolveComposeColor(ColorToken.PRIMARY, themeMode)
            val onPrimary = resolveComposeColor(ColorToken.ON_PRIMARY, themeMode)
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(resolveComposeColor(ColorToken.SURFACE_VARIANT, themeMode))
                    .clickable { onTextInputRequested(node.actionId, node.placeholder, node.submitLabel) }
                    .padding(start = 12.dp, end = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = node.placeholder,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = resolveComposeColor(ColorToken.ON_SURFACE_MUTED, themeMode),
                    fontSize = 11.5.sp
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(WidgetIconRegistry.resolve("send")),
                        contentDescription = node.submitLabel,
                        tint = onPrimary,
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
            HorizontalDivider(
                thickness = 0.75.dp,
                color = resolveComposeColor(node.color, themeMode)
            )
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
