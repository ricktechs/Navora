package com.navora.app.map

/** Colours filled into `map/style.json`. */
enum class MapPalette(private val colours: Map<String, String>) {
    Night(
        mapOf(
            "land" to "#0D1218", "water" to "#0A2233", "minor" to "#26313C", "major" to "#465565",
            "highway" to "#7F93A8", "label" to "#D5DEE8", "halo" to "#07090C",
        ),
    ),
    Day(
        mapOf(
            "land" to "#EDF0F2", "water" to "#B9D8EA", "minor" to "#D3DADF", "major" to "#A9B6C1",
            "highway" to "#6F8496", "label" to "#1B252E", "halo" to "#FFFFFF",
        ),
    ),
    ;

    fun applyTo(style: String): String =
        colours.entries.fold(style) { text, (name, value) -> text.replace("{$name}", value) }
}
