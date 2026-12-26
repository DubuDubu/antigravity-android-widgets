package com.antigravity.widgets.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Semantic color tokens supporting Light, Dark, and Android 12+ Material You Dynamic Color.
 * Any node can optionally override with an explicit hex color (`bgHex` / `colorHex`) for
 * bespoke editorial palettes (magenta, sticky yellow, warm paper, lavender, midnight navy, etc.).
 */
@Serializable
enum class ColorToken {
    SURFACE,
    SURFACE_VARIANT,
    ON_SURFACE,
    ON_SURFACE_MUTED,
    PRIMARY,
    ON_PRIMARY,
    PRIMARY_CONTAINER,
    ON_PRIMARY_CONTAINER,
    SECONDARY_CONTAINER,
    ON_SECONDARY_CONTAINER,
    SUCCESS,
    WARNING,
    ERROR,
    TRANSPARENT
}

@Serializable
enum class TextStyleToken {
    DISPLAY,
    TITLE,
    HEADLINE,
    BODY,
    CAPTION,
    MONO
}

@Serializable
enum class FontFamilyToken {
    SANS,
    SERIF,
    MONO
}

@Serializable
enum class HorizontalAlign {
    START,
    CENTER,
    END
}

@Serializable
enum class VerticalAlign {
    TOP,
    CENTER,
    BOTTOM
}

@Serializable
enum class ButtonStyle {
    PRIMARY,
    SECONDARY,
    GHOST,
    OUTLINED
}

@Serializable
enum class DotState {
    PAST,
    DONE,
    TODAY,
    TARGET,
    EMPTY
}

@Serializable
data class DotMatrixRow(
    val label: String = "",
    val dots: List<DotState> = emptyList()
)

@Serializable
data class PieSlice(
    val label: String,
    val value: Float,
    val colorHex: String
)

/**
 * Declarative native UI AST produced by widget.js and rendered identically by:
 * - Jetpack Glance + Android Canvas Bitmap (Home Screen)
 * - Jetpack Compose + Compose Canvas (In-App Live Studio)
 */
@Serializable
sealed class WidgetNode {

