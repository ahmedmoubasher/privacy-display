package com.privacydisplay
enum class OverlayPattern(val displayName: String) {
    NONE("None"),
    GRID("Grid"),
    DOTS("Dots"),
    DIAGONAL_LINES("Diagonal lines"),
    HEX("Hex");
    companion object {
        fun fromName(name: String?): OverlayPattern {
            return entries.firstOrNull { it.name == name } ?: GRID
        }
        fun fromIndex(index: Int): OverlayPattern {
            return entries.getOrElse(index) { GRID }
        }
        fun displayNames(): List<String> = entries.map { it.displayName }
    }
}
