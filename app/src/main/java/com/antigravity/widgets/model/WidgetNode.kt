package com.antigravity.widgets.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Semantic color tokens supporting Light, Dark, and Android 12+ Material You Dynamic Color.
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
    GHOST
}

/**
 * Declarative native UI AST produced by widget.js and rendered by Jetpack Glance (Home Screen)
 * and Jetpack Compose (In-App Storyboard Preview).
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
        val cornerRadiusDp: Int = 0,
        val fillMaxWidth: Boolean = false,
        val weight: Float? = null
    ) : WidgetNode()

    /**
     * Android-native scrollable list (Glance LazyColumn -> RemoteCollectionItems on Android 12+).
     */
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
        val color: ColorToken = ColorToken.ON_SURFACE,
        val bold: Boolean = false,
        val maxLines: Int = 2,
        val weight: Float? = null
    ) : WidgetNode()

    @Serializable
    @SerialName("icon")
    data class Icon(
        val name: String,
        val tint: ColorToken = ColorToken.PRIMARY,
        val sizeDp: Int = 18,
        val contentDescription: String = ""
    ) : WidgetNode()

    @Serializable
    @SerialName("badge")
    data class Badge(
        val text: String,
        val background: ColorToken = ColorToken.PRIMARY_CONTAINER,
        val textColor: ColorToken = ColorToken.ON_PRIMARY_CONTAINER
    ) : WidgetNode()

    @Serializable
    @SerialName("progress")
    data class ProgressBar(
        val progress: Float, // 0.0f..1.0f
        val color: ColorToken = ColorToken.PRIMARY,
        val trackColor: ColorToken = ColorToken.SURFACE_VARIANT
    ) : WidgetNode()

    /**
     * Interactive button. Minimum touch target >= 32dp is enforced by WidgetPolicyEngine & Glance renderer.
     */
    @Serializable
    @SerialName("button")
    data class Button(
        val label: String,
        val actionId: String,
        val payload: String = "",
        val style: ButtonStyle = ButtonStyle.PRIMARY,
        val icon: String? = null,
        val minHeightDp: Int = 36,
        val openUrl: String? = null,
        val requiresConfirmation: Boolean = false,
        val weight: Float? = null
    ) : WidgetNode()

    /**
     * Native Android 12+ CompoundButton checkbox inside widgets.
     */
    @Serializable
    @SerialName("checkbox")
    data class Checkbox(
        val label: String,
        val checked: Boolean,
        val actionId: String,
        val payload: String = ""
    ) : WidgetNode()

    /**
     * Interactive tab bar that switches views via actionId + payload.
     */
    @Serializable
    @SerialName("tab_bar")
    data class TabBar(
        val tabs: List<TabItem>,
        val selectedId: String,
        val actionId: String = "select_tab"
    ) : WidgetNode()

    /**
     * Opens translucent WidgetTextInputActivity (up to 500 characters) and passes result back to widget.js.
     */
    @Serializable
    @SerialName("text_input_trigger")
    data class TextInputTrigger(
        val placeholder: String,
        val actionId: String,
        val submitLabel: String = "Send"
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
        val color: ColorToken = ColorToken.SURFACE_VARIANT
    ) : WidgetNode()
}

@Serializable
data class TabItem(
    val id: String,
    val label: String
)
