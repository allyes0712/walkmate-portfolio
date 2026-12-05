package com.example.colorfind

/** A color that a host app can present with its own UI. Hex must be #RRGGBB. */
data class ColorFindColor(val name: String, val hex: String) {
    init {
        require(name.isNotBlank()) { "Color name must not be blank" }
        require(hex.matches(Regex("#[0-9a-fA-F]{6}"))) { "Expected #RRGGBB: $hex" }
    }
}
