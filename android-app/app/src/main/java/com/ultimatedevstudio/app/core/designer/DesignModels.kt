package com.ultimatedevstudio.app.core.designer

import kotlinx.serialization.Serializable

@Serializable
enum class ComponentType(val label: String) {
    TEXT("Text"),
    BUTTON("Button"),
    TEXT_FIELD("Text Field"),
    CARD("Card"),
    IMAGE("Image"),
    ICON("Icon"),
    LIST("List"),
    NAV_BAR("Nav Bar")
}

@Serializable
enum class OutputFormat(val label: String) {
    COMPOSE_KOTLIN("Jetpack Compose (.kt)"),
    XML_LAYOUT("Android XML (.xml)")
}

enum class PreviewDevice(val label: String, val widthDp: Int) {
    COMPACT_PHONE("Compact (360dp)", 360),
    STANDARD_PHONE("Standard (412dp)", 412),
    TABLET("Tablet (600dp)", 600)
}

@Serializable
data class UiComponentNode(
    val id: String,
    val type: ComponentType,
    val text: String,
    val textColorHex: String = "#E6EDF3",
    val backgroundColorHex: String = "#1E293B",
    val fontSizeSp: Int = 16,
    val paddingDp: Int = 12,
    val fillMaxWidth: Boolean = true
)

@Serializable
data class UiScreenDesign(
    val screenName: String = "DesignedScreen",
    val backgroundHex: String = "#0F1117",
    val components: List<UiComponentNode> = emptyList()
)
