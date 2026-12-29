package com.privacydisplay
enum class OverlayPattern(val displayName: String) {
    FINE_LINES("Fine lines"),
    NONE("None"),
    GRID("Grid"),
    DOTS("Dots"),
    DIAGONAL_LINES("Diagonal lines"),
    HEX("Hex");
    companion object {
        fun fromName(name: String?): OverlayPattern {
            return entries.firstOrNull { it.name == name } ?: FINE_LINES
        }
        fun fromIndex(index: Int): OverlayPattern {
            return entries.getOrElse(index) { FINE_LINES }
        }
        fun displayNames(): List<String> = entries.map { it.displayName }
    }
}