    @Serializable
    @SerialName("column")
    data class Column(
        val children: List<WidgetNode> = emptyList(),
        val paddingDp: Int = 0,
        val spacingDp: Int = 6,
        val background: ColorToken = ColorToken.TRANSPARENT,
        val bgHex: String? = null,
        val gradientHex: List<String> = emptyList(),
        val cornerRadiusDp: Int = 0,
        val horizontalAlign: HorizontalAlign = HorizontalAlign.START,
        val fillMaxSize: Boolean = false,
        val fillMaxWidth: Boolean = false,
        val weight: Float? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("row")
    data class Row(
        val children: List<WidgetNode> = emptyList(),
        val paddingDp: Int = 0,
        val spacingDp: Int = 6,
        val background: ColorToken = ColorToken.TRANSPARENT,
        val bgHex: String? = null,
        val cornerRadiusDp: Int = 0,
        val verticalAlign: VerticalAlign = VerticalAlign.CENTER,
        val fillMaxWidth: Boolean = false,
        val weight: Float? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("box")
    data class Box(
        val children: List<WidgetNode> = emptyList(),
        val paddingDp: Int = 0,
        val background: ColorToken = ColorToken.TRANSPARENT,
        val bgHex: String? = null,
        val cornerRadiusDp: Int = 0,
        val fillMaxWidth: Boolean = false,
        val weight: Float? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("scroll_list")
    data class ScrollList(
        val items: List<WidgetNode> = emptyList(),
        val spacingDp: Int = 6,
        val emptyText: String = "No items",
        val weight: Float? = 1f
    ) : WidgetNode()

    @Serializable
    @SerialName("text")
    data class Text(
        val text: String,
        val style: TextStyleToken = TextStyleToken.BODY,
        val fontFamily: FontFamilyToken = FontFamilyToken.SANS,
        val color: ColorToken = ColorToken.ON_SURFACE,
        val colorHex: String? = null,
        val bold: Boolean = false,
        val maxLines: Int = 2,
        val weight: Float? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("icon")
    data class Icon(
        val name: String,
        val tint: ColorToken = ColorToken.PRIMARY,
        val tintHex: String? = null,
        val sizeDp: Int = 18,
        val contentDescription: String = ""
    ) : WidgetNode()

    @Serializable
    @SerialName("badge")
    data class Badge(
        val text: String,
        val background: ColorToken = ColorToken.PRIMARY_CONTAINER,
        val bgHex: String? = null,
        val textColor: ColorToken = ColorToken.ON_PRIMARY_CONTAINER,
        val textHex: String? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("progress")
    data class ProgressBar(
        val progress: Float,
        val color: ColorToken = ColorToken.PRIMARY,
        val colorHex: String? = null,
        val trackColor: ColorToken = ColorToken.SURFACE_VARIANT,
        val trackHex: String? = null
    ) : WidgetNode()

    /**
     * Circular progress ring / arc gauge with centered metric (e.g. "148 / 400 km", "3 left to do").
     */
    @Serializable
    @SerialName("ring_gauge")
    data class RingGauge(
        val progress: Float,
        val centerText: String,
        val subText: String = "",
        val sizeDp: Int = 78,
        val strokeDp: Int = 7,
        val colorHex: String = "#E05344",
        val trackHex: String = "#E8E8EC",
        val textHex: String = "#111827"
    ) : WidgetNode()

    /**
     * Multi-week dot matrix calendar grid (inspired by Claude's Launch Countdown & Habit Streak grids).
     */
    @Serializable
    @SerialName("dot_matrix")
    data class DotMatrix(
        val columnHeaders: List<String> = listOf("M", "T", "W", "T", "F", "S", "S"),
        val rows: List<DotMatrixRow> = emptyList(),
        val pastHex: String = "#C23B72",
        val doneHex: String = "#F6B3A8",
        val todayHex: String = "#FFFFFF",
        val targetHex: String = "#FDE68A",
        val emptyHex: String = "#7A1241",
        val labelHex: String = "#F9D0DE"
    ) : WidgetNode()

    /**
     * Crisp pie/donut chart rendered via Canvas (Compose) and high-DPI Bitmap (Glance).
     */
    @Serializable
    @SerialName("pie_chart")
    data class PieChart(
        val slices: List<PieSlice> = emptyList(),
        val sizeDp: Int = 74,
        val donutRatio: Float = 0f,
        val separatorHex: String = "#EFF6FF"
    ) : WidgetNode()

    /**
     * Editorial horizontal metric bar row (e.g. "Screened  [████░░]  18").
     */
    @Serializable
    @SerialName("metric_bar")
    data class MetricBar(
        val label: String,
        val valueText: String,
        val progress: Float,
        val barHex: String = "#6347D9",
        val trackHex: String = "#C9B9FF",
        val textHex: String = "#1D1344"
    ) : WidgetNode()

    @Serializable
    @SerialName("button")
    data class Button(
        val label: String,
        val actionId: String,
        val payload: String = "",
        val style: ButtonStyle = ButtonStyle.PRIMARY,
        val bgHex: String? = null,
        val fgHex: String? = null,
        val icon: String? = null,
        val minHeightDp: Int = 34,
        val pill: Boolean = true,
        val openUrl: String? = null,
        val requiresConfirmation: Boolean = false,
        val weight: Float? = null
    ) : WidgetNode()

    /**
     * Refined interactive checklist row with circular hollow check (`○` / `●✓`) and optional right status tag.
     */
    @Serializable
    @SerialName("checkbox")
    data class Checkbox(
        val label: String,
        val checked: Boolean,
        val actionId: String,
        val payload: String = "",
        val trailingText: String = "",
        val textHex: String? = null,
        val accentHex: String? = null,
        val square: Boolean = false
    ) : WidgetNode()

    @Serializable
    @SerialName("tab_bar")
    data class TabBar(
        val tabs: List<TabItem>,
        val selectedId: String,
        val actionId: String = "select_tab",
        val activeHex: String? = null,
        val trackHex: String? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("text_input_trigger")
    data class TextInputTrigger(
        val placeholder: String,
        val actionId: String,
        val submitLabel: String = "Send",
        val bgHex: String? = null,
        val textHex: String? = null,
        val accentHex: String? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("spacer")
    data class Spacer(
        val widthDp: Int = 0,
        val heightDp: Int = 0,
        val weight: Float? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("divider")
    data class Divider(
        val color: ColorToken = ColorToken.SURFACE_VARIANT,
        val colorHex: String? = null,
        val thicknessDp: Int = 1
    ) : WidgetNode()
}

@Serializable
data class TabItem(
    val id: String,
    val label: String
)
