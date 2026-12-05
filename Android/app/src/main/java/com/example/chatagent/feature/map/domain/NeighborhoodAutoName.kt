package com.example.chatagent.feature.map.domain

import com.example.chatagent.platform.location.ResolvedLocationAlias

/** Pick an administrative area rather than a nearby business or street address. */
object NeighborhoodAutoName {
    private val numberedName = Regex("^동네 [0-9]+$")
    private val koreanDong = Regex("^[가-힣0-9]+(?:동|읍|면|리)$")
    private val districtName = Regex("^[가-힣0-9 ]+구$")

    fun needsLookup(name: String): Boolean = numberedName.matches(name)
    fun needsDongUpgrade(name: String): Boolean = districtName.matches(name.trim())
    fun dongFromText(text: String): String? = text.split(Regex("\\s+"))
        .map { it.trim(',', '.', '(', ')') }
        .firstOrNull(koreanDong::matches)

    fun dongFromAliases(aliases: List<ResolvedLocationAlias>): String? {
        return aliases.asSequence().filter { it.type == "NEIGHBORHOOD" }
            .mapNotNull { dongFromText(it.text) }
            .firstOrNull()
            ?: aliases.asSequence().filter { it.type == "FULL_ADDRESS" }
                .mapNotNull { dongFromText(it.text) }
                .firstOrNull()
    }

    fun fromAliases(aliases: List<ResolvedLocationAlias>): String? {
        dongFromAliases(aliases)?.let { return it }
        for (type in listOf("NEIGHBORHOOD", "DISTRICT", "LOCALITY", "REGION")) {
            aliases.firstOrNull { it.type == type && it.text.isNotBlank() }?.let { return it.text.trim() }
        }
        return null
    }
}
